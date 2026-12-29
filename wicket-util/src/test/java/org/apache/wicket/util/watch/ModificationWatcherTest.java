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
package org.apache.wicket.util.watch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

/**
 * Tests for {@link ModificationWatcher}.
 */
class ModificationWatcherTest
{
	private static final class TestModifiable implements IModifiable
	{
		private final AtomicReference<Instant> lastModified;

		TestModifiable(Instant initial)
		{
			this.lastModified = new AtomicReference<>(initial);
		}

		void setLastModified(Instant lastModified)
		{
			this.lastModified.set(lastModified);
		}

		@Override
		public Instant lastModifiedTime()
		{
			return lastModified.get();
		}
	}

	@Test
	void addCheckModifiedAndRemove()
	{
		ModificationWatcher watcher = new ModificationWatcher();
		Instant initial = Instant.ofEpochSecond(1000);
		TestModifiable modifiable = new TestModifiable(initial);
		AtomicInteger notifications = new AtomicInteger();

		assertTrue(watcher.add(modifiable, changed -> notifications.incrementAndGet()));
		assertFalse(watcher.add(modifiable, changed -> notifications.incrementAndGet()));
		assertTrue(watcher.getEntries().contains(modifiable));

		watcher.checkModified();
		assertEquals(0, notifications.get());

		modifiable.setLastModified(initial.plusSeconds(10));
		watcher.checkModified();
		assertEquals(2, notifications.get());

		assertEquals(modifiable, watcher.remove(modifiable));
		assertNull(watcher.remove(modifiable));
		assertFalse(watcher.getEntries().contains(modifiable));

		modifiable.setLastModified(initial.plusSeconds(20));
		watcher.checkModified();
		assertEquals(2, notifications.get());
	}

	@Test
	void addModifiableWithNullLastModifiedTimeIsNotTracked()
	{
		ModificationWatcher watcher = new ModificationWatcher();
		TestModifiable modifiable = new TestModifiable(null);

		assertTrue(watcher.add(modifiable, changed -> {}));
		assertTrue(watcher.getEntries().isEmpty());
	}

	@Test
	void concurrentAddForSameModifiableDoesNotLoseListeners() throws Exception
	{
		int threadCount = 8;
		int rounds = 100;
		ExecutorService executor = Executors.newFixedThreadPool(threadCount);
		try
		{
			for (int round = 0; round < rounds; round++)
			{
				ModificationWatcher watcher = new ModificationWatcher();
				Instant initial = Instant.ofEpochSecond(1000 + round);
				TestModifiable modifiable = new TestModifiable(initial);
				AtomicInteger notifications = new AtomicInteger();
				AtomicInteger newlyAddedCount = new AtomicInteger();
				CountDownLatch ready = new CountDownLatch(threadCount);
				CountDownLatch start = new CountDownLatch(1);
				List<Future<?>> futures = new ArrayList<>(threadCount);

				for (int i = 0; i < threadCount; i++)
				{
					futures.add(executor.submit(() -> {
						ready.countDown();
						start.await();
						if (watcher.add(modifiable, changed -> notifications.incrementAndGet()))
						{
							newlyAddedCount.incrementAndGet();
						}
						return null;
					}));
				}

				assertTrue(ready.await(5, TimeUnit.SECONDS));
				start.countDown();
				for (Future<?> future : futures)
				{
					future.get(5, TimeUnit.SECONDS);
				}

				modifiable.setLastModified(initial.plusSeconds(5));
				watcher.checkModified();
				assertEquals(threadCount, notifications.get(),
					"All concurrently added listeners must be notified on round " + round);
				assertEquals(1, newlyAddedCount.get(),
					"Exactly one caller should observe initial registration on round " + round);
			}
		}
		finally
		{
			executor.shutdownNow();
		}
	}
}
