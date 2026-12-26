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
package org.apache.wicket.markup.html;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.apache.wicket.Application;
import org.apache.wicket.markup.html.SecurePackageResourceGuard.SimpleCache;
import org.apache.wicket.util.lang.Packages;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.Test;

/**
 * @author Juergen Donnerstag
 */
class SecurePackageResourceGuardTest extends WicketTestCase
{
	/**
	 * 
	 */
	@Test
	void accept()
	{
		SecurePackageResourceGuard guard = new SecurePackageResourceGuard();
		guard.setAllowAccessToRootResources(false);
		guard.addPattern("+*.gif");
		assertTrue(guard.accept(
			Packages.absolutePath(Application.class, "test.gif")));
		assertTrue(guard.accept(
			Packages.absolutePath(Application.class, "mydir/test.gif")));
		assertTrue(guard.accept("/root/mydir/test.gif"));
		assertTrue(guard.accept(
			Packages.absolutePath(Application.class, "../test.gif")));
		assertTrue(guard.accept(
			Packages.absolutePath(Application.class, "../../test.gif")));

		// web-inf (root package)
		assertFalse(guard.accept(
			Packages.absolutePath(Application.class, "../../../test.gif")));
		guard.setAllowAccessToRootResources(true);
		assertTrue(guard.accept(
			Packages.absolutePath(Application.class, "../../../test.gif")));

		boolean hit = false;
		try
		{
			// you can not go below root
			assertTrue(guard.accept(
				Packages.absolutePath(Application.class, "../../../../test.gif")));
		}
		catch (IllegalArgumentException ex)
		{
			hit = true;
		}
		assertTrue(hit, "Expected an IllegalArgumentException");
	}

	/**
	 * 
	 */
	@Test
	void acceptAbsolutePath()
	{
		SecurePackageResourceGuard guard = new SecurePackageResourceGuard();
		guard.addPattern("+*.gif");
		assertFalse(guard.accept("test.gif"));
		assertFalse(guard.accept("/test.gif"));
		assertTrue(guard.accept("mydir/test.gif"));
		assertTrue(guard.accept("/root/mydir/test.gif"));
	}

	/**
	 * 
	 */
	@Test
	void fileOnly()
	{
		SecurePackageResourceGuard guard = new SecurePackageResourceGuard();
		guard.setAllowAccessToRootResources(true);
		guard.addPattern("+**.gif");
		guard.addPattern("+*.gif*");
		guard.addPattern("+*.gi*");
		guard.addPattern("+test*.gif");

		assertTrue(guard.accept("test.gif"));
		assertTrue(guard.accept("mydir/test.gif"));
		assertTrue(guard.accept("/root/mydir/test.gif"));

		assertTrue(guard.accept("test.giX"));
		assertTrue(guard.accept("mydir/test.gifABCD"));
		assertTrue(guard.accept("mydir/testXXX.gif"));

		guard.addPattern("-**/testA.gif");
		assertFalse(guard.accept("mydir/testA.gif"));
	}

	@Test
	void fileOnly_relative_allowed()
	{
		// ".." is allowed as long as we have parent folder placeholder set in resource settings
		tester.getApplication().getResourceSettings().setParentFolderPlaceholder("::");
		SecurePackageResourceGuard guard = new SecurePackageResourceGuard();
		guard.addPattern("+test*.gif");
		assertTrue(guard.accept("../test.gif"));
	}

	@Test
	void fileOnly_relative_not_allowed()
	{
		// ".." is allowed as long as we have parent folder placeholder set in resource settings
		tester.getApplication().getResourceSettings().setParentFolderPlaceholder(null);
		SecurePackageResourceGuard guard = new SecurePackageResourceGuard();
		guard.addPattern("+test*.gif");
		assertFalse(guard.accept("../test.gif"));
	}

	/**
	 * 
	 */
	@Test
	void withDirectory()
	{
		SecurePackageResourceGuard guard = new SecurePackageResourceGuard();
		guard.getPattern().clear();
		guard.addPattern("+mydir/*/*.gif");

		assertFalse(guard.accept("test.gif"));
		assertFalse(guard.accept("mydir/test.gif"));
		assertFalse(guard.accept("/mydir/test.gif"));
		assertTrue(guard.accept("mydir/dir2/xxx.gif"));
		assertFalse(guard.accept("mydir/dir2/dir3/xxx.gif"));
	}

	/**
	 * 
	 */
	@Test
	void one()
	{
		SecurePackageResourceGuard guard = new SecurePackageResourceGuard();
		guard.getPattern().clear();
		guard.addPattern("+mydir/**/*.gif");

		assertFalse(guard.accept("test.gif"));
		assertTrue(guard.accept("mydir/test.gif"));
		assertTrue(guard.accept("mydir/dir2/xxx.gif"));
		assertTrue(guard.accept("mydir/dir2/dir3/xxx.gif"));
		assertFalse(guard.accept("/mydir/test.gif"));
	}

	/**
	 * 
	 */
	@Test
	void two()
	{
		SecurePackageResourceGuard guard = new SecurePackageResourceGuard();
		guard.getPattern().clear();
		guard.addPattern("+*my*dir*/*/*.gif");

		assertFalse(guard.accept("test.gif"));
		assertFalse(guard.accept("mydir/test.gif"));
		assertTrue(guard.accept("mydir/dir2/xxx.gif"));
		assertTrue(guard.accept("mydirXX/dir2/xxx.gif"));
		assertTrue(guard.accept("AAmydirXX/dir2/xxx.gif"));
		assertTrue(guard.accept("myBBdirXX/dir2/xxx.gif"));
		assertFalse(guard.accept("mydir/dir2/dir3/xxx.gif"));
		assertFalse(guard.accept("/mydir/test.gif"));
	}

	/**
	 * 
	 */
	@Test
	void three()
	{
		SecurePackageResourceGuard guard = new SecurePackageResourceGuard();
		guard.getPattern().clear();
		guard.addPattern("+mydir**/*X/*.gif");

		assertFalse(guard.accept("test.gif"));
		assertFalse(guard.accept("mydir/test.gif"));
		assertFalse(guard.accept("mydir/dir2/xxx.gif"));
		assertTrue(guard.accept("mydirAA/dir2X/xxx.gif"));
		assertFalse(guard.accept("mydirAA/dir2/xxx.gif"));
		assertTrue(guard.accept("mydir/dir2X/xxx.gif"));
		assertFalse(guard.accept("mydir/dir2/dir3/xxx.gif"));
		assertFalse(guard.accept("/mydir/test.gif"));
	}

	/**
	 * 
	 */
	@Test
	void four()
	{
		SecurePackageResourceGuard guard = new SecurePackageResourceGuard();
		guard.getPattern().clear();
		guard.addPattern("+mydir/**/xxx/**/*.gif");

		assertFalse(guard.accept("test.gif"));
		assertFalse(guard.accept("mydir/test.gif"));
		assertTrue(guard.accept("mydir/xxx/test.gif"));
		assertTrue(guard.accept("mydir/dir2/xxx/test.gif"));
		assertTrue(guard.accept("mydir/dir2/xxx/yyy/test.gif"));
		assertTrue(guard.accept("mydir/dir1/xxx/test.gif"));
		assertTrue(guard.accept("mydir/dir1/dir2/xxx/test.gif"));
		assertTrue(guard.accept("mydir/dir1/xxx/dir3/xxx.gif"));

		assertFalse(guard.accept("mydir/dir2/aaa/test.gif"));
		assertFalse(guard.accept("mydir/dir2/aaa/yyy/test.gif"));
		assertFalse(guard.accept("mydir/dir1/aaa/test.gif"));
		assertFalse(guard.accept("mydir/dir1/dir2/aaa/test.gif"));
		assertFalse(guard.accept("mydir/dir1/aaa/dir3/test.gif"));

		assertFalse(guard.accept("/mydir/test.gif"));
	}

	/**
	 * 
	 */
	@Test
	void five()
	{
		SecurePackageResourceGuard guard = new SecurePackageResourceGuard();
		guard.getPattern().clear();
		guard.addPattern("+/**/*.gif");

		assertFalse(guard.accept("test.gif"));
		assertFalse(guard.accept("mydir/test.gif"));
		assertFalse(guard.accept("mydir/dir2/xxx.gif"));
		assertFalse(guard.accept("mydir/dir2/dir3/xxx.gif"));
		assertTrue(guard.accept("/mydir/test.gif"));
		assertTrue(guard.accept("/mydir/dir2/test.gif"));
	}

	/**
	 * 
	 */
	@Test
	void six()
	{
		SecurePackageResourceGuard guard = new SecurePackageResourceGuard();
		guard.setAllowAccessToRootResources(true);
		guard.getPattern().clear();
		guard.addPattern("+**/*.gif");

		assertTrue(guard.accept("test.gif"));
		assertTrue(guard.accept("mydir/test.gif"));
		assertTrue(guard.accept("mydir/dir2/xxx.gif"));
		assertTrue(guard.accept("mydir/dir2/dir3/xxx.gif"));
		assertFalse(guard.accept("/mydir/test.gif"));
	}

	/**
	 * 
	 */
	@Test
	void seven()
	{
		SecurePackageResourceGuard guard = new SecurePackageResourceGuard();
		guard.getPattern().clear();
		guard.addPattern("+*/*.gif");

		assertFalse(guard.accept("test.gif"));
		assertTrue(guard.accept("mydir/test.gif"));
		assertFalse(guard.accept("mydir/dir2/xxx.gif"));
		assertFalse(guard.accept("mydir/dir2/dir3/xxx.gif"));
		assertFalse(guard.accept("/mydir/test.gif"));
	}

	/**
	 * 
	 */
	@Test
	void eight()
	{
		SecurePackageResourceGuard guard = new SecurePackageResourceGuard();
		guard.getPattern().clear();
		guard.addPattern("+/*/*.gif");

		assertFalse(guard.accept("test.gif"));
		assertFalse(guard.accept("mydir/test.gif"));
		assertTrue(guard.accept("/mydir/test.gif"));
		assertFalse(guard.accept("/mydir/dir2/xxx.gif"));
		assertFalse(guard.accept("/mydir/dir2/dir3/xxx.gif"));
	}

	@Test
	void simpleCacheClearResetsEvictionOrder()
	{
		SimpleCache cache = new SimpleCache(3);
		cache.put("a.js", Boolean.TRUE);
		cache.put("b.js", Boolean.TRUE);
		cache.put("c.js", Boolean.TRUE);

		cache.clear();

		cache.put("a.js", Boolean.TRUE);
		cache.put("b.js", Boolean.TRUE);
		cache.put("c.js", Boolean.TRUE);

		assertEquals(3, cache.size(),
			"Fresh entries after clear() must not be evicted by stale queue entries");
		assertEquals(Boolean.TRUE, cache.get("a.js"));
		assertEquals(Boolean.TRUE, cache.get("b.js"));
		assertEquals(Boolean.TRUE, cache.get("c.js"));
	}

	@Test
	void simpleCacheRemoveUpdatesEvictionOrderAndChecksNulls()
	{
		SimpleCache cache = new SimpleCache(2);
		cache.put("a.js", Boolean.TRUE);
		cache.put("b.js", Boolean.TRUE);

		assertNull(cache.remove("missing.js"));
		assertFalse(cache.remove("a.js", null));
		assertFalse(cache.remove("a.js", Boolean.FALSE));
		assertEquals(Boolean.TRUE, cache.get("a.js"));

		assertThrows(NullPointerException.class, () -> cache.remove(null));
		assertThrows(NullPointerException.class, () -> cache.remove(null, Boolean.TRUE));

		assertEquals(Boolean.TRUE, cache.remove("a.js"));

		cache.put("a.js", Boolean.TRUE);
		cache.put("c.js", Boolean.TRUE);

		assertEquals(2, cache.size(), "Removed key must not leave stale eviction entry behind");
		assertEquals(Boolean.TRUE, cache.get("a.js"));
		assertEquals(Boolean.TRUE, cache.get("c.js"));
		assertNull(cache.get("b.js"));

		assertTrue(cache.remove("c.js", Boolean.TRUE));
		assertNull(cache.get("c.js"));
	}

	@Test
	void simpleCachePutUpdatesExistingValueBoundsCapacityAndChecksNulls()
	{
		SimpleCache cache = new SimpleCache(2);
		assertNull(cache.put("a.js", Boolean.TRUE));
		assertNull(cache.put("b.js", Boolean.FALSE));

		assertThrows(NullPointerException.class, () -> cache.put(null, Boolean.TRUE));
		assertThrows(NullPointerException.class, () -> cache.put("a.js", null));
		assertThrows(NullPointerException.class, () -> cache.putIfAbsent(null, Boolean.TRUE));
		assertThrows(NullPointerException.class, () -> cache.putIfAbsent("a.js", null));
		assertEquals(2, cache.size());

		assertEquals(Boolean.TRUE, cache.put("a.js", Boolean.FALSE));
		assertEquals(Boolean.FALSE, cache.get("a.js"));

		cache.put("c.js", Boolean.TRUE);
		assertEquals(2, cache.size());
		assertEquals(Boolean.FALSE, cache.get("a.js"));
		assertEquals(Boolean.TRUE, cache.get("c.js"));
		assertNull(cache.get("b.js"));

		assertEquals(Boolean.FALSE, cache.putIfAbsent("a.js", Boolean.TRUE));
		assertEquals(Boolean.FALSE, cache.get("a.js"));
		assertNull(cache.putIfAbsent("d.js", Boolean.TRUE));
		assertEquals(2, cache.size());
		assertEquals(Boolean.TRUE, cache.get("d.js"));

		cache.putAll(cache);
		assertEquals(2, cache.size());
		assertThrows(NullPointerException.class, () -> cache.putAll(null));

		Map<String, Boolean> nullValueMap = new HashMap<>();
		nullValueMap.put("bad.js", null);
		assertThrows(NullPointerException.class, () -> cache.putAll(nullValueMap));

		Map<String, Boolean> nullKeyMap = new HashMap<>();
		nullKeyMap.put(null, Boolean.TRUE);
		assertThrows(NullPointerException.class, () -> cache.putAll(nullKeyMap));

		cache.putAll(Map.of("e.js", Boolean.TRUE, "f.js", Boolean.FALSE, "g.js", Boolean.TRUE));
		assertEquals(2, cache.size());

		SimpleCache zeroCapacity = new SimpleCache(0);
		assertNull(zeroCapacity.put("x.js", Boolean.TRUE));
		assertNull(zeroCapacity.putIfAbsent("y.js", Boolean.TRUE));
		assertEquals(0, zeroCapacity.size());

		assertThrows(IllegalArgumentException.class, () -> new SimpleCache(-1));
	}

	@Test
	void simpleCacheComputeIfAbsentAndComputeIfPresentRespectCapacity()
	{
		SimpleCache cache = new SimpleCache(2);
		AtomicInteger calls = new AtomicInteger();

		assertThrows(NullPointerException.class, () -> cache.computeIfAbsent(null, k -> true));
		assertThrows(NullPointerException.class, () -> cache.computeIfAbsent("a.js", null));
		assertThrows(NullPointerException.class,
			() -> cache.computeIfPresent(null, (k, v) -> true));
		assertThrows(NullPointerException.class, () -> cache.computeIfPresent("a.js", null));

		assertNull(cache.computeIfAbsent("missing.js", k -> null));
		assertEquals(0, cache.size());

		assertEquals(Boolean.TRUE, cache.computeIfAbsent("a.js", k -> {
			calls.incrementAndGet();
			return Boolean.TRUE;
		}));
		assertEquals(Boolean.TRUE, cache.computeIfAbsent("a.js", k -> {
			calls.incrementAndGet();
			return Boolean.FALSE;
		}));
		assertEquals(1, calls.get());

		assertEquals(Boolean.FALSE, cache.computeIfAbsent("b.js", k -> Boolean.FALSE));
		assertEquals(Boolean.TRUE, cache.computeIfPresent("a.js", (k, v) -> Boolean.FALSE)
			.equals(Boolean.FALSE));
		assertEquals(Boolean.FALSE, cache.get("a.js"));

		assertNull(cache.computeIfPresent("absent.js", (k, v) -> Boolean.TRUE));
		assertEquals(Boolean.TRUE, cache.computeIfAbsent("c.js", k -> Boolean.TRUE));
		assertEquals(2, cache.size());
		assertNull(cache.get("b.js"));
		assertEquals(Boolean.FALSE, cache.get("a.js"));
		assertEquals(Boolean.TRUE, cache.get("c.js"));

		assertNull(cache.computeIfPresent("a.js", (k, v) -> null));
		assertEquals(1, cache.size());
		assertNull(cache.get("a.js"));

		cache.put("d.js", Boolean.TRUE);
		assertEquals(2, cache.size());
		assertEquals(Boolean.TRUE, cache.get("c.js"));
		assertEquals(Boolean.TRUE, cache.get("d.js"));

		SimpleCache zeroCapacity = new SimpleCache(0);
		assertEquals(Boolean.TRUE, zeroCapacity.computeIfAbsent("z.js", k -> Boolean.TRUE));
		assertEquals(0, zeroCapacity.size());
	}

	@Test
	void simpleCacheComputeAndMergeRespectCapacity()
	{
		SimpleCache cache = new SimpleCache(2);

		assertThrows(NullPointerException.class, () -> cache.compute(null, (k, v) -> true));
		assertThrows(NullPointerException.class, () -> cache.compute("a.js", null));
		assertThrows(NullPointerException.class, () -> cache.merge(null, true, Boolean::logicalOr));
		assertThrows(NullPointerException.class,
			() -> cache.merge("a.js", null, Boolean::logicalOr));
		assertThrows(NullPointerException.class, () -> cache.merge("a.js", true, null));

		assertNull(cache.compute("absent.js", (k, v) -> null));
		assertEquals(0, cache.size());

		assertEquals(Boolean.TRUE, cache.compute("a.js", (k, v) -> Boolean.TRUE));
		assertEquals(Boolean.FALSE, cache.merge("b.js", Boolean.FALSE, Boolean::logicalOr));
		assertEquals(Boolean.FALSE, cache.compute("a.js", (k, v) -> !v));
		assertEquals(Boolean.TRUE, cache.compute("c.js", (k, v) -> Boolean.TRUE));
		assertEquals(2, cache.size());
		assertNull(cache.get("b.js"));

		assertNull(cache.compute("a.js", (k, v) -> null));
		assertEquals(1, cache.size());
		assertNull(cache.get("a.js"));

		assertEquals(Boolean.FALSE, cache.merge("d.js", Boolean.FALSE, Boolean::logicalOr));
		assertEquals(Boolean.TRUE, cache.merge("c.js", Boolean.TRUE, Boolean::logicalAnd));
		assertNull(cache.merge("d.js", Boolean.TRUE, (oldVal, newVal) -> null));
		assertEquals(1, cache.size());
		assertNull(cache.get("d.js"));

		cache.merge("e.js", Boolean.TRUE, Boolean::logicalOr);
		assertEquals(2, cache.size());
		assertEquals(Boolean.TRUE, cache.get("c.js"));
		assertEquals(Boolean.TRUE, cache.get("e.js"));

		SimpleCache zeroCapacity = new SimpleCache(0);
		assertEquals(Boolean.TRUE, zeroCapacity.compute("z.js", (k, v) -> Boolean.TRUE));
		assertEquals(Boolean.FALSE, zeroCapacity.merge("z.js", Boolean.FALSE, Boolean::logicalOr));
		assertEquals(0, zeroCapacity.size());
	}

	@Test
	void simpleCacheSerializationRoundTripPreservesCapacityAndOrder() throws Exception
	{
		SimpleCache original = new SimpleCache(2);
		original.put("a.js", Boolean.TRUE);
		original.put("b.js", Boolean.FALSE);

		ByteArrayOutputStream baos = new ByteArrayOutputStream();
		try (ObjectOutputStream oos = new ObjectOutputStream(baos))
		{
			oos.writeObject(original);
		}

		SimpleCache restored;
		try (ObjectInputStream ois = new ObjectInputStream(
			new ByteArrayInputStream(baos.toByteArray())))
		{
			restored = (SimpleCache)ois.readObject();
		}

		assertEquals(2, restored.size());
		assertEquals(Boolean.TRUE, restored.get("a.js"));
		assertEquals(Boolean.FALSE, restored.get("b.js"));

		restored.put("c.js", Boolean.TRUE);
		assertEquals(2, restored.size());
		assertNull(restored.get("a.js"));
		assertEquals(Boolean.FALSE, restored.get("b.js"));
		assertEquals(Boolean.TRUE, restored.get("c.js"));
	}

	@Test
	void guardClearCacheAndPatternChangesWorkWithSimpleCache()
	{
		SimpleCache cache = new SimpleCache(2);
		SecurePackageResourceGuard guard = new SecurePackageResourceGuard(cache);

		assertTrue(guard.accept("mydir/secret.gif"));
		assertTrue(guard.accept("mydir/public.gif"));
		assertEquals(2, cache.size());

		guard.addPattern("-**/secret.gif");
		assertEquals(0, cache.size());

		assertFalse(guard.accept("mydir/secret.gif"));
		assertTrue(guard.accept("mydir/public.gif"));
		assertEquals(2, cache.size());
		assertEquals(Boolean.FALSE, cache.get("mydir/secret.gif"));
		assertEquals(Boolean.TRUE, cache.get("mydir/public.gif"));
	}

	@Test
	void simpleCacheConcurrentPutClearAndGetThrowsNoException() throws Exception
	{
		int maxSize = 8;
		SimpleCache cache = new SimpleCache(maxSize);

		int writerCount = 4;
		int readerCount = 2;
		int iterations = 2000;
		CountDownLatch ready = new CountDownLatch(writerCount + readerCount + 1);
		CountDownLatch start = new CountDownLatch(1);
		CountDownLatch writersDone = new CountDownLatch(writerCount + 1);
		AtomicBoolean running = new AtomicBoolean(true);
		AtomicReference<Throwable> failure = new AtomicReference<>();

		ExecutorService pool = Executors.newFixedThreadPool(writerCount + readerCount + 1);
		try
		{
			for (int w = 0; w < writerCount; w++)
			{
				final int writerId = w;
				pool.submit(() -> {
					ready.countDown();
					try
					{
						start.await();
						for (int i = 0; i < iterations && failure.get() == null; i++)
						{
							String key = "pkg/res-" + ((writerId * 7 + i) % 32) + ".js";
							int op = i & 7;
							if (op == 0)
							{
								cache.computeIfAbsent(key, k -> Boolean.TRUE);
							}
							else if (op == 1)
							{
								cache.merge(key, Boolean.FALSE, Boolean::logicalOr);
							}
							else if (op == 2)
							{
								cache.remove(key);
							}
							else
							{
								cache.put(key, (i & 1) == 0);
							}
						}
					}
					catch (Throwable t)
					{
						failure.compareAndSet(null, t);
					}
					finally
					{
						writersDone.countDown();
					}
				});
			}

			pool.submit(() -> {
				ready.countDown();
				try
				{
					start.await();
					for (int i = 0; i < 400 && failure.get() == null; i++)
					{
						cache.clear();
						Thread.yield();
					}
				}
				catch (Throwable t)
				{
					failure.compareAndSet(null, t);
				}
				finally
				{
					writersDone.countDown();
				}
			});

			for (int r = 0; r < readerCount; r++)
			{
				pool.submit(() -> {
					ready.countDown();
					try
					{
						start.await();
						int i = 0;
						while (running.get() && failure.get() == null)
						{
							cache.get("pkg/res-" + (i++ % 32) + ".js");
							int observedSize = cache.size();
							if (observedSize > maxSize)
							{
								throw new AssertionError(
									"Cache size exceeded maxSize during concurrent access: "
										+ observedSize);
							}
						}
					}
					catch (Throwable t)
					{
						failure.compareAndSet(null, t);
					}
				});
			}

			assertTrue(ready.await(10, TimeUnit.SECONDS));
			start.countDown();
			assertTrue(writersDone.await(30, TimeUnit.SECONDS));
		}
		finally
		{
			running.set(false);
			pool.shutdown();
			if (!pool.awaitTermination(10, TimeUnit.SECONDS))
			{
				pool.shutdownNow();
				assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS));
			}
		}

		assertNull(failure.get(), () -> "Unexpected concurrent failure: " + failure.get());
		assertTrue(cache.size() <= maxSize,
			"Cache size must stay within maxSize after concurrent mutations, was: " + cache.size());
	}
}
