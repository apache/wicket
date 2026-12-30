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

import java.io.Serializable;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import org.apache.wicket.MetaDataKey;
import org.apache.wicket.WicketRuntimeException;
import org.apache.wicket.page.IManageablePage;
import org.apache.wicket.util.lang.Args;
import org.apache.wicket.util.lang.Classes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Facade for {@link IPageStore} moving {@link #addPage(IPageContext, IManageablePage)} to a worker thread.
 * <p>
 * Creates an {@link PendingAdd} for {@link #addPage(IPageContext, IManageablePage)} and puts ito a {@link #queue}.
 * Later {@link PageAddingRunnable} reads in blocking manner from {@link #queue} and performs the add.
 * <p>
 * It starts only one instance of {@link PageAddingRunnable} because all we need is to make the page
 * storing asynchronous. We don't want to write concurrently in the wrapped {@link IPageStore},
 * though it may happen in the extreme case when the queue is full. These cases should be avoided.
 * <p>
 * A page that is added again or removed while it waits in the {@link #queue} is not saved in its
 * older version. A page that is removed while it is being saved is removed again by the worker
 * thread.
 * <p>
 * {@link #destroy()} waits up to 10 seconds for the pages in the {@link #queue} to be saved.
 *
 * @author Matej Knopp
 * @author manuelbarzi
 */
public class AsynchronousPageStore extends DelegatingPageStore
{

	/** Log for reporting. */
	private static final Logger log = LoggerFactory.getLogger(AsynchronousPageStore.class);

	/**
	 * The time to wait when adding an {@link PendingAdd} into the entries. In millis.
	 */
	private static final long OFFER_WAIT = 30L;

	/**
	 * The time to wait for an entry to save with the wrapped {@link IPageStore} . In millis.
	 */
	private static final long POLL_WAIT = 1000L;

	/**
	 * The time to wait for the {@link #queue} to be saved when this store is destroyed. In millis.
	 */
	private static final long DESTROY_WAIT = 10000L;

	/**
	 * Tells the {@link PageAddingRunnable} to stop, all pages queued before it are saved first.
	 */
	private static final PendingAdd STOP = new PendingAdd();

	/**
	 * The page saving thread.
	 */
	private final Thread pageSavingThread;

	private final PageAddingRunnable savingRunnable;

	/**
	 * The queue where the entries which have to be saved are temporary stored
	 */
	private final BlockingQueue<PendingAdd> queue;

	/**
	 * A map 'sessionId:::pageId' -> {@link PendingAdd}. Used for fast retrieval of {@link PendingAdd}s which
	 * are not yet stored by the wrapped {@link IPageStore}
	 */
	private final ConcurrentMap<String, PendingAdd> queueMap;

	/**
	 * Construct.
	 * 
	 * @param delegate
	 *            the wrapped {@link IPageStore} that actually saved the page
	 * @param capacity
	 *            the capacity of the queue that delays the saving
	 */
	public AsynchronousPageStore(final IPageStore delegate, final int capacity)
	{
		super(delegate);
		
		queue = new LinkedBlockingQueue<>(capacity);
		queueMap = new ConcurrentHashMap<>();

		savingRunnable = new PageAddingRunnable(delegate, queue, queueMap);
		pageSavingThread = new Thread(savingRunnable, "Wicket-AsyncPageStore-PageSavingThread");
		pageSavingThread.setDaemon(true);
		pageSavingThread.start();
	}

	/**
	 * 
	 * @param sessionId
	 * @param pageId
	 * @return generated key
	 */
	private static String getKey(final String sessionId, final int pageId)
	{
		return pageId + ":::" + sessionId;
	}

	/**
	 * An add of a page that is pending its asynchronous execution.
	 * <p>
	 * Used as an isolating {@link IPageContext} for the delegation to 
	 * {@link IPageStore#addPage(IPageContext, IManageablePage)}.
	 */
	private static class PendingAdd implements IPageContext
	{
		private final IPageContext context;
		
		private final IManageablePage page;

		private final String sessionId;

		private final String key;

		/**
		 * Is this context passed to an asynchronously called {@link IPageStore#addPage(IPageContext, IManageablePage)}.
		 */
		private boolean asynchronous = false;

		/**
		 * Cache of session attributes which may filled in {@link IPageStore#canBeAsynchronous(IPageContext)},
		 * so these are available asynchronously later on.
		 */
		private final Map<String, Serializable> attributeCache = new HashMap<>();

		/**
		 * Cache of session data which may filled in {@link IPageStore#canBeAsynchronous(IPageContext)},
		 * so these are available asynchronously later on.
		 */
		private final Map<MetaDataKey<?>, Serializable> dataCache = new HashMap<>();

		private PendingAdd()
		{
			this.context = null;
			this.page = null;
			this.sessionId = null;
			this.key = null;
		}

		public PendingAdd(final IPageContext context, final IManageablePage page)
		{
			this.context = Args.notNull(context, "context");
			this.page = Args.notNull(page, "page");
			
			this.sessionId = context.getSessionId(true);
			this.key = AsynchronousPageStore.getKey(sessionId, page.getPageId());
		}

		/**
		 * @return generated key
		 */
		private String getKey()
		{
			return key;
		}

		@Override
		public String toString()
		{
			return "PendingAdd [sessionId=" + sessionId + ", pageId=" + page.getPageId() + ", pageClass=" + Classes.name(page.getClass()) + "]";
		}

		/**
		 * Prevents access to request when called asynchronously.
		 */
		@Override
		public <T> T getRequestData(MetaDataKey<T> key, Supplier<T> value)
		{
			if (asynchronous)
			{
				throw new WicketRuntimeException("request data not available asynchronuously");
			}
			
			return context.getRequestData(key, value);
		}

		/**
		 * Prevents changing of session attributes when called asynchronously.
		 * <p>
		 * All values accessed from {@link IPageStore#canBeAsynchronous(IPageContext)} are still
		 * available.
		 */
		@SuppressWarnings("unchecked")
		@Override
		public <T extends Serializable> T getSessionAttribute(String key, Supplier<T> defaultValue)
		{
			T value;
			
			if (asynchronous)
			{
				value = (T)attributeCache.get(key);
				if (value == null && defaultValue != null && defaultValue.get() != null)
				{
						throw new WicketRuntimeException("session attribute can not be changed asynchronuously");
				}
			} else {
				value = context.getSessionAttribute(key, defaultValue);
				if (value != null)
				{
					attributeCache.put(key, value);
				}
			}
			
			return value;
		}
		
		/**
		 * Prevents changing of session data when called asynchronously.
		 */
		@Override
		public <T extends Serializable> T getSessionData(MetaDataKey<T> key, Supplier<T> defaultValue)
		{
			T value;
			
			if (asynchronous)
			{
				value = (T)dataCache.get(key);
				if (value == null && defaultValue != null && defaultValue.get() != null)
				{
					throw new WicketRuntimeException("session data can not be changed asynchronuously");
				}
			}
			else
			{
				value = context.getSessionData(key, defaultValue);
				if (value != null)
				{
					dataCache.put(key, value);
				}
			}
			
			return value;
		}

		/**
		 * Returns id of session.
		 */
		@Override
		public String getSessionId(boolean bind)
		{
			return sessionId;
		}
	}

	/**
	 * The consumer of {@link PendingAdd}s.
	 */
	private static class PageAddingRunnable implements Runnable
	{
		private static final Logger log = LoggerFactory.getLogger(PageAddingRunnable.class);

		private final BlockingQueue<PendingAdd> queue;

		private final ConcurrentMap<String, PendingAdd> map;

		private final IPageStore delegate;

		/**
		 * The add that is saved right now, its monitor is held until that is done. Has to be set
		 * before the {@link #map} is checked for a newer version, see {@link #awaitSaving(String)}.
		 */
		private volatile PendingAdd saving;

		private PageAddingRunnable(IPageStore delegate, BlockingQueue<PendingAdd> queue,
		                           ConcurrentMap<String, PendingAdd> map)
		{
			this.delegate = delegate;
			this.queue = queue;
			this.map = map;
		}

		@Override
		public void run()
		{
			while (!Thread.interrupted())
			{
				PendingAdd add = null;
				try
				{
					add = queue.poll(POLL_WAIT, TimeUnit.MILLISECONDS);
				}
				catch (InterruptedException e)
				{
					log.debug("PageAddingRunnable:: Interrupted...");
					Thread.currentThread().interrupt();
				}

				if (add == STOP)
				{
					return;
				}

				if (add != null)
				{
					save(add);
				}
			}
		}

		private void save(PendingAdd add)
		{
			String key = add.getKey();
			synchronized (add)
			{
				saving = add;
				try
				{
					if (map.get(key) != add)
					{
						log.debug("Skipping replaced or removed page '{}'", add.page.getPageId());
						return;
					}

					log.debug("Saving asynchronously: {}...", add);
					add.asynchronous = true;
					delegate.addPage(add, add.page);

					boolean removedMeanwhile = !map.containsKey(key);
					if (removedMeanwhile)
					{
						delegate.removePage(add, add.page);
					}
				}
				catch (Exception x)
				{
					log.error("An error occurred while saving asynchronously '{}'", add, x);
				}
				finally
				{
					saving = null;
					map.remove(key, add);
				}
			}
		}

		/**
		 * Wait until no older version of the page with the given key is being saved.
		 */
		private void awaitSaving(String key)
		{
			PendingAdd current = saving;
			if (current != null && current.getKey().equals(key))
			{
				synchronized (current)
				{
					// the monitor is free once the save is done
				}
			}
		}
	}

	@Override
	public void destroy()
	{
		if (pageSavingThread.isAlive())
		{
			try
			{
				if (!awaitSaved())
				{
					log.warn("Pages not saved within {} ms are lost: {}", DESTROY_WAIT,
						queueMap.size());
					queue.clear();
					queue.offer(STOP);
					pageSavingThread.interrupt();
					pageSavingThread.join();
				}
			}
			catch (InterruptedException e)
			{
				log.error(e.getMessage(), e);
				pageSavingThread.interrupt();
			}
		}

		super.destroy();
	}

	/**
	 * Wait for the pages in the queue to be saved.
	 *
	 * @return whether all of them were saved in time
	 */
	private boolean awaitSaved() throws InterruptedException
	{
		long end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(DESTROY_WAIT);

		if (!queue.offer(STOP, DESTROY_WAIT, TimeUnit.MILLISECONDS))
		{
			return false;
		}

		TimeUnit.NANOSECONDS.timedJoin(pageSavingThread, end - System.nanoTime());

		return !pageSavingThread.isAlive();
	}

	@Override
	public IManageablePage getPage(IPageContext context, int pageId)
	{
		String sessionId = context.getSessionId(false);
		if (sessionId == null) {
			return null;
		}
		
		PendingAdd entry = queueMap.get(getKey(sessionId, pageId));
		if (entry != null)
		{
			log.debug("Returning the page of a non-stored entry with page id '{}'", pageId);
			return entry.page;
		}
		IManageablePage page = getDelegate().getPage(context, pageId);

		log.debug("Returning the page of a stored entry with page id '{}'", pageId);

		return page;
	}

	@Override
	public void removePage(IPageContext context, IManageablePage page)
	{
		String sessionId = context.getSessionId(false);
		if (sessionId == null) {
			return;
		}

		String key = getKey(sessionId, page.getPageId());
		PendingAdd entry = queueMap.remove(key);
		if (entry != null)
		{
			queue.remove(entry);
		}

		getDelegate().removePage(context, page);
	}

	@Override
	public void addPage(IPageContext context, IManageablePage page)
	{
		PendingAdd add = new PendingAdd(context, page);
		String key = add.getKey();
		if (getDelegate().canBeAsynchronous(add))
		{
			queueMap.put(key, add);
			try
			{
				if (queue.offer(add, OFFER_WAIT, TimeUnit.MILLISECONDS))
				{
					log.debug("Offered for storing asynchronously page with id '{}'", page.getPageId());
					return;
				}
			}
			catch (InterruptedException e)
			{
				log.error(e.getMessage(), e);
			}

			log.debug("Storing synchronously page with id '{}'", page.getPageId());
			queueMap.remove(key, add);
		}
		else
		{
			log.warn("Delegated page store '{}' can not be asynchronous", getDelegate().getClass().getName());
			queueMap.remove(key);
		}

		savingRunnable.awaitSaving(key);
		getDelegate().addPage(context, page);
	}

	@Override
	public void removeAllPages(IPageContext context)
	{
		String sessionId = context.getSessionId(false);
		if (sessionId == null) {
			return;
		}

		// the map last, an add that is only in the map would stay there forever
		queue.removeIf(add -> sessionId.equals(add.sessionId));
		queueMap.values().removeIf(add -> sessionId.equals(add.sessionId));

		getDelegate().removeAllPages(context);
	}
}
