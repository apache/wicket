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
package org.apache.wicket.util.resource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import org.apache.wicket.util.file.File;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests for {@link ZipResourceStream}.
 */
class ZipResourceStreamTest
{
	@Test
	void zipsRegularFilesAndSubdirectories(@TempDir Path tempDir) throws Exception
	{
		Path root = Files.createDirectory(tempDir.resolve("root"));
		Files.writeString(root.resolve("a.txt"), "alpha", StandardCharsets.UTF_8);
		Path sub = Files.createDirectory(root.resolve("sub"));
		Files.writeString(sub.resolve("b.txt"), "beta", StandardCharsets.UTF_8);

		Map<String, String> flat = readZipEntries(new ZipResourceStream(new File(root.toFile())));
		assertEquals(Map.of("a.txt", "alpha"), flat);

		Map<String, String> recursive = readZipEntries(
			new ZipResourceStream(new File(root.toFile()), true));
		assertEquals(Map.of("a.txt", "alpha", "sub/b.txt", "beta"), recursive);
	}

	@Test
	void skipsFileSymbolicLink(@TempDir Path tempDir) throws Exception
	{
		Path outside = Files.writeString(tempDir.resolve("secret.txt"), "top-secret",
			StandardCharsets.UTF_8);
		Path root = Files.createDirectory(tempDir.resolve("root"));
		Files.writeString(root.resolve("inside.txt"), "ok", StandardCharsets.UTF_8);

		createSymlinkOrSkip(root.resolve("leak.txt"), outside);

		Map<String, String> entries = readZipEntries(
			new ZipResourceStream(new File(root.toFile()), true));

		assertEquals(Map.of("inside.txt", "ok"), entries);
	}

	@Test
	void skipsDirectorySymbolicLink(@TempDir Path tempDir) throws Exception
	{
		Path outsideDir = Files.createDirectory(tempDir.resolve("outside"));
		Files.writeString(outsideDir.resolve("secret.txt"), "top-secret", StandardCharsets.UTF_8);
		Path root = Files.createDirectory(tempDir.resolve("root"));
		Files.writeString(root.resolve("inside.txt"), "ok", StandardCharsets.UTF_8);

		createSymlinkOrSkip(root.resolve("linked"), outsideDir);

		Map<String, String> entries = readZipEntries(
			new ZipResourceStream(new File(root.toFile()), true));

		assertEquals(Map.of("inside.txt", "ok"), entries);
	}

	@Test
	void skipsCyclicDirectorySymbolicLink(@TempDir Path tempDir) throws Exception
	{
		Path root = Files.createDirectory(tempDir.resolve("root"));
		Files.writeString(root.resolve("inside.txt"), "ok", StandardCharsets.UTF_8);
		Path sub = Files.createDirectory(root.resolve("sub"));

		createSymlinkOrSkip(sub.resolve("loop"), root);

		Map<String, String> entries = assertTimeoutPreemptively(Duration.ofSeconds(5),
			() -> readZipEntries(new ZipResourceStream(new File(root.toFile()), true)));

		assertEquals(Map.of("inside.txt", "ok"), entries);
	}

	@Test
	void skipsBrokenSymbolicLink(@TempDir Path tempDir) throws Exception
	{
		Path root = Files.createDirectory(tempDir.resolve("root"));
		Files.writeString(root.resolve("inside.txt"), "ok", StandardCharsets.UTF_8);

		createSymlinkOrSkip(root.resolve("dangling.txt"), tempDir.resolve("does-not-exist"));

		Map<String, String> entries = readZipEntries(
			new ZipResourceStream(new File(root.toFile()), true));

		assertEquals(Map.of("inside.txt", "ok"), entries);
	}

	private static void createSymlinkOrSkip(Path link, Path target)
	{
		try
		{
			Files.createSymbolicLink(link, target);
		}
		catch (UnsupportedOperationException | IOException e)
		{
			assumeTrue(false, "Symbolic links are not supported in this environment: " + e);
		}
	}

	private static Map<String, String> readZipEntries(ZipResourceStream stream) throws Exception
	{
		Map<String, String> entries = new LinkedHashMap<>();
		try (ZipInputStream zis = new ZipInputStream(stream.getInputStream()))
		{
			ZipEntry entry;
			while ((entry = zis.getNextEntry()) != null)
			{
				entries.put(entry.getName(),
					new String(zis.readAllBytes(), StandardCharsets.UTF_8));
				zis.closeEntry();
			}
		}
		return entries;
	}
}
