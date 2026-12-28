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
package org.apache.wicket.pageStore.disk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.security.SecureRandom;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;

import org.apache.wicket.pageStore.disk.PageWindowManager.FileWindow;
import org.junit.jupiter.api.Test;

/**
 * Test for {@link PageWindowManager}.
 * 
 * @author Matej Knopp
 */
public class PageWindowManagerTest
{
	/**
	 * https://issues.apache.org/jira/browse/WICKET-4572
	 */
	@Test
	void removeObsoleteIndices()
	{
		int page0id = 0,
			page1id = 1,
			page2id = 2;
		int maxSize = 10;

		PageWindowManager manager = new PageWindowManager(maxSize);

		// Add few pages.
		// All of them fully occupy the max space in the pageWindowManager.
		// So adding N+1st page removes the Nth page.
		manager.createPageWindow(page0id, "foo", maxSize);
		FileWindow page0Window = manager.getPageWindow(page0id);
		assertWindow(page0Window, page0id, page0Window.getFilePartOffset(), page0Window.getFilePartSize());

		manager.createPageWindow(page1id, "foo", maxSize);
		FileWindow page1Window = manager.getPageWindow(page1id);
		assertWindow(page1Window, page1id, page1Window.getFilePartOffset(), page1Window.getFilePartSize());

		// Try to get a page which has been lost with the adding of page1
		assertNull(manager.getPageWindow(page0id), "Page0 must be lost when Page1 has been added.");

		manager.createPageWindow(page2id, "foo", maxSize);
		FileWindow page2Window = manager.getPageWindow(page2id);
		assertWindow(page2Window, page2id, page2Window.getFilePartOffset(), page2Window.getFilePartSize());

		// Try to get a page which has been lost with the adding of page2
		assertNull(manager.getPageWindow(page1id), "Page1 must be lost when Page2 has been added.");
	}

	/**
	 * 
	 */
	@Test
	void addRemove()
	{
		PageWindowManager manager = new PageWindowManager(300);
		FileWindow window;

		window = manager.createPageWindow(1, "foo", 50);
		assertWindow(window, 1, 0, 50);

		window = manager.createPageWindow(2, "foo", 40);
		assertWindow(window, 2, 50, 40);

		assertEquals(manager.getTotalSize(), 90);

		window = manager.createPageWindow(2, "foo", 30);
		assertWindow(window, 2, 50, 30);
		assertEquals(manager.getTotalSize(), 80);

		manager.removePage(2);
		assertEquals(manager.getTotalSize(), 50);

		window = manager.createPageWindow(3, "foo", 30);
		assertWindow(window, 3, 50, 30);
		assertEquals(manager.getTotalSize(), 80);
	}

	/**
	 * 
	 */
	@Test
	public void pageWindowCycle()
	{
		PageWindowManager manager = new PageWindowManager(100);
		FileWindow window;

		window = manager.createPageWindow(1, "foo", 30);

		window = manager.createPageWindow(2, "foo", 30);

		window = manager.createPageWindow(3, "foo", 30);

		assertWindow(window, 3, 60, 30);

		window = manager.createPageWindow(4, "foo", 30);

		assertWindow(window, 4, 90, 30);

		// should start at the beginging

		window = manager.createPageWindow(5, "foo", 20);

		assertWindow(window, 5, 0, 20);

		assertNull(manager.getPageWindow(1));

		window = manager.getPageWindow(2);
		assertWindow(window, 2, 30, 30);

		window = manager.createPageWindow(6, "foo", 10);

		assertWindow(window, 6, 20, 10);

		window = manager.getPageWindow(2);
		assertWindow(window, 2, 30, 30);

		window = manager.createPageWindow(6, "foo", 30);
		assertWindow(window, 6, 20, 30);

		assertNull(manager.getPageWindow(2));
		assertNotNull(manager.getPageWindow(3));

		window = manager.createPageWindow(6, "foo", 60);
		assertWindow(window, 6, 20, 60);

		assertNull(manager.getPageWindow(3));

		window = manager.createPageWindow(7, "foo", 20);
		assertWindow(window, 7, 80, 20);

		assertNotNull(manager.getPageWindow(7));

		// should start at the beginning again

		window = manager.createPageWindow(8, "foo", 10);
		assertWindow(window, 8, 0, 10);

		assertNull(manager.getPageWindow(5));
		assertNotNull(manager.getPageWindow(6));

		window = manager.createPageWindow(9, "foo", 20);
		assertWindow(window, 9, 10, 20);

		assertNull(manager.getPageWindow(6));
		assertNotNull(manager.getPageWindow(7));

		window = manager.createPageWindow(10, "foo", 20);
		assertWindow(window, 10, 30, 20);

		assertNull(manager.getPageWindow(6));
		assertNotNull(manager.getPageWindow(7));

		// make sure when replacing a page that's not last the old "instance" is
		// not valid anymore

		manager.createPageWindow(8, "foo", 10);

		window = manager.getPageWindow(8);
		assertWindow(window, 8, 50, 10);
	}


	/**
	 * A manager restored with {@link PageWindowManager#read(java.io.DataInput, long)} has the
	 * same layout and keeps behaving like the original.
	 *
	 * @throws IOException
	 */
	@Test
	void writeRead() throws IOException
	{
		PageWindowManager manager = new PageWindowManager(300);
		for (int i = 0; i < 12; i++)
		{
			manager.createPageWindow(i, "type" + i, 20 + (i * 13) % 50);
		}
		manager.removePage(9);
		manager.removePage(11);

		PageWindowManager copy = copy(manager);
		assertSameLayout(manager, copy);

		for (int i = 12; i < 20; i++)
		{
			int size = 15 + (i * 7) % 60;
			manager.createPageWindow(i, null, size);
			copy.createPageWindow(i, null, size);
			assertSameLayout(manager, copy);
		}
		manager.removePage(18);
		copy.removePage(18);
		assertSameLayout(manager, copy);

		assertSameLayout(manager, copy(manager));
	}

	/**
	 * A maximum size of more than 2 GB is a valid setting, so the offsets and the total size have
	 * to be right beyond that.
	 */
	@Test
	void maxSizeOverTwoGigabytes() throws IOException
	{
		int pageSize = 1 << 30;
		long maxSize = 3L * pageSize;
		PageWindowManager manager = new PageWindowManager(maxSize);

		for (int pageId = 0; pageId < 3; pageId++)
		{
			FileWindow window = manager.createPageWindow(pageId, "type", pageSize);
			assertEquals((long)pageId * pageSize, window.getFilePartOffset());
		}
		assertEquals(maxSize, manager.getTotalSize());
		assertSameLayout(manager, copy(manager));

		FileWindow window = manager.createPageWindow(3, "type", pageSize);
		assertEquals(0, window.getFilePartOffset(), "the oldest page is overwritten");
		assertEquals(maxSize, manager.getTotalSize());
	}

	private static PageWindowManager copy(PageWindowManager manager) throws IOException
	{
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (DataOutputStream out = new DataOutputStream(bytes))
		{
			manager.write(out);
		}
		try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())))
		{
			PageWindowManager copy = PageWindowManager.read(in, 300);
			assertEquals(-1, in.read(), "all input consumed");
			return copy;
		}
	}

	private static void assertSameLayout(PageWindowManager expected, PageWindowManager actual)
	{
		assertEquals(describe(expected.getFileWindows()), describe(actual.getFileWindows()));
		assertEquals(expected.getTotalSize(), actual.getTotalSize());
	}

	private static List<String> describe(List<FileWindow> windows)
	{
		return windows.stream()
			.map(w -> w.getPageId() + ":" + w.getPageType() + ":" + w.getFilePartOffset() + ":" +
				w.getFilePartSize())
			.collect(Collectors.toList());
	}

	private void assertWindow(FileWindow window, int pageId, long filePartOffset, int filePartSize)
	{
		assertTrue(window.getPageId() == pageId && window.getFilePartOffset() == filePartOffset &&
			window.getFilePartSize() == filePartSize);
	}

	/** how many operations to execute */
	private static final int EXECUTIONS = 10000;

	/** used to wait the executions */
	private static final CountDownLatch LATCH = new CountDownLatch(EXECUTIONS);

	private final PageWindowManager pageWindowManager = new PageWindowManager(1000L);

	/** the execution types */
	private final Runnable[] TASKS = new Runnable[]
	{
		new CreatePageWindowTask(pageWindowManager),
		new GetPageWindowTask(pageWindowManager),
		new RemovePageInSessionTask(pageWindowManager)
	};

	private static final SecureRandom RND = new SecureRandom();

	/**
	 * Executes random mutator and accessor operations on {@link org.apache.wicket.pageStore.AsynchronousPageStore} validating
	 * that the used data structures can be used simultaneously.
	 *
	 * @throws Exception
	 */
	@Test
	public void randomOperations() throws Exception
	{
		ExecutorService executorService = Executors.newFixedThreadPool(50);

		for (int i = 0; i < EXECUTIONS; i++)
		{
			Runnable task = TASKS[RND.nextInt(TASKS.length)];
			executorService.submit(task);
		}
		LATCH.await();
		executorService.shutdown();
	}

	private static abstract class AbstractTask implements Runnable
	{
		/** the ids for the stored/removed pages */
		private static final int[] PAGE_IDS = new int[] { 1, 2, 3, 4, 5, 6, 7, 8, 9, 10 };

		protected final PageWindowManager pageWindowManager;

		private AbstractTask(PageWindowManager pageWindowManager)
		{
			this.pageWindowManager = pageWindowManager;
		}

		protected abstract void r();

		@Override
		public void run()
		{
			try
			{
				r();
			}
			finally
			{
				LATCH.countDown();
			}
		}

		protected int getPageId()
		{
			return PAGE_IDS[RND.nextInt(PAGE_IDS.length)];
		}
	}

	private static class CreatePageWindowTask extends AbstractTask
	{
		private CreatePageWindowTask(PageWindowManager pageWindowManager)
		{
			super(pageWindowManager);
		}

		@Override
		public void r()
		{
			pageWindowManager.createPageWindow(getPageId(), "foo", 1000);
		}
	}

	private static class GetPageWindowTask extends AbstractTask
	{
		private GetPageWindowTask(PageWindowManager pageWindowManager)
		{
			super(pageWindowManager);
		}

		@Override
		public void r()
		{
			pageWindowManager.getPageWindow(getPageId());
		}
	}

	private static class RemovePageInSessionTask extends AbstractTask
	{
		private RemovePageInSessionTask(PageWindowManager pageWindowManager)
		{
			super(pageWindowManager);
		}

		@Override
		public void r()
		{
			pageWindowManager.removePage(getPageId());
		}
	}
}
