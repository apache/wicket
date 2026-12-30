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
package org.apache.wicket.protocol.ws.api.registry;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;

import org.apache.wicket.Application;
import org.apache.wicket.mock.MockApplication;
import org.apache.wicket.protocol.ws.api.IWebSocketConnection;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * Tests for {@link SimpleWebSocketConnectionRegistry}.
 */
@Timeout(60)
class SimpleWebSocketConnectionRegistryTest
{
	private static final String SESSION_ID = "session";

	private static final int ROUNDS = 10_000;

	private final Application application = new MockApplication();

	private final SimpleWebSocketConnectionRegistry registry = new SimpleWebSocketConnectionRegistry();

	private final IKey oldPage = new PageIdKey(1);

	private final IKey newPage = new PageIdKey(2);

	/**
	 * A browser that goes from one page to the next closes the only connection of its session while
	 * it opens another one.
	 */
	@Test
	void connectionOpenedWhileLastOneIsRemovedByKey() throws Exception
	{
		openWhileClosing(connection -> registry.removeConnection(application, SESSION_ID, oldPage));
	}

	/**
	 * The same for the method that only removes the given connection.
	 */
	@Test
	void connectionOpenedWhileLastOneIsRemoved() throws Exception
	{
		openWhileClosing(
			connection -> registry.removeConnection(application, SESSION_ID, oldPage, connection));
	}

	@Test
	void replacedConnectionIsNotRemoved()
	{
		IWebSocketConnection replaced = mock(IWebSocketConnection.class);
		IWebSocketConnection current = mock(IWebSocketConnection.class);
		registry.setConnection(application, SESSION_ID, oldPage, replaced);
		registry.setConnection(application, SESSION_ID, oldPage, current);

		registry.removeConnection(application, SESSION_ID, oldPage, replaced);
		assertSame(current, registry.getConnection(application, SESSION_ID, oldPage));

		registry.removeConnection(application, SESSION_ID, oldPage, current);
		assertNull(registry.getConnection(application, SESSION_ID, oldPage));
		assertTrue(registry.getConnections(application).isEmpty());
	}

	private void openWhileClosing(Consumer<IWebSocketConnection> close) throws Exception
	{
		IWebSocketConnection closing = mock(IWebSocketConnection.class);
		IWebSocketConnection opening = mock(IWebSocketConnection.class);
		CyclicBarrier start = new CyclicBarrier(2);
		ExecutorService executor = Executors.newSingleThreadExecutor();
		int lost = 0;
		try
		{
			for (int i = 0; i < ROUNDS; i++)
			{
				registry.setConnection(application, SESSION_ID, oldPage, closing);

				Future<?> closed = executor.submit(() -> {
					start.await();
					close.accept(closing);
					return null;
				});
				start.await();
				registry.setConnection(application, SESSION_ID, newPage, opening);
				closed.get();

				if (registry.getConnection(application, SESSION_ID, newPage) != opening)
				{
					lost++;
				}
				assertNull(registry.getConnection(application, SESSION_ID, oldPage));
				registry.removeConnection(application, SESSION_ID, newPage);
			}
		}
		finally
		{
			executor.shutdownNow();
		}
		assertEquals(0, lost, "open connections missing from the registry");
	}
}
