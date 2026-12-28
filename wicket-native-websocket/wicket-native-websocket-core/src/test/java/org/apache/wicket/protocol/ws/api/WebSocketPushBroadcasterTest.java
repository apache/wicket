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

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.apache.wicket.Application;
import org.apache.wicket.protocol.ws.WebSocketSettings;
import org.apache.wicket.protocol.ws.api.message.IWebSocketPushMessage;
import org.apache.wicket.protocol.ws.api.registry.IWebSocketConnectionRegistry;
import org.apache.wicket.request.cycle.RequestCycle;
import org.apache.wicket.util.tester.WicketTester;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Tests that {@link WebSocketPushBroadcaster} pushes a message over every connection it is
 * broadcast to.
 */
class WebSocketPushBroadcasterTest
{
	private final IWebSocketPushMessage message = new IWebSocketPushMessage()
	{
	};

	private WicketTester tester;

	private Application application;

	private IWebSocketConnectionRegistry registry;

	@BeforeEach
	void before()
	{
		tester = new WicketTester();
		application = tester.getApplication();
		registry = mock(IWebSocketConnectionRegistry.class);
	}

	@AfterEach
	void after()
	{
		tester.destroy();
	}

	@Test
	void broadcastAllFromARequestReachesConnectionsBeyondTheBusyThreads() throws Exception
	{
		CountDownLatch busy = new CountDownLatch(1);
		CountDownLatch reached = new CountDownLatch(20);
		List<IWebSocketConnection> connections = new ArrayList<>();
		for (int i = 0; i < 20; i++)
		{
			IWebSocketConnection connection = mock(IWebSocketConnection.class);
			doAnswer(invocation -> {
				busy.await();
				reached.countDown();
				return null;
			}).when(connection).sendMessage(any(IWebSocketPushMessage.class));
			connections.add(connection);
		}
		when(registry.getConnections(application)).thenReturn(connections);
		assertNotNull(RequestCycle.get());

		try
		{
			new WebSocketPushBroadcaster(registry).broadcastAll(application, message);
		}
		finally
		{
			busy.countDown();
		}

		assertTrue(reached.await(10, TimeUnit.SECONDS));
	}

	@Test
	void failureOverOneConnectionDoesNotKeepTheMessageFromTheOthers()
	{
		WebSocketSettings.Holder.get(application)
			.setWebSocketPushMessageExecutor(new WebSocketSettings.SameThreadExecutor());
		IWebSocketConnection failing = mock(IWebSocketConnection.class);
		doThrow(new IllegalStateException("The connection is closed."))
			.when(failing).sendMessage(message);
		IWebSocketConnection other = mock(IWebSocketConnection.class);
		when(registry.getConnections(application)).thenReturn(List.of(failing, other));

		new WebSocketPushBroadcaster(registry).broadcastAll(application, message);

		verify(other).sendMessage(message);
	}

	@Test
	void failureInAnotherThreadDoesNotReachTheExecutor()
	{
		List<Runnable> pushes = new ArrayList<>();
		WebSocketSettings.Holder.get(application).setWebSocketPushMessageExecutor(pushes::add);
		IWebSocketConnection failing = mock(IWebSocketConnection.class);
		doThrow(new IllegalStateException("The connection is closed."))
			.when(failing).sendMessage(message);
		when(registry.getConnections(application)).thenReturn(List.of(failing));

		new WebSocketPushBroadcaster(registry).broadcastAll(application, message);

		assertEquals(1, pushes.size());
		assertDoesNotThrow(pushes.get(0)::run);
		verify(failing).sendMessage(message);
	}

	@Test
	void rejectedPushDoesNotKeepTheMessageFromTheOthers()
	{
		IWebSocketConnection rejected = mock(IWebSocketConnection.class);
		IWebSocketConnection other = mock(IWebSocketConnection.class);
		AtomicBoolean first = new AtomicBoolean(true);
		WebSocketSettings.Holder.get(application).setWebSocketPushMessageExecutor(command -> {
			if (first.getAndSet(false))
			{
				throw new RejectedExecutionException();
			}
			command.run();
		});
		when(registry.getConnections(application)).thenReturn(List.of(rejected, other));

		new WebSocketPushBroadcaster(registry).broadcastAll(application, message);

		verify(other).sendMessage(message);
	}
}
