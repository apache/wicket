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
package org.apache.wicket.protocol.ws.api;

import static java.util.Collections.singletonList;

import java.util.Collection;

import org.apache.wicket.Application;
import org.apache.wicket.protocol.ws.WebSocketSettings;
import org.apache.wicket.protocol.ws.api.message.ConnectedMessage;
import org.apache.wicket.protocol.ws.api.message.IWebSocketPushMessage;
import org.apache.wicket.protocol.ws.api.registry.IKey;
import org.apache.wicket.protocol.ws.api.registry.IWebSocketConnectionRegistry;
import org.apache.wicket.protocol.ws.concurrent.Executor;
import org.apache.wicket.util.lang.Args;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Allows pushing events for processing to Pages that have active web sockets.
 *
 * @since 6.4
 * @author Mikko Tiihonen
 */
public class WebSocketPushBroadcaster
{
	private static final Logger LOG = LoggerFactory.getLogger(WebSocketPushBroadcaster.class);

	private final IWebSocketConnectionRegistry registry;

	public WebSocketPushBroadcaster(IWebSocketConnectionRegistry registry)
	{
		Args.notNull(registry, "registry");

		this.registry = registry;
	}

	/**
	 * Processes the given message in the page and session identified by the given Web Socket connection.
	 * The message is sent as an event to the Page and components of the session allowing the components
	 * to be updated.
	 *
	 * This method can be invoked from any thread, even a non-wicket thread. By default all processing
	 * is done in the caller thread, unless that thread is handling a request: then it is done in
	 * background threads, and this method can return before the message is pushed. Use
	 * {@link WebSocketSettings#setWebSocketPushMessageExecutor(org.apache.wicket.protocol.ws.concurrent.Executor)}
	 * to change that.
	 *
	 * If the given connection is no longer open then the broadcast is silently ignored. A failure
	 * to push the message is logged.
	 *
	 * @param connection
	 *			The Web Socket connection that identifies the page and session
	 * @param message
	 *			The push message event
	 */
	public void broadcast(ConnectedMessage connection, IWebSocketPushMessage message)
	{
		Args.notNull(connection, "connection");
		Args.notNull(message, "message");

		Application application = connection.getApplication();
		String sessionId = connection.getSessionId();
		IKey key = connection.getKey();
		IWebSocketConnection wsConnection = registry.getConnection(application, sessionId, key);
		if (wsConnection == null)
		{
			return;
		}
		process(application, singletonList(wsConnection), message);
	}

	/**
	 * Processes the given message in all pages that have active Web Socket connections.
	 * The message is sent as an event to the Page and components of the session allowing the components
	 * to be updated.
	 *
	 * This method can be invoked from any thread, even a non-wicket thread. By default all processing
	 * is done in the caller thread, unless that thread is handling a request: then it is done in
	 * background threads, and this method can return before the message is pushed. Use
	 * {@link WebSocketSettings#setWebSocketPushMessageExecutor(org.apache.wicket.protocol.ws.concurrent.Executor)}
	 * to change that.
	 *
	 * If some connections are not in valid state they are silently ignored. A failure to push the
	 * message over one of them is logged, and does not keep it from the others.
	 *
	 * @param application
	 *			The wicket application
	 * @param message
	 *			The push message event
	 */
	public void broadcastAll(Application application, IWebSocketPushMessage message)
	{
		Args.notNull(application, "application");
		Args.notNull(message, "message");

		Collection<IWebSocketConnection> wsConnections = registry.getConnections(application);
		if (wsConnections == null)
		{
			return;
		}
		process(application, wsConnections, message);
	}

	/**
	 * Processes the given message in all pages in a given session that have active Web Socket connections.
	 * The message is sent as an event to the Page and components of the session allowing the components
	 * to be updated.
	 *
	 * This method can be invoked from any thread, even a non-wicket thread. By default all processing
	 * is done in the caller thread, unless that thread is handling a request: then it is done in
	 * background threads, and this method can return before the message is pushed. Use
	 * {@link WebSocketSettings#setWebSocketPushMessageExecutor(org.apache.wicket.protocol.ws.concurrent.Executor)}
	 * to change that.
	 *
	 * If some connections are not in valid state they are silently ignored. A failure to push the
	 * message over one of them is logged, and does not keep it from the others.
	 *
	 * @param application
	 *			The wicket application
	 *
	 * @param sessionId
	 *         The session ID
	 * @param message
	 *			The push message event
	 */
	public void broadcastAllInSession(Application application, String sessionId, IWebSocketPushMessage message)
	{
		Args.notNull(application, "application");
		Args.notNull(message, "message");
		Args.notNull(sessionId, "sessionId");

		Collection<IWebSocketConnection> wsConnections = registry.getConnections(application, sessionId);
		if (wsConnections == null || wsConnections.isEmpty())
		{
			return;
		}
		process(application, wsConnections, message);
	}

	/**
	 * Processes the given message in all pages in a given session that have active Web Socket connections and match
	 * the given filter. The message is sent as an event to the Page and components of the session allowing the components
	 * to be updated.
	 *
	 * This method can be invoked from any thread, even a non-wicket thread. By default all processing
	 * is done in the caller thread, unless that thread is handling a request: then it is done in
	 * background threads, and this method can return before the message is pushed. Use
	 * {@link WebSocketSettings#setWebSocketPushMessageExecutor(org.apache.wicket.protocol.ws.concurrent.Executor)}
	 * to change that.
	 *
	 * If some connections are not in valid state they are silently ignored. A failure to push the
	 * message over one of them is logged, and does not keep it from the others.
	 *
	 * @param application
	 *			The wicket application
	 *
	 * @param connectionsFilter
	 *         the {@link org.apache.wicket.protocol.ws.api.registry.IWebSocketConnectionRegistry.IConnectionsFilter}
	 * @param message
	 *			The push message event
	 */
	public void broadcastAllMatchingFilter(Application application, IWebSocketConnectionRegistry.IConnectionsFilter connectionsFilter, IWebSocketPushMessage message)
	{
		Args.notNull(application, "application");
		Args.notNull(message, "message");
		Args.notNull(connectionsFilter, "connectionsFilter");

		Collection<IWebSocketConnection> wsConnections = registry.getConnections(application, connectionsFilter);
		if (wsConnections == null  || wsConnections.isEmpty())
		{
			return;
		}
		process(application, wsConnections, message);
	}

	private void process(final Application application, final Collection<IWebSocketConnection> wsConnections,
	                     final IWebSocketPushMessage message)
	{
		WebSocketSettings webSocketSettings = WebSocketSettings.Holder.get(application);
		Executor executor = webSocketSettings.getWebSocketPushMessageExecutor();
		for (final IWebSocketConnection wsConnection : wsConnections)
		{
			try
			{
				executor.run(() -> push(webSocketSettings, wsConnection, message));
			}
			catch (RuntimeException e)
			{
				// the executor rejected the push
				logFailure(wsConnection, e);
			}
		}
	}

	private static void push(WebSocketSettings webSocketSettings, IWebSocketConnection wsConnection,
		IWebSocketPushMessage message)
	{
		// caught here, because the executor may run this in another thread
		try
		{
			if (webSocketSettings.isAsynchronousPush())
			{
				wsConnection.sendMessageAsync(message,
					webSocketSettings.getAsynchronousPushTimeout());
			}
			else
			{
				wsConnection.sendMessage(message);
			}
		}
		catch (RuntimeException e)
		{
			logFailure(wsConnection, e);
		}
	}

	private static void logFailure(IWebSocketConnection wsConnection, RuntimeException e)
	{
		LOG.error("An error occurred while pushing a message over the WebSocket connection " +
			"with key '{}'", wsConnection.getKey(), e);
	}
}
