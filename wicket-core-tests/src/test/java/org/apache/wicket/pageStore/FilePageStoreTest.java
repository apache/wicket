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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;

import org.apache.wicket.util.WicketTestTag;
import org.apache.wicket.util.lang.Bytes;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Test for {@link FilePageStore}.
 */
@Tag(WicketTestTag.SLOW)
public class FilePageStoreTest extends AbstractConcurrentPageStoreTest
{
	
	private static final Bytes MAX_SIZE_PER_SESSION = Bytes.megabytes(10);
	
	/**
	 * @throws IOException 
	 */
	@Test
	void store() throws IOException
	{
		File folder = Files.createTempDirectory(null).toFile();

		IPageStore pageStore = new FilePageStore("app1", folder, MAX_SIZE_PER_SESSION);

		doTestStore(pageStore);

		pageStore.destroy();
	}

	/**
	 * The oldest pages are removed once the pages of a session take more than the maximum size.
	 *
	 * @throws IOException
	 */
	@Test
	void removeOldestPagesAboveMaxSize() throws IOException
	{
		File folder = Files.createTempDirectory(null).toFile();
		TestFilePageStore store = new TestFilePageStore(folder, Bytes.bytes(25));

		// each page of 10 bytes gets a distinct time, older than the next page that is written
		long time = 1_700_000_000_000L;
		for (int id = 1; id <= 5; id++)
		{
			store.save(id);
			assertTrue(pageFile(folder, id).setLastModified(time + id * 1000L));
		}

		List<Integer> ids = store.getPersistedPages(SESSION).stream()
			.map(IPersistedPage::getPageId)
			.toList();
		assertEquals(List.of(5, 4), ids);

		store.destroy();
	}

	/**
	 * Other requests of the same session may store pages while a page is stored, which changes
	 * the modification times of the files of the session.
	 *
	 * @throws Exception
	 */
	@Test
	void storeWhileOtherPagesAreStored() throws Exception
	{
		File folder = Files.createTempDirectory(null).toFile();
		TestFilePageStore store = new TestFilePageStore(folder, Bytes.kilobytes(1));
		for (int id = 0; id < 400; id++)
		{
			store.save(id);
		}

		List<File> files;
		try (Stream<Path> paths = Files.walk(folder.toPath()))
		{
			files = paths.filter(Files::isRegularFile).map(Path::toFile).toList();
		}

		AtomicBoolean running = new AtomicBoolean(true);
		Thread[] threads = new Thread[4];
		for (int i = 0; i < threads.length; i++)
		{
			threads[i] = new Thread(() -> {
				ThreadLocalRandom random = ThreadLocalRandom.current();
				while (running.get())
				{
					files.get(random.nextInt(files.size()))
						.setLastModified(1_700_000_000_000L + random.nextInt(1_000_000) * 1000L);
				}
			});
			threads[i].setDaemon(true);
			threads[i].start();
		}
		try
		{
			for (int id = 1000; id < 1100; id++)
			{
				store.save(id);
			}
		}
		finally
		{
			running.set(false);
			for (Thread thread : threads)
			{
				thread.join();
			}
		}

		store.destroy();
	}

	/**
	 * A full disk can take a part of a page before the write fails.
	 */
	@Test
	void pageThatCouldNotBeWrittenIsNotReturned(@TempDir File folder)
	{
		TestFilePageStore store = new TestFilePageStore(folder, MAX_SIZE_PER_SESSION)
		{
			@Override
			protected void writeFile(File file, byte[] data) throws IOException
			{
				super.writeFile(file, Arrays.copyOf(data, data.length / 2));
				throw new IOException("No space left on device");
			}
		};

		store.save(1);

		assertNull(store.getPersistedPage(SESSION, 1));
		assertEquals(List.of(), store.getPersistedPages(SESSION));

		store.destroy();
	}

	private static final String SESSION = "session";

	private static File pageFile(File folder, int id) throws IOException
	{
		try (Stream<Path> paths = Files.walk(folder.toPath()))
		{
			return paths.filter(path -> path.getFileName().toString().equals(id + ".data"))
				.findFirst()
				.orElseThrow()
				.toFile();
		}
	}

	private static class TestFilePageStore extends FilePageStore
	{
		TestFilePageStore(File folder, Bytes maxSizePerSession)
		{
			super("app", folder, maxSizePerSession);
		}

		void save(int id)
		{
			addPersistedPage(SESSION, new SerializedPage(id, "type", new byte[10]));
		}
	}
}
