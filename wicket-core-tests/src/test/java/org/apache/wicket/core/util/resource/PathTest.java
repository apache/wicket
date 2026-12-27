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
package org.apache.wicket.core.util.resource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;

import org.apache.wicket.util.file.Path;
import org.apache.wicket.util.resource.IResourceStream;
import org.apache.wicket.util.resource.ResourceStreamNotFoundException;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PathTest extends WicketTestCase
{

	private static void assertContents(String expectedContents, IResourceStream rs)
		throws ResourceStreamNotFoundException, IOException
	{
		InputStream in = rs.getInputStream();
		try
		{
			final byte[] expectedBytes = expectedContents.getBytes(Charset.defaultCharset());
			final int expectedLength = expectedBytes.length;
			byte[] buf = new byte[expectedLength * 2];
			int read = in.read(buf, 0, buf.length);
			assertEquals(expectedLength, read, "contents do not match");
			byte[] buf2 = new byte[expectedLength];
			System.arraycopy(buf, 0, buf2, 0, expectedLength);
			assertTrue(Arrays.equals(expectedBytes, buf2), "contents do not match");
		}
		finally
		{
			in.close();
		}
	}

	private static File createTempFile(String contents) throws IOException
	{
		File tmp = File.createTempFile("temp", "temp");
		tmp.deleteOnExit();
		try (FileOutputStream out = new FileOutputStream(tmp))
		{
			out.write(contents.getBytes(Charset.defaultCharset()));
			return tmp;
		}
	}

	private static File findRoot(File file)
	{
		final File parent = file.getParentFile();
		if (parent == null)
		{
			return file;
		}
		else
		{
			return findRoot(parent);
		}
	}

	@Test
	void loadFromRootUsingSubpathInFilename() throws Exception
	{
		final String contents = PathTest.class.getName() + ": loaded from root";
		final File file = createTempFile(contents);
		final File root = findRoot(file);
		final Path path = new Path(root.getCanonicalPath());
		String relative = root.toURI().relativize(file.toURI()).getPath();
		IResourceStream rs = path.find(PathTest.class, relative);
		assertNotNull(rs);
		assertContents(contents, rs);
	}

	@Test
	void loadFilenameFromPath() throws Exception
	{
		final String contents = PathTest.class.getName() + ": loaded from prefix";
		final File file = createTempFile(contents);
		final File parent = file.getParentFile();
		final Path path = new Path(parent.getCanonicalPath());
		IResourceStream rs = path.find(PathTest.class, file.getName());
		assertNotNull(rs);
		assertContents(contents, rs);
	}

	@Test
	void rejectTraversalAbsoluteDirectoryAndInvalidPaths(@TempDir java.nio.file.Path tempDir)
		throws Exception
	{
		java.nio.file.Path baseDir = Files.createDirectory(tempDir.resolve("base"));
		java.nio.file.Path subDir = Files.createDirectory(baseDir.resolve("sub"));
		Files.writeString(subDir.resolve("inside.txt"), "ok", StandardCharsets.UTF_8);
		java.nio.file.Path outside = Files.writeString(tempDir.resolve("outside.txt"), "secret",
			StandardCharsets.UTF_8);
		java.nio.file.Path siblingDir = Files.createDirectory(tempDir.resolve("base-outside"));
		Files.writeString(siblingDir.resolve("sibling.txt"), "secret", StandardCharsets.UTF_8);

		Path finder = new Path(baseDir.toFile().getCanonicalPath());

		assertNotNull(finder.find(PathTest.class, "sub/inside.txt"));
		assertNotNull(finder.find(PathTest.class, "/sub/inside.txt"));
		assertNotNull(finder.find(PathTest.class, "sub/./inside.txt"));
		assertNotNull(finder.find(PathTest.class, "sub/../sub/inside.txt"));

		assertNull(finder.find(PathTest.class, "../outside.txt"));
		assertNull(finder.find(PathTest.class, "sub/../../outside.txt"));
		assertNull(finder.find(PathTest.class, "../base-outside/sibling.txt"));
		assertNull(finder.find(PathTest.class, outside.toAbsolutePath().toString()));
		assertNull(finder.find(PathTest.class, "//server/share/file.txt"));
		assertNull(finder.find(PathTest.class, "\\\\server\\share\\file.txt"));
		assertNull(finder.find(PathTest.class, "C:\\outside.txt"));
		assertNull(finder.find(PathTest.class, "C:outside.txt"));
		assertNull(finder.find(PathTest.class, "\\/outside.txt"));
		assertNull(finder.find(PathTest.class, "/\\outside.txt"));
		assertNull(finder.find(PathTest.class, "sub"));
		assertNull(finder.find(PathTest.class, "."));
		assertNull(finder.find(PathTest.class, "/"));
		assertNull(finder.find(PathTest.class, "\\"));
		assertNull(finder.find(PathTest.class, "sub/inside.txt\0"));
		assertNull(finder.find(PathTest.class, "missing.txt"));
		assertNull(finder.find(PathTest.class, ""));
		assertNull(finder.find(PathTest.class, null));
	}

	@Test
	void rejectSymlinkEscapingBaseFolder(@TempDir java.nio.file.Path tempDir) throws Exception
	{
		java.nio.file.Path baseDir = Files.createDirectory(tempDir.resolve("base"));
		java.nio.file.Path subDir = Files.createDirectory(baseDir.resolve("sub"));
		java.nio.file.Path inside = Files.writeString(subDir.resolve("inside.txt"), "ok",
			StandardCharsets.UTF_8);
		java.nio.file.Path outsideDir = Files.createDirectory(tempDir.resolve("outside-dir"));
		java.nio.file.Path outside = Files.writeString(outsideDir.resolve("outside.txt"), "secret",
			StandardCharsets.UTF_8);

		java.nio.file.Path fileLink = baseDir.resolve("escape.txt");
		java.nio.file.Path dirLink = baseDir.resolve("escape-dir");
		java.nio.file.Path insideLink = baseDir.resolve("inside-link.txt");
		try
		{
			Files.createSymbolicLink(fileLink, outside);
			Files.createSymbolicLink(dirLink, outsideDir);
			Files.createSymbolicLink(insideLink, inside);
		}
		catch (IOException | UnsupportedOperationException e)
		{
			Assumptions.assumeTrue(false, "Symbolic links not supported in this environment");
		}

		Path finder = new Path(baseDir.toFile().getCanonicalPath());
		assertNull(finder.find(PathTest.class, "escape.txt"));
		assertNull(finder.find(PathTest.class, "escape-dir/outside.txt"));
		IResourceStream insideStream = finder.find(PathTest.class, "inside-link.txt");
		assertNotNull(insideStream);
		assertContents("ok", insideStream);
	}

	@Test
	void returnNullWhenBaseFolderIsRemoved(@TempDir java.nio.file.Path tempDir) throws Exception
	{
		java.nio.file.Path ephemeralDir = Files.createDirectory(tempDir.resolve("ephemeral"));
		Path finder = new Path(ephemeralDir.toFile().getCanonicalPath());
		Files.delete(ephemeralDir);

		assertNull(finder.find(PathTest.class, "inside.txt"));
	}
}
