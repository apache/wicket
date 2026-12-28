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

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.annotation.Annotation;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import jakarta.servlet.ServletContainerInitializer;
import jakarta.servlet.annotation.HandlesTypes;
import jakarta.websocket.ClientEndpointConfig;
import jakarta.websocket.ContainerProvider;
import jakarta.websocket.Endpoint;
import jakarta.websocket.EndpointConfig;
import jakarta.websocket.OnMessage;
import jakarta.websocket.Session;
import jakarta.websocket.WebSocketContainer;
import jakarta.websocket.server.ServerEndpoint;

import org.eclipse.jetty.ee11.servlet.ServletContextHandler;
import org.eclipse.jetty.ee11.websocket.jakarta.server.config.JakartaWebSocketServletContainerInitializer;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.server.ServerConnector;
import org.eclipse.jetty.util.component.LifeCycle;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * Deploys the WebSocket support in a container that runs the servlet container initializers on
 * the class path and passes them the classes it scanned, as a container does for a web
 * application archive.
 */
class WicketEndpointInitializerTest
{
	private static final String WICKET_ENDPOINT = "/ctx/wicket/websocket";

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
	void deploysWicketEndpointNextToTheEndpointsOfTheApplication() throws Exception
	{
		Set<Class<?>> scanned = wicketClasses();
		scanned.add(OwnEndpoint.class);

		start(scanned, new JakartaWebSocketServletContainerInitializer());

		assertEquals("own:hello", exchange("/ctx/own", "hello"));
		assertDoesNotThrow(() -> connect(WICKET_ENDPOINT, new CompletableFuture<>()).close());
	}

	@Test
	void leavesTheDeploymentToTheApplicationWhenWicketIsNotScanned() throws Exception
	{
		start(Set.of(OwnEndpoint.class), new JakartaWebSocketServletContainerInitializer(
			(context, container) -> container.addEndpoint(new WicketServerEndpointConfig())));

		assertEquals("own:hello", exchange("/ctx/own", "hello"));
		assertDoesNotThrow(() -> connect(WICKET_ENDPOINT, new CompletableFuture<>()).close());
	}

	@Test
	void failsWhenTheApplicationDeploysWicketEndpointAsWell() throws Exception
	{
		Exception e = assertThrows(IllegalStateException.class,
			() -> start(wicketClasses(), new JakartaWebSocketServletContainerInitializer(
				(context, container) -> container.addEndpoint(new WicketServerEndpointConfig()))));

		assertTrue(e.getMessage().contains("WicketServerEndpointConfig"), e.getMessage());
	}

	private void start(Set<Class<?>> scanned, ServletContainerInitializer webSocketInitializer)
		throws Exception
	{
		List<ServletContainerInitializer> initializers = new ArrayList<>();
		initializers.add(webSocketInitializer);
		ServiceLoader.load(ServletContainerInitializer.class)
			.stream()
			.filter(provider -> provider.type().getPackage() == WicketEndpoint.class.getPackage())
			.forEach(provider -> initializers.add(provider.get()));

		ServletContextHandler context = new ServletContextHandler(ServletContextHandler.SESSIONS);
		context.setContextPath("/ctx");
		for (ServletContainerInitializer initializer : initializers)
		{
			context.addServletContainerInitializer(initializer,
				handledTypes(initializer, scanned).toArray(new Class<?>[0]));
		}
		server = new Server(0);
		server.setHandler(context);
		server.start();
	}

	private static Set<Class<?>> handledTypes(ServletContainerInitializer initializer,
		Set<Class<?>> scanned)
	{
		Set<Class<?>> handled = new HashSet<>();
		HandlesTypes handlesTypes = initializer.getClass().getAnnotation(HandlesTypes.class);
		for (Class<?> handledType : handlesTypes.value())
		{
			for (Class<?> type : scanned)
			{
				if (handledType.isAnnotation()
					? type.isAnnotationPresent(handledType.asSubclass(Annotation.class))
					: type != handledType && handledType.isAssignableFrom(type))
				{
					handled.add(type);
				}
			}
		}
		return handled;
	}

	private static Set<Class<?>> wicketClasses() throws Exception
	{
		Set<Class<?>> classes = new HashSet<>();
		Path root = Path.of(
			WicketEndpoint.class.getProtectionDomain().getCodeSource().getLocation().toURI());
		try (Stream<Path> files = Files.walk(root))
		{
			for (Path file : files.filter(f -> f.toString().endsWith(".class")).toList())
			{
				String name = root.relativize(file)
					.toString()
					.replace(file.getFileSystem().getSeparator(), ".")
					.replaceAll("\\.class$", "");
				if (!name.equals("module-info"))
				{
					classes.add(Class.forName(name, false, WicketEndpoint.class.getClassLoader()));
				}
			}
		}
		return classes;
	}

	private String exchange(String path, String text) throws Exception
	{
		CompletableFuture<String> reply = new CompletableFuture<>();
		try (Session session = connect(path, reply))
		{
			session.getBasicRemote().sendText(text);
			return reply.get(5, TimeUnit.SECONDS);
		}
	}

	private Session connect(String path, CompletableFuture<String> reply) throws Exception
	{
		int port = ((ServerConnector)server.getConnectors()[0]).getLocalPort();
		return client.connectToServer(new Endpoint()
		{
			@Override
			public void onOpen(Session session, EndpointConfig config)
			{
				session.addMessageHandler(String.class, reply::complete);
			}
		}, ClientEndpointConfig.Builder.create().build(),
			URI.create("ws://localhost:" + port + path));
	}

	/**
	 * An endpoint of the application itself.
	 */
	@ServerEndpoint("/own")
	public static class OwnEndpoint
	{
		/**
		 * @param text
		 *            the message of the client
		 * @return the reply
		 */
		@OnMessage
		public String echo(String text)
		{
			return "own:" + text;
		}
	}
}
