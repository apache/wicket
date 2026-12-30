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

import java.nio.ByteBuffer;

import jakarta.servlet.http.HttpSession;
import jakarta.websocket.EndpointConfig;
import jakarta.websocket.MessageHandler;
import jakarta.websocket.Session;

import org.apache.wicket.protocol.http.WebApplication;
import org.apache.wicket.protocol.ws.api.AbstractWebSocketProcessor;

/**
 * An {@link org.apache.wicket.protocol.ws.api.IWebSocketProcessor processor} that integrates with
 * JSR 356 {@link Session web socket} implementation.
 *
 * @since 7.0.0
 */
public class JavaxWebSocketProcessor extends AbstractWebSocketProcessor
{
	private final HttpSession.Accessor sessionAccessor;

	private final JavaxWebSocketConnection connection;

	/**
	 * Constructor.
	 *
	 * @param session
	 *            the WebSocket session
	 * @param application
	 *            the {@link org.apache.wicket.protocol.http.WebApplication}
	 * @param endpointConfig
	 *            the {@link jakarta.websocket.EndpointConfig}
	 */
	public JavaxWebSocketProcessor(final Session session, final WebApplication application, EndpointConfig endpointConfig)
	{
		this(new JavaxUpgradeHttpRequest(session, endpointConfig), session, application);
	}

	private JavaxWebSocketProcessor(final JavaxUpgradeHttpRequest request, final Session session,
		final WebApplication application)
	{
		super(request, application);

		sessionAccessor = request.getSessionAccessor();

		connection = new JavaxWebSocketConnection(session, this);
		onConnect(connection);

		session.addMessageHandler(new StringMessageHandler());
		session.addMessageHandler(new BinaryMessageHandler());
	}

	@Override
	public void onOpen(Object containerConnection)
	{
	}

	void connectionClosed()
	{
		connection.closed();
	}

	/**
	 * Accesses the HTTP session through the {@link HttpSession.Accessor} obtained during the
	 * handshake.
	 */
	@Override
	protected void accessSession()
	{
		if (sessionAccessor != null)
		{
			try
			{
				sessionAccessor.access(session -> {
				});
			}
			catch (IllegalStateException ended)
			{
				// ended, or its id changed: the lookup of the session for the message decides
			}
		}
	}

	private class StringMessageHandler implements MessageHandler.Whole<String>
	{
		@Override
		public void onMessage(String message)
		{
			JavaxWebSocketProcessor.this.onMessage(message);
		}
	}

	private class BinaryMessageHandler implements MessageHandler.Whole<ByteBuffer>
	{
		@Override
		public void onMessage(ByteBuffer message)
		{
			byte[] array = message.array();
			JavaxWebSocketProcessor.this.onMessage(array, 0, array.length);
		}
	}


}
