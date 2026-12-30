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
package org.apache.wicket.pageStore;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import org.apache.commons.lang3.RandomUtils;
import org.apache.wicket.MetaDataKey;
import org.apache.wicket.MockPage;
import org.apache.wicket.WicketRuntimeException;
import org.apache.wicket.mock.MockPageContext;
import org.apache.wicket.mock.MockPageStore;
import org.apache.wicket.page.IManageablePage;
import org.apache.wicket.util.WicketTestTag;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;


/**
 * AsynchronousPageStoreTest
 *
 * @author manuelbarzi
 */
@Tag(WicketTestTag.SLOW)
public class AsynchronousPageStoreTest
{
	@SuppressWarnings("serial")
	private static class DummyPage implements IManageablePage, Cloneable
	{

		private int pageId;
		private long writeMillis;
		private long readMillis;
		private String sessionId;

		private DummyPage(int pageId, long writeMillis, long readMillis, String sessionId)
		{
			this.pageId = pageId;
			this.writeMillis = writeMillis;
			this.readMillis = readMillis;
			this.sessionId = sessionId;
		}

		@Override
		public boolean isPageStateless()
		{
			return false;
		}

		@Override
		public int getPageId()
		{
			return pageId;
		}

		@Override
		public void detach() {
		}

		@Override
		public boolean setFreezePageId(boolean freeze)
		{
			return false;
		}

		@Override
		protected DummyPage clone()
		{
			try
			{
				return (DummyPage) super.clone();
			}
			catch (CloneNotSupportedException e)
			{
				throw new Error(e);
			}
		}
		
		public String toString()
		{
			return "DummyPage[pageId = " + pageId + ", writeMillis = " + writeMillis +
					", readMillis = " + readMillis + ", sessionId = " + sessionId + ", hashCode = " +
					hashCode() + "]";
		}
	}

	/**
	 * Store returns the same page instance from queue when there is a close request for it back
	 * again.
	 *
	 * @throws InterruptedException
	 */
	@Test
	void storeReturnsSameInstanceOnClosePageRequest() throws InterruptedException
	{
		final Semaphore semaphore = new Semaphore(0);
		
		IPageStore store = new NoopPageStore() {
			
			@Override
			public synchronized void addPage(IPageContext context, IManageablePage page)
			{
				try
				{
					// wait until the page was get below
					semaphore.acquire();
				}
				catch (InterruptedException e)
				{
					Thread.currentThread().interrupt();
				}
				
				super.addPage(context, page);
			}
			
			@Override
			public IManageablePage getPage(IPageContext context, int id)
			{
				fail();
				return null;
			}
		};

		IPageStore asyncPageStore = new AsynchronousPageStore(store, 100);

		int pageId = 0;
		
		String sessionId = "sessionId";
		
		IPageContext context = new MockPageContext(sessionId);

		SerializedPage page = new SerializedPage(pageId, "", new byte[0]);
		asyncPageStore.addPage(context, page);

		IManageablePage pageBack = asyncPageStore.getPage(context, pageId);

		semaphore.release();

		assertEquals(page, pageBack);
		
		asyncPageStore.destroy();
	}

	/**
	 * Store returns the restored page instance from wrapped store when there is a distant request
	 * for it back again.
	 *
	 * @throws InterruptedException
	 */
	@Test
	void storeReturnsRestoredInstanceOnDistantPageRequest() throws InterruptedException
	{
		final Semaphore semaphore = new Semaphore(0);
		
		IPageStore store = new MockPageStore() {
			
			@Override
			public synchronized void addPage(IPageContext context, IManageablePage page)
			{
				super.addPage(context, page);
				
				semaphore.release();
			}
			
			@Override
			public IManageablePage getPage(IPageContext context, int id)
			{
				return super.getPage(context, id);
			}
		};

		IPageStore asyncPageStore = new AsynchronousPageStore(store, 100);

		int pageId = 0;
		
		String sessionId = "sessionId";
		
		IPageContext context = new MockPageContext(sessionId);

		SerializedPage page = new SerializedPage(pageId, "", new byte[0]);
		asyncPageStore.addPage(context, page);

		try
		{
			semaphore.acquire();
		}
		catch (InterruptedException e)
		{
		}

		IManageablePage pageBack = asyncPageStore.getPage(context, pageId);

		semaphore.release();

		assertEquals(page, pageBack);
		
		asyncPageStore.destroy();
	}

	/**
	 * WICKET-6793
	 *
	 * @throws InterruptedException
	 */
	@Test
	void dontKeepPendingPagesInMapIfSessionExpires() throws InterruptedException
	{

		final Semaphore semaphore = new Semaphore(0);
		
		IPageStore store = new NoopPageStore() {
			
			@Override
			public synchronized void addPage(IPageContext context, IManageablePage page)
			{
				try
				{
					semaphore.acquire();
				}
				catch (InterruptedException e)
				{
					Thread.currentThread().interrupt();
				}
			}
			
			@Override
			public IManageablePage getPage(IPageContext context, int id)
			{
				return null;
			}
		};

		IPageStore asyncPageStore = new AsynchronousPageStore(store, 100);

		int pageId = 0;
		
		String sessionId = "sessionId";
		
		IPageContext context = new MockPageContext(sessionId);

		SerializedPage page = new SerializedPage(pageId, "", new byte[0]);
		// add twice so the first one clogs the queue and the second
		// is still present in the queue
		asyncPageStore.addPage(context, page);
		asyncPageStore.addPage(context, page);

		// clear the queue
		asyncPageStore.removeAllPages(context);
		
		assertEquals(null, asyncPageStore.getPage(context, pageId));
		
		semaphore.release();

		asyncPageStore.destroy();
	}


	/**
	 * Store works fully asynchronous when number of pages handled never exceeds the
	 * asynchronous-storage capacity.
	 *
	 * @throws InterruptedException
	 */
	@Test
	void storeBehavesAsyncWhenNotExceedingStoreCapacity() throws InterruptedException
	{
		int sessions = 2;
		int pages = 5;
		long writeMillis = 2000;
		long readMillis = 1500;
		int asyncPageStoreCapacity = pages * sessions;

		List<Metrics> results = runTest(sessions, pages, writeMillis, readMillis,
				asyncPageStoreCapacity);

		for (Metrics metrics : results)
			System.out.println(metrics);

		for (Metrics metrics : results)
		{
			assertEquals(metrics.storedPage, metrics.restoredPage);
			assertTrue(metrics.storingMillis < writeMillis);
			assertTrue(metrics.restoringMillis < readMillis);
		}
	}

	/**
	 * Store behaves sync from when number of pages handled exceeds the given asynchronous-storage
	 * capacity. It works asynchronous until the number of pages reaches the limit (capacity).
	 *
	 * @throws InterruptedException
	 */
	@Test
	void storeBehavesSyncFromWhenExceedingStoreCapacity() throws InterruptedException
	{
		int sessions = 2;
		int pages = 5;
		long writeMillis = 2000;
		long readMillis = 1500;
		int asyncPageStoreCapacity = pages; // only up to the first round of
		// pages

		List<Metrics> results = runTest(sessions, pages, writeMillis, readMillis,
				asyncPageStoreCapacity);

		for (Metrics metrics : results)
			System.out.println(metrics);

		int sync = 0;

		for (int i = 0; i < results.size(); i++)
		{
			Metrics metrics = results.get(i);

			assertEquals(metrics.storedPage.sessionId, metrics.restoredPage.sessionId);
			assertEquals(metrics.storedPage.getPageId(), metrics.restoredPage.getPageId());

			if (!metrics.storedPage.equals(metrics.restoredPage))
			{
				assertTrue(metrics.storingMillis >= metrics.storedPage.writeMillis);
				sync++;
			}
		}

		assertTrue(sync > 0);
	}

	private MetaDataKey<Serializable> KEY1 = new MetaDataKey<Serializable>()
	{
	};
	
	private MetaDataKey<Serializable> KEY2 = new MetaDataKey<Serializable>()
	{
	};
	
	/**
	 * Store does not allow modifications when pages are added asynchronously.
	 */
	@Test
	public void storeAsynchronousContextClosed() throws Throwable
	{
		final AtomicReference<Throwable> asyncFail = new AtomicReference<>();

		final CountDownLatch added = new CountDownLatch(1);

		IPageStore store = new MockPageStore() {
			
			@Override
			public boolean canBeAsynchronous(IPageContext context)
			{
				// can get session id
				context.getSessionId(true);
				
				// can access request data
				assertEquals("value1", context.getRequestData(KEY1, () -> "value1"));

				// can access session data
				assertEquals("value1", context.getSessionData(KEY1, () -> "value1"));

				// can access session
				context.getSessionAttribute("key1", () -> "value1");

				return true;
			}
			
			@Override
			public synchronized void addPage(IPageContext context, IManageablePage page)
			{
				// an assertion failing here would die with the page saving thread
				try
				{
					// can get session id
					context.getSessionId(true);

					// cannot access request
					assertThrows(WicketRuntimeException.class,
						() -> context.getRequestData(KEY1, () -> null));
					assertThrows(WicketRuntimeException.class,
						() -> context.getRequestData(KEY2, () -> null));

					// can read session data 
					assertEquals("value1", context.getSessionData(KEY1, () -> "value2"));
					assertEquals(null, context.getSessionData(KEY2, () -> null));
					assertNull(context.getSessionData(KEY2, null));
					// .. but cannot set
					assertThrows(WicketRuntimeException.class,
						() -> context.getSessionData(KEY2, () -> "value2"));

					// can read session attribute already read
					assertEquals("value1", context.getSessionAttribute("key1", () -> null));
					assertNull(context.getSessionAttribute("key2", () -> null));
					assertNull(context.getSessionAttribute("key2", null));
					// .. but cannot set
					assertThrows(WicketRuntimeException.class,
						() -> context.getSessionAttribute("key2", () -> "value2"));
				}
				catch (Throwable failure)
				{
					asyncFail.set(failure);
				}
				finally
				{
					added.countDown();
				}
			}
		};

		IPageStore asyncPageStore = new AsynchronousPageStore(store, 100);

		MockPage page = new MockPage();
		
		IPageContext context = new MockPageContext();
		
		asyncPageStore.addPage(context , page);

		assertTrue(added.await(30, TimeUnit.SECONDS), "page was never added asynchronously");

		asyncPageStore.destroy();

		if (asyncFail.get() != null) {
			throw asyncFail.get();
		}
	}
	
	/**
	 * Holds back the given pages when they are saved, until the test lets them through.
	 */
	private static class SteppedPageStore extends MockPageStore
	{
		private final Set<IManageablePage> held;
		private final Semaphore saving = new Semaphore(0);
		private final Semaphore proceed = new Semaphore(0);

		private SteppedPageStore(IManageablePage... held)
		{
			this.held = Set.of(held);
		}

		@Override
		public void addPage(IPageContext context, IManageablePage page)
		{
			if (held.contains(page))
			{
				saving.release();
				proceed.acquireUninterruptibly();
			}
			super.addPage(context, page);
		}

		private void awaitSaving() throws InterruptedException
		{
			assertTrue(saving.tryAcquire(30, TimeUnit.SECONDS), "page was never saved");
		}
	}

	private static SerializedPage page(int id, String type)
	{
		return new SerializedPage(id, type, new byte[0]);
	}

	@Test
	void versionQueuedWhileOlderOneIsSavedIsStillFound() throws InterruptedException
	{
		SerializedPage older = page(1, "older");
		SerializedPage newer = page(1, "newer");
		SteppedPageStore store = new SteppedPageStore(older, newer);
		IPageStore asyncPageStore = new AsynchronousPageStore(store, 100);
		IPageContext context = new MockPageContext("sessionId");

		asyncPageStore.addPage(context, older);
		store.awaitSaving();
		asyncPageStore.addPage(context, newer);
		store.proceed.release();
		store.awaitSaving();

		assertSame(newer, asyncPageStore.getPage(context, 1));

		store.proceed.release();
		asyncPageStore.destroy();
	}

	@Test
	void removedPageIsNotSavedFromTheQueue() throws InterruptedException
	{
		SerializedPage first = page(1, "first");
		SerializedPage older = page(2, "older");
		SerializedPage newer = page(2, "newer");
		SerializedPage last = page(3, "last");
		SteppedPageStore store = new SteppedPageStore(first, last);
		IPageStore asyncPageStore = new AsynchronousPageStore(store, 100);
		IPageContext context = new MockPageContext("sessionId");

		asyncPageStore.addPage(context, first);
		store.awaitSaving();
		asyncPageStore.addPage(context, older);
		asyncPageStore.addPage(context, newer);
		asyncPageStore.removePage(context, newer);
		asyncPageStore.addPage(context, last);
		store.proceed.release();
		store.awaitSaving();

		assertNull(asyncPageStore.getPage(context, 2));

		store.proceed.release();
		asyncPageStore.destroy();
	}

	@Test
	void pageRemovedWhileItIsSavedIsRemovedAfterwards() throws InterruptedException
	{
		SerializedPage removed = page(1, "removed");
		SerializedPage last = page(2, "last");
		SteppedPageStore store = new SteppedPageStore(removed, last);
		IPageStore asyncPageStore = new AsynchronousPageStore(store, 100);
		IPageContext context = new MockPageContext("sessionId");

		asyncPageStore.addPage(context, removed);
		store.awaitSaving();
		asyncPageStore.removePage(context, removed);
		asyncPageStore.addPage(context, last);
		store.proceed.release();
		store.awaitSaving();

		assertNull(asyncPageStore.getPage(context, 1));

		store.proceed.release();
		asyncPageStore.destroy();
	}

	@Test
	void removingAllPagesIncludesTheOneBeingSaved() throws InterruptedException
	{
		SerializedPage removed = page(1, "removed");
		SerializedPage last = page(2, "last");
		SteppedPageStore store = new SteppedPageStore(removed, last);
		IPageStore asyncPageStore = new AsynchronousPageStore(store, 100);
		IPageContext context = new MockPageContext("sessionId");

		asyncPageStore.addPage(context, removed);
		store.awaitSaving();
		asyncPageStore.removeAllPages(context);

		assertNull(asyncPageStore.getPage(context, 1));

		asyncPageStore.addPage(context, last);
		store.proceed.release();
		store.awaitSaving();

		assertNull(asyncPageStore.getPage(context, 1));

		store.proceed.release();
		asyncPageStore.destroy();
	}

	@Test
	void queuedVersionDoesNotReplaceTheOneSavedSynchronously() throws InterruptedException
	{
		SerializedPage first = page(1, "first");
		SerializedPage older = page(2, "older");
		SerializedPage newer = page(2, "newer");
		SerializedPage last = page(3, "last");
		SteppedPageStore store = new SteppedPageStore(first, last);
		IPageStore asyncPageStore = new AsynchronousPageStore(store, 100);
		IPageContext context = new MockPageContext("sessionId");

		asyncPageStore.addPage(context, first);
		store.awaitSaving();
		asyncPageStore.addPage(context, older);
		addSynchronously(asyncPageStore, context, newer);
		asyncPageStore.addPage(context, last);
		store.proceed.release();
		store.awaitSaving();

		assertSame(newer, asyncPageStore.getPage(context, 2));

		store.removePage(context, newer);
		assertNull(asyncPageStore.getPage(context, 2), "page is still kept in memory");

		store.proceed.release();
		asyncPageStore.destroy();
	}

	@Test
	void versionBeingSavedDoesNotReplaceTheOneSavedSynchronously() throws InterruptedException
	{
		SerializedPage older = page(1, "older");
		SerializedPage newer = page(1, "newer");
		SerializedPage last = page(2, "last");
		SteppedPageStore store = new SteppedPageStore(older, last);
		IPageStore asyncPageStore = new AsynchronousPageStore(store, 100);
		IPageContext context = new MockPageContext("sessionId");

		asyncPageStore.addPage(context, older);
		store.awaitSaving();
		Thread request = new Thread(() -> addSynchronously(asyncPageStore, context, newer));
		request.start();
		awaitBlockedOrDone(request);
		store.proceed.release();
		request.join();
		asyncPageStore.addPage(context, last);
		store.awaitSaving();

		assertSame(newer, asyncPageStore.getPage(context, 1));

		store.proceed.release();
		asyncPageStore.destroy();
	}

	@Test
	void replacedVersionIsNotSavedFromTheQueue() throws InterruptedException
	{
		SerializedPage first = page(1, "first");
		SerializedPage older = page(2, "older");
		SerializedPage newer = page(2, "newer");
		SteppedPageStore store = new SteppedPageStore(first, newer);
		IPageStore asyncPageStore = new AsynchronousPageStore(store, 100);
		IPageContext context = new MockPageContext("sessionId");

		asyncPageStore.addPage(context, first);
		store.awaitSaving();
		asyncPageStore.addPage(context, older);
		asyncPageStore.addPage(context, newer);
		store.proceed.release();
		store.awaitSaving();

		assertNull(store.getPage(context, 2));

		store.proceed.release();
		asyncPageStore.destroy();
	}

	@Test
	void pageRemovedWhileItIsSavedCanBeSavedAgainSynchronously() throws InterruptedException
	{
		SerializedPage removed = page(1, "removed");
		SerializedPage newer = page(1, "newer");
		SerializedPage last = page(2, "last");
		SteppedPageStore store = new SteppedPageStore(removed, last);
		IPageStore asyncPageStore = new AsynchronousPageStore(store, 100);
		IPageContext context = new MockPageContext("sessionId");

		asyncPageStore.addPage(context, removed);
		store.awaitSaving();
		asyncPageStore.removePage(context, removed);
		Thread request = new Thread(() -> addSynchronously(asyncPageStore, context, newer));
		request.start();
		awaitBlockedOrDone(request);
		store.proceed.release();
		request.join();
		asyncPageStore.addPage(context, last);
		store.awaitSaving();

		assertSame(newer, asyncPageStore.getPage(context, 1));

		store.proceed.release();
		asyncPageStore.destroy();
	}

	@Test
	void removingThePageBeingSavedKeepsTheOthers() throws InterruptedException
	{
		SerializedPage other = page(1, "other");
		SerializedPage removed = page(2, "removed");
		SerializedPage last = page(3, "last");
		SteppedPageStore store = new SteppedPageStore(removed, last);
		IPageStore asyncPageStore = new AsynchronousPageStore(store, 100);
		IPageContext context = new MockPageContext("sessionId");

		asyncPageStore.addPage(context, other);
		asyncPageStore.addPage(context, removed);
		store.awaitSaving();
		asyncPageStore.removePage(context, removed);
		asyncPageStore.addPage(context, last);
		store.proceed.release();
		store.awaitSaving();

		assertNull(asyncPageStore.getPage(context, 2));
		assertSame(other, asyncPageStore.getPage(context, 1));

		store.proceed.release();
		asyncPageStore.destroy();
	}

	/**
	 * An interrupted request can't wait for the queue, so it saves the page itself.
	 */
	private static void addSynchronously(IPageStore store, IPageContext context,
		IManageablePage page)
	{
		Thread.currentThread().interrupt();
		store.addPage(context, page);
	}

	private static void awaitBlockedOrDone(Thread thread) throws InterruptedException
	{
		while (thread.getState() == Thread.State.NEW || thread.getState() == Thread.State.RUNNABLE)
		{
			Thread.sleep(1);
		}
	}

	/**
	 * Pages that still wait in the queue are saved before the store is destroyed.
	 */
	@Test
	void destroySavesQueuedPages()
	{
		final List<Integer> saved = new ArrayList<>();
		final AtomicBoolean destroyed = new AtomicBoolean();

		IPageStore store = new NoopPageStore() {

			@Override
			public void addPage(IPageContext context, IManageablePage page)
			{
				try
				{
					// slow enough for the other pages to wait
					Thread.sleep(50);
				}
				catch (InterruptedException e)
				{
					Thread.currentThread().interrupt();
					return;
				}

				if (!destroyed.get())
				{
					saved.add(page.getPageId());
				}
			}

			@Override
			public void destroy()
			{
				destroyed.set(true);
			}
		};

		IPageStore asyncPageStore = new AsynchronousPageStore(store, 100);

		IPageContext context = new MockPageContext("sessionId");
		for (int pageId = 0; pageId < 5; pageId++)
		{
			asyncPageStore.addPage(context, new SerializedPage(pageId, "", new byte[0]));
		}

		asyncPageStore.destroy();

		assertTrue(destroyed.get());
		assertEquals(List.of(0, 1, 2, 3, 4), saved);
	}

	// test run

	private class Metrics
	{
		private DummyPage storedPage;
		private long storingMillis;
		private DummyPage restoredPage;
		private long restoringMillis;

		public String toString()
		{
			return "Metrics[storedPage = " + storedPage + ", storingMillis = " + storingMillis +
					", restoredPage = " + restoredPage + ", restoringMillis = " + restoringMillis + "]";
		}
	}

	private List<Metrics> runTest(int sessions, int pages, long writeMillis, long readMillis,
	                              int asyncPageStoreCapacity) throws InterruptedException
	{

		List<Metrics> results = new ArrayList<>();

		final CountDownLatch lock = new CountDownLatch(pages * sessions);

		IPageStore pageStore = new InMemoryPageStore("test", Integer.MAX_VALUE) {
			@Override
			public void addPage(IPageContext context, IManageablePage page)
			{
				DummyPage dummyPage = (DummyPage) page;

				super.addPage(context, dummyPage.clone());
				
				try
				{
					Thread.sleep(dummyPage.writeMillis);
				}
				catch (InterruptedException e)
				{
					throw new RuntimeException(e);
				}
				
				lock.countDown();
			}
			
			@Override
			public IManageablePage getPage(IPageContext context, int id) {
				DummyPage dummyPage = (DummyPage) super.getPage(context, id);
				
				try
				{
					Thread.sleep(dummyPage.readMillis);
				}
				catch (InterruptedException e)
				{
					throw new RuntimeException(e);
				}
				
				return dummyPage;
			}
		};

		IPageStore asyncPageStore = new AsynchronousPageStore(pageStore, asyncPageStoreCapacity);

		for (int pageId = 1; pageId <= pages; pageId++)
		{
			for (int i = 1; i <= sessions; i++)
			{
				String sessionId = String.valueOf(i);
				IPageContext context = new MockPageContext(sessionId);
				Metrics metrics = new Metrics();

				DummyPage page = new DummyPage(pageId, around(writeMillis), around(readMillis),
						sessionId);
				final long startStoring = System.currentTimeMillis();
				asyncPageStore.addPage(context, page);
				metrics.storedPage = page;
				metrics.storingMillis = System.currentTimeMillis() - startStoring;

				final long startRestoring = System.currentTimeMillis();
				metrics.restoredPage = DummyPage.class
						.cast(asyncPageStore.getPage(context, pageId));
				metrics.restoringMillis = System.currentTimeMillis() - startRestoring;

				results.add(metrics);
			}
		}

		assertTrue(lock.await(pages * sessions * (writeMillis + readMillis), TimeUnit.MILLISECONDS),
			"not all pages were added");

		asyncPageStore.destroy();
		
		return results;
	}

	private long around(long target)
	{
		return RandomUtils.secure().randomLong((long)(target * .9), (long)(target * 1.1));
	}
}
