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
package org.apache.wicket.protocol.ws.javax;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.websocket.ClientEndpointConfig;
import jakarta.websocket.ContainerProvider;
import jakarta.websocket.Endpoint;
import jakarta.websocket.EndpointConfig;
import jakarta.websocket.Session;
import jakarta.websocket.WebSocketContainer;

import org.apache.wicket.Page;
import org.apache.wicket.mock.MockHomePage;
import org.apache.wicket.protocol.http.WebApplication;
import org.apache.wicket.protocol.http.WicketFilter;
import org.apache.wicket.protocol.ws.WebSocketSettings;
import org.apache.wicket.protocol.ws.api.WebSocketRequestHandler;
import org.apache.wicket.protocol.ws.api.WebSocketResource;
import org.apache.wicket.protocol.ws.api.message.TextMessage;
import org.apache.wicket.request.cycle.RequestCycle;
import org.apache.wicket.request.resource.AbstractResource;
import org.apache.wicket.request.resource.IResource;
import org.apache.wicket.request.resource.ResourceReference;
import org.eclipse.jetty.ee11.servlet.FilterHolder;
import org.eclipse.jetty.ee11.servlet.ServletContextHandler;
import org.eclipse.jetty.ee11.websocket.jakarta.server.config.JakartaWebSocketServletContainerInitializer;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.server.ServerConnector;
import org.eclipse.jetty.util.component.LifeCycle;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * Sends messages over a WebSocket connection for longer than its HTTP session may be idle, in
 * Jetty, and checks whether the session is still there afterwards.
 */
class SessionKeptAliveByMessagesTest
{
	private final WebSocketContainer client = ContainerProvider.getWebSocketContainer();

	private Server server;

	@AfterEach
	void stop() throws Exception
	{
		LifeCycle.stop(client);
		if (server != null)
		{
			server.stop();
		}
	}

	@Test
	void messagesKeepTheSessionAlive() throws Exception
	{
		start(true);
		String cookie = startSession();
		String id = sessionId(cookie);

		sendMessagesForTwoSeconds(cookie);

		assertEquals(id, sessionId(cookie));
	}

	@Test
	void messagesDoNotKeepTheSessionAliveByDefault() throws Exception
	{
		start(false);
		String cookie = startSession();
		String id = sessionId(cookie);

		sendMessagesForTwoSeconds(cookie);

		assertNotEquals(id, sessionId(cookie));
	}

	private void start(boolean sessionKeptAliveByMessages) throws Exception
	{
		ServletContextHandler context = new ServletContextHandler(ServletContextHandler.SESSIONS);
		context.setContextPath("/ctx");
		context.getSessionHandler().setMaxInactiveInterval(1);
		FilterHolder filter = new FilterHolder(
			new JavaxWebSocketFilter(new EchoApplication(sessionKeptAliveByMessages)));
		filter.setName("app");
		filter.setInitParameter(WicketFilter.FILTER_MAPPING_PARAM, "/*");
		context.addFilter(filter, "/*", EnumSet.of(DispatcherType.REQUEST));
		JakartaWebSocketServletContainerInitializer.configure(context,
			(servletContext, container) -> container.addEndpoint(new WicketServerEndpointConfig()));
		server = new Server(0);
		server.setHandler(context);
		server.start();
	}

	/**
	 * @return the cookie of a new HTTP session, with a Wicket session bound to it
	 */
	private String startSession() throws IOException
	{
		HttpURLConnection connection = openSessionConnection();
		connection.getInputStream().close();
		return connection.getHeaderField("Set-Cookie").split(";")[0];
	}

	/**
	 * @return the id of the HTTP session that the cookie leads to, a new one when that session has
	 *         ended
	 */
	private String sessionId(String cookie) throws IOException
	{
		HttpURLConnection connection = openSessionConnection();
		connection.setRequestProperty("Cookie", cookie);
		try (InputStream body = connection.getInputStream())
		{
			return new String(body.readAllBytes(), StandardCharsets.UTF_8);
		}
	}

	private HttpURLConnection openSessionConnection() throws IOException
	{
		return (HttpURLConnection)URI.create(url("http", "/ctx/session")).toURL().openConnection();
	}

	private void sendMessagesForTwoSeconds(String cookie) throws Exception
	{
		BlockingQueue<String> replies = new LinkedBlockingQueue<>();
		ClientEndpointConfig config = ClientEndpointConfig.Builder.create()
			.configurator(new ClientEndpointConfig.Configurator()
			{
				@Override
				public void beforeRequest(Map<String, List<String>> headers)
				{
					headers.put("Cookie", List.of(cookie));
				}
			})
			.build();
		try (Session session = client.connectToServer(new Endpoint()
		{
			@Override
			public void onOpen(Session session, EndpointConfig config)
			{
				session.addMessageHandler(String.class, replies::add);
			}
		}, config, URI.create(url("ws",
			"/ctx/wicket/websocket?wicket-app-name=app&resourceName=echo&wicket-ajax-baseurl=."))))
		{
			for (int i = 0; i < 8; i++)
			{
				session.getBasicRemote().sendText("message " + i);
				assertEquals("echo:message " + i, replies.poll(5, TimeUnit.SECONDS));
				Thread.sleep(250);
			}
		}
	}

	private String url(String scheme, String path)
	{
		int port = ((ServerConnector)server.getConnectors()[0]).getLocalPort();
		return scheme + "://localhost:" + port + path;
	}

	private static class EchoApplication extends WebApplication
	{
		private final boolean sessionKeptAliveByMessages;

		private EchoApplication(boolean sessionKeptAliveByMessages)
		{
			this.sessionKeptAliveByMessages = sessionKeptAliveByMessages;
		}

		@Override
		public Class<? extends Page> getHomePage()
		{
			return MockHomePage.class;
		}

		@Override
		protected void init()
		{
			super.init();
			WebSocketSettings.Holder.get(this)
				.setSessionKeptAliveByMessages(sessionKeptAliveByMessages);
			getSharedResources().add("echo", new WebSocketResource()
			{
				@Override
				protected void onMessage(WebSocketRequestHandler handler, TextMessage message)
				{
					handler.push("echo:" + message.getText());
				}
			});
			mountResource("/session", new ResourceReference("session")
			{
				@Override
				public IResource getResource()
				{
					return new SessionResource();
				}
			});
		}
	}

	/**
	 * Binds the Wicket session and answers the id of the HTTP session.
	 */
	private static class SessionResource extends AbstractResource
	{
		@Override
		protected ResourceResponse newResourceResponse(Attributes attributes)
		{
			org.apache.wicket.Session.get().bind();
			String id = ((HttpServletRequest)RequestCycle.get().getRequest().getContainerRequest())
				.getSession()
				.getId();
			ResourceResponse response = new ResourceResponse();
			response.setContentType("text/plain");
			response.setWriteCallback(new WriteCallback()
			{
				@Override
				public void writeData(Attributes attributes)
				{
					attributes.getResponse().write(id);
				}
			});
			return response;
		}
	}
}
