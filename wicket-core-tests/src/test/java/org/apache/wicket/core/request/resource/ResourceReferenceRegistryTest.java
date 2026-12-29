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
package org.apache.wicket.core.request.resource;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.instanceOf;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.apache.wicket.request.resource.CssPackageResource;
import org.apache.wicket.request.resource.IResource;
import org.apache.wicket.request.resource.PackageResource;
import org.apache.wicket.request.resource.PackageResourceReference;
import org.apache.wicket.request.resource.ResourceReference;
import org.apache.wicket.request.resource.ResourceReferenceRegistry;
import org.apache.wicket.request.resource.SharedResourceReference;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.Test;

/**
 * Tests for {@link ResourceReferenceRegistry}
 */
class ResourceReferenceRegistryTest extends WicketTestCase
{

	/**
	 * https://issues.apache.org/jira/browse/WICKET-3890
	 */
	@Test
	void addRemove()
	{
		RRR registry = new RRR();
		assertEquals(0, registry.getSize());

		ResourceReference reference = new PackageResourceReference(
			ResourceReferenceRegistryTest.class, "test");
		registry.registerResourceReference(reference);
		assertEquals(1, registry.getSize());

		registry.unregisterResourceReference(reference.getKey());
		assertEquals(0, registry.getSize());
	}

	/**
	 * {@link SharedResourceReference} cannot be added in {@link ResourceReferenceRegistry}. It is
	 * just a shortcut to find already registered {@link IResource} or to create a new
	 * {@link PackageResource} and register it
	 */
	@Test
	void addSharedResourceReference()
	{
		RRR registry = new RRR();
		assertEquals(0, registry.getSize());

		ResourceReference reference = new SharedResourceReference(
			ResourceReferenceRegistryTest.class, "test");
		registry.registerResourceReference(reference);
		assertEquals(0, registry.getSize());
	}

	@Test
	void setNullResourceReferenceFactoryStillUsesTheDefault()
	{
		RRR registry = new RRR();
		registry.setResourceReferenceFactory(null);
		ResourceReference.Key key = new ResourceReference.Key(ResourceReferenceRegistryTest.class.getName(),
				"a.css", null, null, null);
		ResourceReference reference = registry.createDefaultResourceReference(key);
		assertThat(reference, instanceOf(ResourceReference.class));
		assertThat(reference.getResource(), instanceOf(CssPackageResource.class));
	}

	@Test
	void createLessResourceReference()
	{
		RRR registry = new RRR();
		registry.setResourceReferenceFactory(new LessResourceReferenceTest.LessResourceReferenceFactory());
		ResourceReference.Key key = new ResourceReference.Key(ResourceReferenceRegistryTest.class.getName(),
				"LessResourceReference.less", null, null, null);
		ResourceReference reference = registry.createDefaultResourceReference(key);
		assertThat(reference, instanceOf(LessResourceReferenceTest.LessResourceReference.class));
		assertThat(reference.getResource(), instanceOf(LessResourceReferenceTest.LessPackageResource.class));
	}

	@Test
	void unregistrableAutoCreatedReferenceIsNotQueuedInAutoAddedCache()
	{
		RRR registry = new RRR();
		registry.setResourceReferenceFactory(key -> new SharedResourceReference(key.getScopeClass(), key.getName()));

		ResourceReference.Key key = new ResourceReference.Key(
			ResourceReferenceRegistryTest.class.getName(), "shared.js", null, null, null);
		ResourceReference reference = registry.getResourceReference(key, true, true);

		assertNotNull(reference);
		assertEquals(0, registry.getSize());
		assertEquals(0, registry.getAutoAddedCacheSize());
	}

	@Test
	void concurrentAutoAddForSameKeyDoesNotDuplicateQueueEntries() throws Exception
	{
		int threadCount = 8;
		int rounds = 50;
		ExecutorService executor = Executors.newFixedThreadPool(threadCount);
		try
		{
			for (int round = 0; round < rounds; round++)
			{
				RRR registry = new RRR();
				registry.setResourceReferenceFactory(PackageResourceReference::new);
				ResourceReference.Key key = new ResourceReference.Key(
					ResourceReferenceRegistryTest.class.getName(), "concurrent-" + round + ".js",
					null, null, null);

				CountDownLatch ready = new CountDownLatch(threadCount);
				CountDownLatch start = new CountDownLatch(1);
				List<Future<ResourceReference>> futures = new ArrayList<>(threadCount);

				for (int i = 0; i < threadCount; i++)
				{
					futures.add(executor.submit(() -> {
						ready.countDown();
						start.await();
						return registry.getResourceReference(key, true, true);
					}));
				}

				assertTrue(ready.await(5, TimeUnit.SECONDS));
				start.countDown();

				ResourceReference first = futures.get(0).get(5, TimeUnit.SECONDS);
				assertNotNull(first);
				for (int i = 1; i < threadCount; i++)
				{
					assertSame(first, futures.get(i).get(5, TimeUnit.SECONDS));
				}

				assertEquals(1, registry.getSize(), "Registry size mismatch on round " + round);
				assertEquals(1, registry.getAutoAddedCacheSize(),
					"Auto-added queue should not contain duplicate keys on round " + round);
			}
		}
		finally
		{
			executor.shutdownNow();
		}
	}

	@Test
	void concurrentEvictionAndCapacityChangesDoNotThrow() throws Exception
	{
		int threadCount = 8;
		RRR registry = new RRR();
		registry.setResourceReferenceFactory(PackageResourceReference::new);
		registry.setAutoAddedCapacity(2);

		ExecutorService executor = Executors.newFixedThreadPool(threadCount);
		try
		{
			CountDownLatch ready = new CountDownLatch(threadCount);
			CountDownLatch start = new CountDownLatch(1);
			List<Future<?>> futures = new ArrayList<>(threadCount);

			for (int t = 0; t < threadCount; t++)
			{
				final int worker = t;
				futures.add(executor.submit(() -> {
					ready.countDown();
					start.await();
					for (int i = 0; i < 200; i++)
					{
						ResourceReference.Key key = new ResourceReference.Key(
							ResourceReferenceRegistryTest.class.getName(),
							"evict-" + worker + "-" + i + ".js", null, null, null);
						registry.getResourceReference(key, true, true);
						if (i % 10 == 0)
						{
							registry.clearAutoAddedEntries();
						}
						if (worker == 0 && i % 15 == 0)
						{
							registry.setAutoAddedCapacity(-1);
							registry.getAutoAddedCacheSize();
							registry.setAutoAddedCapacity(2);
						}
						if (i % 7 == 0)
						{
							registry.unregisterResourceReference(key);
						}
					}
					return null;
				}));
			}

			assertTrue(ready.await(5, TimeUnit.SECONDS));
			start.countDown();
			for (Future<?> future : futures)
			{
				future.get(15, TimeUnit.SECONDS);
			}
		}
		finally
		{
			executor.shutdownNow();
		}
	}

	class RRR extends ResourceReferenceRegistry
	{
		// make it public for the test
		@Override
		public ResourceReference createDefaultResourceReference(ResourceReference.Key key) {
			return super.createDefaultResourceReference(key);
		}
	}
}
