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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.apache.wicket.page.IManageablePage;
import org.apache.wicket.pageStore.disk.NestedFolders;
import org.apache.wicket.util.lang.Bytes;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Test for the index {@link DiskPageStore} keeps of its sessions between restarts.
 */
class DiskPageStoreIndexTest
{
	private static final String APP = "indexTest";

	private static final int MAGIC = 0x57445053;

	private static final int VERSION = 1;

	@TempDir
	File folder;

	@Test
	void indexIsLoadedAfterRestart()
	{
		DiskPageStore store = new DiskPageStore(APP, folder, Bytes.bytes(250));
		List<IPersistedPage> pages1;
		List<IPersistedPage> pages2;
		Bytes totalSize;
		try
		{
			for (int i = 0; i < 6; i++)
			{
				store.addPersistedPage("session1", page(i, 30 + i * 10));
			}
			store.removePersistedPage("session1", page(4, 0));
			store.addPersistedPage("session2", page(1, 20));
			store.addPersistedPage("session2", page(2, 40));

			pages1 = store.getPersistedPages("session1");
			pages2 = store.getPersistedPages("session2");
			totalSize = store.getTotalSize();
		}
		finally
		{
			store.destroy();
		}

		assertTrue(indexFile().isFile());

		store = new DiskPageStore(APP, folder, Bytes.bytes(250));
		try
		{
			assertFalse(indexFile().exists());
			assertEquals(Set.of("session1", "session2"), store.getSessionIdentifiers());
			assertPages(pages1, store.getPersistedPages("session1"));
			assertPages(pages2, store.getPersistedPages("session2"));
			assertEquals(totalSize, store.getTotalSize());

			for (IPersistedPage persisted : pages1)
			{
				assertPageData(store, "session1", persisted.getPageId(),
					30 + persisted.getPageId() * 10);
			}
			assertNull(store.getPersistedPage("session1", 4));
			assertPageData(store, "session2", 2, 40);

			// the reloaded layout keeps working
			store.addPersistedPage("session1", page(7, 25));
			assertPageData(store, "session1", 7, 25);
			store.addPersistedPage("session2", page(3, 10));
			assertPageData(store, "session2", 3, 10);
			assertPageData(store, "session2", 2, 40);
		}
		finally
		{
			store.destroy();
		}
	}

	@Test
	void maxSizeIsTakenFromConstructor()
	{
		DiskPageStore store = new DiskPageStore(APP, folder, Bytes.megabytes(10));
		try
		{
			store.addPersistedPage("session", page(1, 60));
			store.addPersistedPage("session", page(2, 60));
		}
		finally
		{
			store.destroy();
		}

		store = new DiskPageStore(APP, folder, Bytes.bytes(100));
		try
		{
			// the stored pages exceed the new limit, so the next page wraps around
			store.addPersistedPage("session", page(3, 60));

			assertNull(store.getPersistedPage("session", 1));
			assertPageData(store, "session", 2, 60);
			assertPageData(store, "session", 3, 60);
		}
		finally
		{
			store.destroy();
		}
	}

	@Test
	void previousIndexFormatIsIgnored() throws IOException
	{
		File index = indexFile();
		index.getParentFile().mkdirs();
		try (ObjectOutputStream out = new ObjectOutputStream(new FileOutputStream(index)))
		{
			List<Object> list = new ArrayList<>();
			list.add(new PreviousEntry());
			out.writeObject(list);
		}
		PreviousEntry.read = false;

		DiskPageStore store = new DiskPageStore(APP, folder, Bytes.megabytes(1));
		try
		{
			assertFalse(PreviousEntry.read);
			assertTrue(store.getSessionIdentifiers().isEmpty());
			assertFalse(index.exists());
		}
		finally
		{
			store.destroy();
		}
	}

	@Test
	void unknownFormatIsIgnored() throws IOException
	{
		writeIndex(out -> {
			out.writeInt(MAGIC + 1);
			out.writeInt(VERSION);
			writeValidEntry(out);
			out.writeBoolean(false);
		}, false);

		assertLoaded();
	}

	@Test
	void unknownVersionIsIgnored() throws IOException
	{
		writeIndex(out -> {
			out.writeInt(MAGIC);
			out.writeInt(VERSION + 1);
			writeValidEntry(out);
			out.writeBoolean(false);
		}, false);

		assertLoaded();
	}

	@Test
	void truncatedIndexIsIgnored() throws IOException
	{
		writeIndex(out -> {
			out.writeInt(MAGIC);
			out.writeInt(VERSION);
			writeValidEntry(out);
			out.writeBoolean(true);
			out.writeUTF("other");
			out.writeInt(0);
		}, false);

		assertLoaded();
	}

	@Test
	void parentFolderAsSessionIsIgnored() throws IOException
	{
		File parentBucket = new File(storeFolder(), "1472");
		parentBucket.mkdirs();
		Files.write(new File(parentBucket, "data").toPath(), data(1, 100));
		writeIndex(out -> {
			writeValidEntry(out);
			writeEntry(out, "..", 0, new int[] { 1 }, new int[] { 10 });
		}, true);

		assertLoaded("valid");
	}

	@Test
	void backslashInSessionIsIgnored() throws IOException
	{
		createDataFile("a\\b", 100);
		writeIndex(out -> {
			writeValidEntry(out);
			writeEntry(out, "a\\b", 0, new int[] { 1 }, new int[] { 10 });
		}, true);

		assertLoaded("valid");
	}

	@Test
	void sessionWithoutDataFileIsIgnored() throws IOException
	{
		writeIndex(out -> {
			writeValidEntry(out);
			writeEntry(out, "other", 0, new int[] { 1 }, new int[] { 10 });
		}, true);

		assertLoaded("valid");
	}

	@Test
	void windowBeyondDataFileIsIgnored() throws IOException
	{
		createDataFile("other", 100);
		writeIndex(out -> {
			writeValidEntry(out);
			writeEntry(out, "other", 1, new int[] { 1, 2 }, new int[] { 50, 51 });
		}, true);

		assertLoaded("valid");
	}

	@Test
	void totalSizeOverTwoGigabytesBeyondDataFileIsIgnored() throws IOException
	{
		createDataFile("other", 100);
		writeIndex(out -> {
			writeValidEntry(out);
			writeEntry(out, "other", 1, new int[] { 1, 2 }, new int[] { Integer.MAX_VALUE, 1 });
		}, true);

		assertLoaded("valid");
	}

	@Test
	void negativeWindowSizeIsIgnored() throws IOException
	{
		createDataFile("other", 100);
		writeIndex(out -> {
			writeValidEntry(out);
			writeEntry(out, "other", 1, new int[] { 1, 2 }, new int[] { 50, -10 });
		}, true);

		assertLoaded();
	}

	@Test
	void duplicatePageIdIsIgnored() throws IOException
	{
		createDataFile("other", 100);
		writeIndex(out -> {
			writeValidEntry(out);
			writeEntry(out, "other", 1, new int[] { 1, 1 }, new int[] { 10, 10 });
		}, true);

		assertLoaded();
	}

	@Test
	void invalidIndexPointerIsIgnored() throws IOException
	{
		createDataFile("other", 100);
		writeIndex(out -> {
			writeValidEntry(out);
			writeEntry(out, "other", 2, new int[] { 1, 2 }, new int[] { 10, 10 });
		}, true);

		assertLoaded();
	}

	@Test
	void storeDirectoriesDataAndIndexArePrivateToOwner() throws IOException
	{
		Assumptions.assumeTrue(folder.toPath().getFileSystem().supportedFileAttributeViews()
			.contains("posix"));

		DiskPageStore store = new DiskPageStore(APP, folder, Bytes.megabytes(1));
		try
		{
			store.addPersistedPage("privateSession", page(1, 32));
		}
		finally
		{
			store.destroy();
		}

		Set<PosixFilePermission> dirPerms = EnumSet.of(PosixFilePermission.OWNER_READ,
			PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE);
		Set<PosixFilePermission> filePerms = EnumSet.of(PosixFilePermission.OWNER_READ,
			PosixFilePermission.OWNER_WRITE);

		assertEquals(dirPerms, Files.getPosixFilePermissions(storeFolder().toPath()));
		assertEquals(filePerms, Files.getPosixFilePermissions(indexFile().toPath()));

		File sessionFolder = new NestedFolders(storeFolder()).get("privateSession", false);
		assertEquals(dirPerms, Files.getPosixFilePermissions(sessionFolder.toPath()));
		assertEquals(filePerms,
			Files.getPosixFilePermissions(new File(sessionFolder, "data").toPath()));
	}

	@Test
	void symlinkedIndexIsNotLoadedOrOverwritten() throws IOException
	{
		Path outside = folder.toPath().resolve("outside-index.bin");
		byte[] sentinel = "external-content".getBytes(StandardCharsets.UTF_8);
		Files.write(outside, sentinel);

		Files.createDirectories(storeFolder().toPath());
		try
		{
			Files.createSymbolicLink(indexFile().toPath(), outside);
		}
		catch (UnsupportedOperationException | IOException e)
		{
			Assumptions.abort("Symbolic links not supported: " + e.getMessage());
		}

		DiskPageStore store = new DiskPageStore(APP, folder, Bytes.megabytes(1));
		try
		{
			assertTrue(store.getSessionIdentifiers().isEmpty());
			assertTrue(Files.isSymbolicLink(indexFile().toPath()));
		}
		finally
		{
			store.destroy();
		}

		assertArrayEquals(sentinel, Files.readAllBytes(outside));
	}

	@Test
	void symlinkedSessionDataIsIgnoredOnLoadAndSave() throws IOException
	{
		Path outside = folder.toPath().resolve("outside-data.bin");
		byte[] sentinel = "do-not-touch".getBytes(StandardCharsets.UTF_8);
		Files.write(outside, sentinel);

		File linkedSession = new NestedFolders(storeFolder()).get("linkedSession", true);
		try
		{
			Files.createSymbolicLink(new File(linkedSession, "data").toPath(), outside);
		}
		catch (UnsupportedOperationException | IOException e)
		{
			Assumptions.abort("Symbolic links not supported: " + e.getMessage());
		}

		writeIndex(out -> {
			writeValidEntry(out);
			writeEntry(out, "linkedSession", 0, new int[] { 1 }, new int[] { sentinel.length });
		}, true);

		DiskPageStore store = new DiskPageStore(APP, folder, Bytes.megabytes(1));
		try
		{
			assertEquals(Set.of("valid"), store.getSessionIdentifiers());
			store.addPersistedPage("linkedSession", page(1, 20));
			assertNull(store.getPersistedPage("linkedSession", 1));
			assertArrayEquals(sentinel, Files.readAllBytes(outside));
		}
		finally
		{
			store.destroy();
		}
	}

	private void assertLoaded(String... sessionIdentifiers)
	{
		DiskPageStore store = new DiskPageStore(APP, folder, Bytes.megabytes(1));
		try
		{
			assertEquals(Set.of(sessionIdentifiers), store.getSessionIdentifiers());
			assertFalse(indexFile().exists());

			if (sessionIdentifiers.length > 0)
			{
				assertPageData(store, "valid", 1, 10);
			}
		}
		finally
		{
			store.destroy();
		}
	}

	private interface IndexWriter
	{
		void write(DataOutputStream out) throws IOException;
	}

	private void writeIndex(IndexWriter writer, boolean wrap) throws IOException
	{
		createDataFile("valid", 10);

		File index = indexFile();
		try (DataOutputStream out = new DataOutputStream(new FileOutputStream(index)))
		{
			if (wrap)
			{
				out.writeInt(MAGIC);
				out.writeInt(VERSION);
			}
			writer.write(out);
			if (wrap)
			{
				out.writeBoolean(false);
			}
		}
	}

	private void writeValidEntry(DataOutputStream out) throws IOException
	{
		writeEntry(out, "valid", 0, new int[] { 1 }, new int[] { 10 });
	}

	private void writeEntry(DataOutputStream out, String sessionIdentifier, int indexPointer,
		int[] ids, int[] sizes) throws IOException
	{
		out.writeBoolean(true);
		out.writeUTF(sessionIdentifier);
		out.writeInt(indexPointer);
		out.writeInt(ids.length);
		for (int i = 0; i < ids.length; i++)
		{
			out.writeInt(ids[i]);
			out.writeBoolean(true);
			out.writeUTF("type");
			out.writeInt(sizes[i]);
		}
	}

	private void createDataFile(String sessionIdentifier, int length) throws IOException
	{
		File sessionFolder = new NestedFolders(storeFolder()).get(sessionIdentifier, true);
		Files.write(new File(sessionFolder, "data").toPath(), data(1, length));
	}

	private File storeFolder()
	{
		return new File(folder, APP + "-filestore");
	}

	private File indexFile()
	{
		return new File(storeFolder(), "DiskPageStoreIndex");
	}

	private static SerializedPage page(int id, int size)
	{
		return new SerializedPage(id, "type" + id, data(id, size));
	}

	private static byte[] data(int id, int size)
	{
		byte[] data = new byte[size];
		for (int i = 0; i < size; i++)
		{
			data[i] = (byte)(id + i);
		}
		return data;
	}

	private static void assertPageData(DiskPageStore store, String sessionIdentifier, int id,
		int size)
	{
		IManageablePage page = store.getPersistedPage(sessionIdentifier, id);
		assertNotNull(page, "page " + id);
		assertArrayEquals(data(id, size), ((SerializedPage)page).getData());
	}

	private static void assertPages(List<IPersistedPage> expected, List<IPersistedPage> actual)
	{
		assertEquals(describe(expected), describe(actual));
	}

	private static List<String> describe(List<IPersistedPage> pages)
	{
		return pages.stream()
			.map(p -> p.getPageId() + ":" + p.getPageType() + ":" + p.getPageSize())
			.collect(Collectors.toList());
	}

	/**
	 * Records whether it was read.
	 */
	static class PreviousEntry implements Serializable
	{
		private static final long serialVersionUID = 1L;

		static boolean read;

		private void readObject(ObjectInputStream in) throws IOException, ClassNotFoundException
		{
			read = true;
			in.defaultReadObject();
		}
	}
}
