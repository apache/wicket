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

import java.net.URI;
import java.util.EnumSet;
import java.util.List;

import jakarta.servlet.DispatcherType;
import jakarta.websocket.ClientEndpointConfig;
import jakarta.websocket.ContainerProvider;
import jakarta.websocket.Endpoint;
import jakarta.websocket.EndpointConfig;
import jakarta.websocket.Session;
import jakarta.websocket.WebSocketContainer;

import org.apache.wicket.mock.MockApplication;
import org.apache.wicket.protocol.http.WicketFilter;
import org.apache.wicket.protocol.ws.WebSocketSettings;
import org.eclipse.jetty.ee11.servlet.FilterHolder;
import org.eclipse.jetty.ee11.servlet.ServletContextHandler;
import org.eclipse.jetty.ee11.websocket.jakarta.server.config.JakartaWebSocketServletContainerInitializer;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.server.ServerConnector;
import org.eclipse.jetty.util.component.LifeCycle;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Negotiates the subprotocols of the {@link WebSocketSettings} in the handshake of
 * {@link WicketEndpoint}, deployed in Jetty.
 */
class WicketServerEndpointConfigTest
{
	private final WebSocketContainer client = ContainerProvider.getWebSocketContainer();

	private Server server;

	@BeforeEach
	void start() throws Exception
	{
		ServletContextHandler context = new ServletContextHandler(ServletContextHandler.SESSIONS);
		context.setContextPath("/ctx");
		addApplication(context, "chatApplication", "chat");
		addApplication(context, "plainApplication");
		JakartaWebSocketServletContainerInitializer.configure(context,
			(servletContext, container) -> container.addEndpoint(new WicketServerEndpointConfig()));
		server = new Server(0);
		server.setHandler(context);
		server.start();
	}

	private static void addApplication(ServletContextHandler context, String name,
		String... subprotocols)
	{
		FilterHolder filter = new FilterHolder(new JavaxWebSocketFilter(new MockApplication()
		{
			@Override
			protected void init()
			{
				super.init();
				WebSocketSettings.Holder.get(this).setSubprotocols(subprotocols);
			}
		}));
		filter.setName(name);
		filter.setInitParameter(WicketFilter.FILTER_MAPPING_PARAM, "/" + name + "/*");
		context.addFilter(filter, "/" + name + "/*", EnumSet.of(DispatcherType.REQUEST));
	}

	@AfterEach
	void stop() throws Exception
	{
		LifeCycle.stop(client);
		server.stop();
	}

	@Test
	void selectsTheFirstRequestedSubprotocolThatAnApplicationSets() throws Exception
	{
		assertEquals("chat", negotiatedSubprotocol("other", "chat"));
	}

	@Test
	void selectsNoSubprotocolThatNoApplicationSets() throws Exception
	{
		assertEquals("", negotiatedSubprotocol("other"));
	}

	private String negotiatedSubprotocol(String... requested) throws Exception
	{
		int port = ((ServerConnector)server.getConnectors()[0]).getLocalPort();
		ClientEndpointConfig config = ClientEndpointConfig.Builder.create()
			.preferredSubprotocols(List.of(requested))
			.build();
		try (Session session = client.connectToServer(new Endpoint()
		{
			@Override
			public void onOpen(Session session, EndpointConfig config)
			{
			}
		}, config, URI.create("ws://localhost:" + port + "/ctx/wicket/websocket")))
		{
			return session.getNegotiatedSubprotocol();
		}
	}
}
