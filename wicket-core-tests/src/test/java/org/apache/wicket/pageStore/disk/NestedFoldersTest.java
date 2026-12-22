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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.EnumSet;
import java.util.Set;

import org.apache.wicket.WicketRuntimeException;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Test for {@link NestedFolders}.
 */
public class NestedFoldersTest
{

	@Test
	public void escapedName() throws IOException
	{
		NestedFolders folders = new NestedFolders(Files.createTempDirectory(null).toFile());
		
		File sessionFolder = folders.get("x*x/x:x", false);
		
		assertEquals("x_x_x_x", sessionFolder.getName());
	}

	/**
	 * https://issues.apache.org/jira/browse/WICKET-4478
	 *
	 * Tests that the folder where a session data is put is partitioned, i.e. it is put in folders
	 * which names are automatically calculated on the fly.
	 * 
	 * @throws IOException
	 */
	@Test
	public void parentFoldersAreRemovedIfEmpty() throws IOException
	{
		NestedFolders folders = new NestedFolders(Files.createTempDirectory(null).toFile());

		String sessionId = "abcdefg";
		File sessionFolder = folders.get(sessionId, true);

		assertEquals("abcdefg", sessionFolder.getName());
		assertEquals("1279", sessionFolder.getParentFile().getName());
		assertEquals("7141", sessionFolder.getParentFile().getParentFile().getName());
		assertEquals(folders.getBase(), sessionFolder.getParentFile().getParentFile().getParentFile());

		folders.remove(sessionId);

		// assert that the 'sessionId' folder and the parents two levels up are removed
		assertFalse(sessionFolder.getParentFile().getParentFile().exists());
	}

	@Test
	public void parentFoldersAreKeptWhenNotEmpty() throws IOException
	{
		NestedFolders folders = new NestedFolders(Files.createTempDirectory(null).toFile());

		String sessionId = "hijklmn";
		File sessionFolder = folders.get(sessionId, true);

		assertEquals("hijklmn", sessionFolder.getName());
		assertEquals("2326", sessionFolder.getParentFile().getName());
		assertEquals("7548", sessionFolder.getParentFile().getParentFile().getName());
		assertEquals(folders.getBase(), sessionFolder.getParentFile().getParentFile().getParentFile());

		// create additional folder inside the nested folders
		new File(sessionFolder.getParentFile().getParentFile(), "2345").mkdirs();
		
		folders.remove(sessionId);

		// assert that the 'sessionId' folder and the parent one level up are removed
		assertFalse(sessionFolder.getParentFile().exists());
		// ... but the parent two levels up still exists
		assertTrue(sessionFolder.getParentFile().getParentFile().exists());

	}

	@Test
	public void backslashesAndNullBytesAreEscaped(@TempDir Path tempDir)
	{
		NestedFolders folders = new NestedFolders(tempDir.toFile());

		File sessionFolder = folders.get("..\\..\\outside\0name", false);

		assertEquals(".._.._outside_name", sessionFolder.getName());
		assertTrue(sessionFolder.toPath().toAbsolutePath().normalize()
			.startsWith(tempDir.toAbsolutePath().normalize()));
	}

	@ParameterizedTest
	@ValueSource(strings = { "", ".", ".." })
	public void emptyAndDotSegmentNamesAreRejected(String invalidName, @TempDir Path tempDir)
	{
		NestedFolders folders = new NestedFolders(tempDir.toFile());
		File sibling = folders.get("siblingSession", true);

		assertThrows(IllegalArgumentException.class, () -> folders.get(invalidName, false));
		assertThrows(IllegalArgumentException.class, () -> folders.remove(invalidName));
		assertTrue(sibling.exists());
		assertTrue(tempDir.toFile().exists());
	}

	@Test
	public void nullNameIsRejected(@TempDir Path tempDir)
	{
		NestedFolders folders = new NestedFolders(tempDir.toFile());

		assertThrows(IllegalArgumentException.class, () -> folders.get(null, false));
		assertThrows(IllegalArgumentException.class, () -> folders.remove(null));
	}

	@Test
	public void minValueHashCodeUsesNonNegativeBuckets(@TempDir Path tempDir)
	{
		String name = "polygenelubricants";
		assertEquals(Integer.MIN_VALUE, name.hashCode());

		NestedFolders folders = new NestedFolders(tempDir.toFile());
		File sessionFolder = folders.get(name, true);

		assertEquals(name, sessionFolder.getName());
		assertEquals("5896", sessionFolder.getParentFile().getName());
		assertEquals("7531", sessionFolder.getParentFile().getParentFile().getName());
		assertTrue(sessionFolder.exists());

		folders.remove(name);
		assertFalse(sessionFolder.getParentFile().getParentFile().exists());
	}

	@Test
	public void dottedSessionIdIsPreserved(@TempDir Path tempDir)
	{
		NestedFolders folders = new NestedFolders(tempDir.toFile());

		File sessionFolder = folders.get("ABC123.worker1", true);

		assertEquals("ABC123.worker1", sessionFolder.getName());
		assertTrue(sessionFolder.exists());
		folders.remove("ABC123.worker1");
		assertFalse(sessionFolder.exists());
	}

	@Test
	public void createdFoldersArePrivateToOwner(@TempDir Path tempDir) throws IOException
	{
		Assumptions.assumeTrue(
			tempDir.getFileSystem().supportedFileAttributeViews().contains("posix"));

		File base = tempDir.resolve("store").toFile();
		NestedFolders folders = new NestedFolders(base);

		File sessionFolder = folders.get("session1", true);
		Set<PosixFilePermission> expected = EnumSet.of(PosixFilePermission.OWNER_READ,
			PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE);

		File high = sessionFolder.getParentFile();
		File low = high.getParentFile();
		assertEquals(expected, Files.getPosixFilePermissions(base.toPath()));
		assertEquals(expected, Files.getPosixFilePermissions(low.toPath()));
		assertEquals(expected, Files.getPosixFilePermissions(high.toPath()));
		assertEquals(expected, Files.getPosixFilePermissions(sessionFolder.toPath()));
	}

	@Test
	public void symbolicLinksAreRejectedOnCreateRemoveAndGetAll(@TempDir Path tempDir)
		throws IOException
	{
		Path outside = Files.createDirectory(tempDir.resolve("outside"));
		Path marker = Files.writeString(outside.resolve("marker.txt"), "keep");

		File base = tempDir.resolve("store").toFile();
		NestedFolders folders = new NestedFolders(base);
		File normal = folders.get("normalSession", true);
		File target = folders.get("linkedSession", false);
		Files.createDirectories(target.getParentFile().toPath());
		try
		{
			Files.createSymbolicLink(target.toPath(), outside);
			Files.createSymbolicLink(normal.toPath().resolve("nestedLink"), outside);
		}
		catch (UnsupportedOperationException | IOException e)
		{
			Assumptions.abort("Symbolic links not supported: " + e.getMessage());
		}

		assertThrows(WicketRuntimeException.class, () -> folders.get("linkedSession", true));

		Set<File> all = folders.getAll();
		assertTrue(all.contains(normal));
		assertFalse(all.contains(target));

		folders.remove("linkedSession");
		folders.remove("normalSession");
		assertTrue(Files.exists(marker));
	}
}
