/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apache.wicket.browser.harness;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpSessionEvent;
import jakarta.servlet.http.HttpSessionListener;

import org.apache.wicket.browser.app.BrowserTestApplication;
import org.apache.wicket.protocol.http.WicketFilter;
import org.apache.wicket.protocol.ws.javax.JavaxWebSocketFilter;
import org.apache.wicket.protocol.ws.javax.WicketServerEndpointConfig;
import org.eclipse.jetty.alpn.server.ALPNServerConnectionFactory;
import org.eclipse.jetty.ee11.servlet.FilterHolder;
import org.eclipse.jetty.ee11.servlet.ServletContextHandler;
import org.eclipse.jetty.ee11.servlet.ServletHolder;
import org.eclipse.jetty.ee11.websocket.jakarta.server.config.JakartaWebSocketServletContainerInitializer;
import org.eclipse.jetty.http2.HTTP2Cipher;
import org.eclipse.jetty.http2.server.HTTP2ServerConnectionFactory;
import org.eclipse.jetty.server.HttpConfiguration;
import org.eclipse.jetty.server.HttpConnectionFactory;
import org.eclipse.jetty.server.SecureRequestCustomizer;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.server.ServerConnector;
import org.eclipse.jetty.server.SslConnectionFactory;
import org.eclipse.jetty.util.ssl.SslContextFactory;

/**
 * A Jetty with a connector for each {@link Protocol}, the Jakarta WebSocket container, and these
 * paths:
 * <dl>
 * <dt>{@code /jquery/*}, {@code /vanilla/*}</dt>
 * <dd>the {@link BrowserTestApplication} with each {@link Engine}, with the default resource
 * isolation</dd>
 * <dt>{@code /unprotected/*}</dt>
 * <dd>the same application with resource isolation disabled, for the tests that show a refusal
 * is not caused by something else</dd>
 * <dt>{@code /static/*}</dt>
 * <dd>plain pages that stand in for another site: they are served on every host name</dd>
 * <dt>{@code /reset}</dt>
 * <dd>invalidates every session</dd>
 * </dl>
 */
public final class TestServer implements AutoCloseable
{
	/** The path of the application without resource isolation. */
	public static final String UNPROTECTED = "unprotected";

	private static final Set<String> STATIC_PAGES = Set.of("image.html", "navigate.html",
		"sandbox.html", "socket.html");

	private final Server server;

	private final ServerConnector http;

	private final ServerConnector h1;

	private final ServerConnector h2;

	private final RequestLog log = new RequestLog();

	private TestServer(Path keystore) throws Exception
	{
		server = new Server();

		HttpConfiguration plainConfig = new HttpConfiguration();
		HttpConfiguration tlsConfig = new HttpConfiguration();
		SecureRequestCustomizer secure = new SecureRequestCustomizer();
		secure.setSniHostCheck(false);
		tlsConfig.addCustomizer(secure);

		http = new ServerConnector(server, new HttpConnectionFactory(plainConfig));

		HttpConnectionFactory h1Http = new HttpConnectionFactory(tlsConfig);
		h1 = new ServerConnector(server,
			new SslConnectionFactory(sslContextFactory(keystore), h1Http.getProtocol()), h1Http);

		HttpConnectionFactory h2Http = new HttpConnectionFactory(tlsConfig);
		HTTP2ServerConnectionFactory h2Factory = new HTTP2ServerConnectionFactory(tlsConfig);
		ALPNServerConnectionFactory alpn = new ALPNServerConnectionFactory();
		alpn.setDefaultProtocol(h2Http.getProtocol());
		SslContextFactory.Server h2Ssl = sslContextFactory(keystore);
		h2Ssl.setCipherComparator(HTTP2Cipher.COMPARATOR);
		h2 = new ServerConnector(server, new SslConnectionFactory(h2Ssl, alpn.getProtocol()), alpn,
			h2Factory, h2Http);

		server.addConnector(http);
		server.addConnector(h1);
		server.addConnector(h2);

		ServletContextHandler context = new ServletContextHandler(ServletContextHandler.SESSIONS);
		context.setContextPath("/");
		addApplication(context, Engine.JQUERY.path(), new BrowserTestApplication(false, true));
		addApplication(context, Engine.VANILLA.path(), new BrowserTestApplication(true, true));
		addApplication(context, UNPROTECTED, new BrowserTestApplication(false, false));
		context.addServlet(new ServletHolder(new StaticPages()), "/static/*");
		Reset reset = new Reset();
		context.addEventListener(reset);
		context.addServlet(new ServletHolder(reset), "/reset");
		JakartaWebSocketServletContainerInitializer.configure(context,
			(servletContext, container) -> container.addEndpoint(new WicketServerEndpointConfig()));

		log.setHandler(context);
		server.setHandler(log);
	}

	/**
	 * Starts a server on free ports.
	 *
	 * @return the started server
	 * @throws Exception
	 *             when it could not be started
	 */
	static TestServer start() throws Exception
	{
		String basedir = System.getProperty("basedir", ".");
		TestServer testServer = new TestServer(Keystore.generate(Path.of(basedir, "target")));
		testServer.server.start();
		return testServer;
	}

	private static SslContextFactory.Server sslContextFactory(Path keystore)
	{
		SslContextFactory.Server factory = new SslContextFactory.Server();
		factory.setKeyStorePath(keystore.toString());
		factory.setKeyStorePassword(Keystore.PASSWORD);
		factory.setKeyManagerPassword(Keystore.PASSWORD);
		return factory;
	}

	private static void addApplication(ServletContextHandler context, String name,
		BrowserTestApplication application)
	{
		FilterHolder holder = new FilterHolder(new JavaxWebSocketFilter(application));
		holder.setName(name);
		holder.setInitParameter(WicketFilter.FILTER_MAPPING_PARAM, "/" + name + "/*");
		context.addFilter(holder, "/" + name + "/*", EnumSet.of(DispatcherType.REQUEST));
	}

	/**
	 * @param protocol
	 *            the protocol
	 * @return the port of the protocol's connector
	 */
	public int port(Protocol protocol)
	{
		return switch (protocol)
		{
			case HTTP -> http.getLocalPort();
			case H1 -> h1.getLocalPort();
			case H2 -> h2.getLocalPort();
		};
	}

	/**
	 * @return the requests received so far
	 */
	public RequestLog log()
	{
		return log;
	}

	@Override
	public void close() throws Exception
	{
		server.stop();
	}

	/**
	 * Serves the pages that stand in for another site.
	 */
	private static final class StaticPages extends HttpServlet
	{
		private static final long serialVersionUID = 1L;

		@Override
		protected void doGet(HttpServletRequest request, HttpServletResponse response)
			throws IOException
		{
			String name = request.getPathInfo() == null ? "" : request.getPathInfo().substring(1);
			if (!STATIC_PAGES.contains(name))
			{
				response.sendError(HttpServletResponse.SC_NOT_FOUND);
				return;
			}
			response.setContentType("text/html;charset=UTF-8");
			response.setHeader("Cache-Control", "no-store");
			try (InputStream page = TestServer.class.getResourceAsStream(name))
			{
				page.transferTo(response.getOutputStream());
			}
		}
	}

	/**
	 * Invalidates every session, so a test does not see what the previous one left. A browser
	 * keeps cookies apart per site it was sent from, and Jetty refuses a request whose cookie and
	 * URL name two different valid sessions.
	 */
	private static final class Reset extends HttpServlet implements HttpSessionListener
	{
		private static final long serialVersionUID = 1L;

		private final Set<HttpSession> sessions = ConcurrentHashMap.newKeySet();

		@Override
		public void sessionCreated(HttpSessionEvent event)
		{
			sessions.add(event.getSession());
		}

		@Override
		public void sessionDestroyed(HttpSessionEvent event)
		{
			sessions.remove(event.getSession());
		}

		@Override
		protected void doGet(HttpServletRequest request, HttpServletResponse response)
			throws IOException
		{
			for (HttpSession session : List.copyOf(sessions))
			{
				try
				{
					session.invalidate();
				}
				catch (IllegalStateException e)
				{
					// invalidated meanwhile
				}
			}
			response.setContentType("text/plain;charset=UTF-8");
			response.getWriter().write("reset");
		}
	}
}
