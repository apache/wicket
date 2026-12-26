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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.EnumSet;

import org.apache.wicket.Application;
import org.apache.wicket.ThreadContext;
import org.apache.wicket.settings.StoreSettings;
import org.apache.wicket.util.WicketTestTag;
import org.apache.wicket.util.lang.Bytes;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Test for {@link DiskPageStore}.
 */
public class DiskPageStoreTest extends AbstractConcurrentPageStoreTest
{

	private static final Bytes MAX_SIZE_PER_SESSION = Bytes.megabytes(10);

	/**
	 * @throws IOException 
	 */
	@Test
	@Tag(WicketTestTag.SLOW)
	void store() throws IOException
	{
		File fileStoreFolder = Files.createTempDirectory(null).toFile();

		IPageStore pageStore = new DiskPageStore("app1", fileStoreFolder, MAX_SIZE_PER_SESSION);

		doTestStore(pageStore);

		pageStore.destroy();
	}

	@Test
	void defaultStoreSettingsFileStoreFolderIsPrivateTempDirectory() throws IOException
	{
		Application previous = ThreadContext.getApplication();
		ThreadContext.setApplication(null);
		Path path = null;
		try
		{
			StoreSettings settings = new StoreSettings(null);
			File folder = settings.getFileStoreFolder();
			path = folder.toPath();

			assertTrue(Files.isDirectory(path));
			assertSame(folder, settings.getFileStoreFolder());

			Path tmpDir = Path.of(System.getProperty("java.io.tmpdir")).toRealPath();
			Path resolved = path.toRealPath();
			assertNotEquals(tmpDir, resolved);
			assertEquals(tmpDir, resolved.getParent());

			if (path.getFileSystem().supportedFileAttributeViews().contains("posix"))
			{
				assertEquals(
					EnumSet.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE,
						PosixFilePermission.OWNER_EXECUTE),
					Files.getPosixFilePermissions(path));
			}
		}
		finally
		{
			if (path != null)
			{
				Files.deleteIfExists(path);
			}
			ThreadContext.setApplication(previous);
		}
	}
}
