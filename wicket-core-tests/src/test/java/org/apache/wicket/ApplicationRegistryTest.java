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
package org.apache.wicket;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.apache.wicket.core.util.string.ComponentRenderer;
import org.apache.wicket.mock.MockApplication;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * Tests the registry behind {@link Application#get(String)}, which all applications in a class
 * loader share.
 */
@Timeout(60)
class ApplicationRegistryTest
{
	private static final int THREADS = 4;

	@Test
	void nameIsGivenToOneApplicationOnly() throws Exception
	{
		int names = 1000;
		String prefix = UUID.randomUUID() + "-";
		CyclicBarrier sameName = new CyclicBarrier(THREADS);

		int named = sumOfAllThreads(() -> {
			int succeeded = 0;
			for (int i = 0; i < names; i++)
			{
				String name = prefix + i;
				MockApplication application = new MockApplication();
				sameName.await();
				try
				{
					application.setName(name);
					succeeded++;
				}
				catch (IllegalStateException nameIsTaken)
				{
					assertNull(application.getName());
					assertEquals(name, Application.get(name).getName());
				}
			}
			return succeeded;
		});

		assertEquals(names, named);
	}

	/**
	 * Each {@link ComponentRenderer} registers an application of its own, at any time and from any
	 * thread.
	 */
	@Test
	void renderersLeaveTheRegistryAsTheyFoundIt() throws Exception
	{
		MockApplication running = new MockApplication();
		running.setName(UUID.randomUUID().toString());
		int before = Application.getApplicationKeys().size();

		sumOfAllThreads(() -> {
			for (int i = 0; i < 1000; i++)
			{
				new ComponentRenderer().destroy();
				assertSame(running, Application.get(running.getName()));
			}
			return 0;
		});

		assertEquals(before, Application.getApplicationKeys().size());
	}

	@Test
	void noApplicationWithoutAKey()
	{
		assertNull(Application.get(null));
	}

	private static int sumOfAllThreads(Callable<Integer> task) throws Exception
	{
		CyclicBarrier start = new CyclicBarrier(THREADS);
		ExecutorService executor = Executors.newFixedThreadPool(THREADS);
		try
		{
			List<Future<Integer>> results = new ArrayList<>();
			for (int i = 0; i < THREADS; i++)
			{
				results.add(executor.submit(() -> {
					start.await();
					return task.call();
				}));
			}
			int sum = 0;
			for (Future<Integer> result : results)
			{
				sum += result.get();
			}
			return sum;
		}
		finally
		{
			executor.shutdownNow();
		}
	}
}
