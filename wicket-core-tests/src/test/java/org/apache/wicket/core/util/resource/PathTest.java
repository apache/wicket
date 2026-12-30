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
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.util.Arrays;

import org.apache.wicket.util.file.Path;
import org.apache.wicket.util.resource.FileResourceStream;
import org.apache.wicket.util.resource.IResourceStream;
import org.apache.wicket.util.resource.ResourceStreamNotFoundException;
import org.apache.wicket.util.tester.WicketTestCase;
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
	void findsNamesInsideTheFolder(@TempDir java.nio.file.Path tempDir) throws Exception
	{
		java.nio.file.Path base = createFile(tempDir.resolve("base/sub/inside.txt"), "ok")
			.getParent().getParent();
		Path finder = new Path(base.toString());

		for (String name : new String[] { "sub/inside.txt", "/sub/inside.txt", "//sub/inside.txt",
				"sub/./inside.txt", "sub/../sub/inside.txt" })
		{
			assertContents("ok", finder.find(PathTest.class, name));
		}
	}

	@Test
	void doesNotFindNamesOutsideTheFolder(@TempDir java.nio.file.Path tempDir) throws Exception
	{
		java.nio.file.Path base = createFile(tempDir.resolve("base/sub/inside.txt"), "ok")
			.getParent().getParent();
		java.nio.file.Path outside = createFile(tempDir.resolve("outside.txt"), "outside");
		createFile(tempDir.resolve("base-outside/sibling.txt"), "outside");
		Path finder = new Path(base.toString());

		for (String name : new String[] { "../outside.txt", "/../outside.txt",
				"sub/../../outside.txt", "../base-outside/sibling.txt", outside.toString() })
		{
			assertNull(finder.find(PathTest.class, name), name);
		}
	}

	@Test
	void doesNotFindFoldersAndInvalidNames(@TempDir java.nio.file.Path tempDir) throws Exception
	{
		java.nio.file.Path base = createFile(tempDir.resolve("base/sub/inside.txt"), "ok")
			.getParent().getParent();
		Path finder = new Path(base.toString());

		for (String name : new String[] { "", "/", ".", "..", "sub", "sub/", "sub/..",
				"sub/inside.txt\0", "missing.txt" })
		{
			assertNull(finder.find(PathTest.class, name), name);
		}
	}

	@Test
	void followsLinksAlsoAfterTheyAreSwitched(@TempDir java.nio.file.Path tempDir) throws Exception
	{
		java.nio.file.Path base = Files.createDirectory(tempDir.resolve("base"));
		java.nio.file.Path first = createFile(tempDir.resolve("release-1/page.txt"), "first")
			.getParent();
		java.nio.file.Path second = createFile(tempDir.resolve("release-2/page.txt"), "second")
			.getParent();
		java.nio.file.Path link = base.resolve("current");
		link(link, first);

		IResourceStream stream = new Path(base.toString()).find(PathTest.class, "current/page.txt");
		assertContents("first", stream);

		Files.delete(link);
		link(link, second);
		assertContents("second", new FileResourceStream(((FileResourceStream)stream).getFile()));
	}

	@Test
	void parentOfALinkIsTheFolderOfTheLink(@TempDir java.nio.file.Path tempDir) throws Exception
	{
		java.nio.file.Path base = createFile(tempDir.resolve("base/page.txt"), "inside")
			.getParent();
		java.nio.file.Path target = Files.createDirectories(tempDir.resolve("other/release"));
		createFile(tempDir.resolve("other/page.txt"), "outside");
		createFile(tempDir.resolve("other/outside.txt"), "outside");
		link(base.resolve("current"), target);
		Path finder = new Path(base.toString());

		assertContents("inside", finder.find(PathTest.class, "current/../page.txt"));
		assertNull(finder.find(PathTest.class, "current/../outside.txt"));
	}

	private static java.nio.file.Path createFile(java.nio.file.Path file, String contents)
		throws IOException
	{
		Files.createDirectories(file.getParent());
		return Files.writeString(file, contents);
	}

	private static void link(java.nio.file.Path link, java.nio.file.Path target)
	{
		try
		{
			Files.createSymbolicLink(link, target);
		}
		catch (IOException | UnsupportedOperationException e)
		{
			assumeTrue(false, "symbolic links are not supported here");
		}
	}
}
