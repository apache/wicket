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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;

import org.apache.wicket.pageStore.disk.NestedFolders;
import org.apache.wicket.util.WicketTestTag;
import org.apache.wicket.util.lang.Bytes;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Test for {@link FilePageStore}.
 */
public class FilePageStoreTest extends AbstractConcurrentPageStoreTest
{
	
	private static final Bytes MAX_SIZE_PER_SESSION = Bytes.megabytes(10);
	
	/**
	 * @throws IOException 
	 */
	@Test
	@Tag(WicketTestTag.SLOW)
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

	@Test
	void createdDirectoriesAndPageFilesArePrivateToOwner(@TempDir Path tempDir) throws IOException
	{
		Assumptions.assumeTrue(
			tempDir.getFileSystem().supportedFileAttributeViews().contains("posix"));

		FilePageStore store = new FilePageStore("filePermTest", tempDir.toFile(),
			Bytes.megabytes(1));
		try
		{
			byte[] data = "page-content".getBytes(StandardCharsets.UTF_8);
			store.addPersistedPage("session1", new SerializedPage(1, "type", data));

			SerializedPage loaded = (SerializedPage)store.getPersistedPage("session1", 1);
			assertArrayEquals(data, loaded.getData());

			File storeFolder = tempDir.resolve("filePermTest-filestore").toFile();
			File sessionFolder = new NestedFolders(storeFolder).get("session1", false);
			File pageFile = new File(sessionFolder, "1.data");

			Set<PosixFilePermission> dirPerms = EnumSet.of(PosixFilePermission.OWNER_READ,
				PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE);
			Set<PosixFilePermission> filePerms = EnumSet.of(PosixFilePermission.OWNER_READ,
				PosixFilePermission.OWNER_WRITE);

			assertEquals(dirPerms, Files.getPosixFilePermissions(storeFolder.toPath()));
			assertEquals(dirPerms, Files.getPosixFilePermissions(sessionFolder.toPath()));
			assertEquals(filePerms, Files.getPosixFilePermissions(pageFile.toPath()));
		}
		finally
		{
			store.destroy();
		}
	}

	@Test
	void symlinkedPageFileIsRejectedForReadWriteAndListing(@TempDir Path tempDir)
		throws IOException
	{
		Path outside = tempDir.resolve("outside.txt");
		byte[] sentinel = "secret".getBytes(StandardCharsets.UTF_8);
		Files.write(outside, sentinel);

		File storeFolder = tempDir.resolve("filePermTest-filestore").toFile();
		File sessionFolder = new NestedFolders(storeFolder).get("session1", true);
		File linkedPage = new File(sessionFolder, "1.data");
		try
		{
			Files.createSymbolicLink(linkedPage.toPath(), outside);
		}
		catch (UnsupportedOperationException | IOException e)
		{
			Assumptions.abort("Symbolic links not supported: " + e.getMessage());
		}

		FilePageStore store = new FilePageStore("filePermTest", tempDir.toFile(),
			Bytes.megabytes(1));
		try
		{
			assertNull(store.getPersistedPage("session1", 1));
			assertTrue(store.getPersistedPages("session1").isEmpty());
			assertEquals(Bytes.bytes(0), store.getTotalSize());

			store.addPersistedPage("session1",
				new SerializedPage(1, "type", "overwrite".getBytes(StandardCharsets.UTF_8)));
			assertArrayEquals(sentinel, Files.readAllBytes(outside));

			assertThrows(IOException.class, () -> store.readFile(linkedPage));
			assertThrows(IOException.class,
				() -> store.writeFile(linkedPage, "x".getBytes(StandardCharsets.UTF_8)));
		}
		finally
		{
			store.destroy();
		}
	}

	@Test
	void symlinkedSessionDirectoryIsNotWrittenOrRead(@TempDir Path tempDir) throws IOException
	{
		Path outsideDir = Files.createDirectory(tempDir.resolve("outsideDir"));
		Path outsidePage = Files.writeString(outsideDir.resolve("1.data"), "external");

		File storeFolder = tempDir.resolve("filePermTest-filestore").toFile();
		File linkedSession = new NestedFolders(storeFolder).get("linkedSession", false);
		Files.createDirectories(linkedSession.getParentFile().toPath());
		try
		{
			Files.createSymbolicLink(linkedSession.toPath(), outsideDir);
		}
		catch (UnsupportedOperationException | IOException e)
		{
			Assumptions.abort("Symbolic links not supported: " + e.getMessage());
		}

		FilePageStore store = new FilePageStore("filePermTest", tempDir.toFile(),
			Bytes.megabytes(1));
		try
		{
			assertNull(store.getPersistedPage("linkedSession", 1));
			store.addPersistedPage("linkedSession",
				new SerializedPage(1, "type", "overwrite".getBytes(StandardCharsets.UTF_8)));
			assertEquals("external", Files.readString(outsidePage));
		}
		finally
		{
			store.destroy();
		}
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
