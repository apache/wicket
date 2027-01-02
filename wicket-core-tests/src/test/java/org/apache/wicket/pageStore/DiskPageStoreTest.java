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
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import org.apache.wicket.mock.MockPageContext;
import org.apache.wicket.util.WicketTestTag;
import org.apache.wicket.util.lang.Bytes;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Test for {@link DiskPageStore}.
 */
@Tag(WicketTestTag.SLOW)
public class DiskPageStoreTest extends AbstractConcurrentPageStoreTest
{

	private static final Bytes MAX_SIZE_PER_SESSION = Bytes.megabytes(10);

	/**
	 * @throws IOException 
	 */
	@Test
	void store() throws IOException
	{
		File fileStoreFolder = Files.createTempDirectory(null).toFile();

		IPageStore pageStore = new DiskPageStore("app1", fileStoreFolder, MAX_SIZE_PER_SESSION);

		doTestStore(pageStore);

		pageStore.destroy();
	}

	/**
	 * The data file still holds the previous version of a page that could not be written.
	 */
	@Test
	void pageThatCouldNotBeWrittenIsNotReturned(@TempDir Path folder) throws IOException
	{
		IPageStore store = new DiskPageStore("app1", folder.toFile(), MAX_SIZE_PER_SESSION);
		IPageContext context = new MockPageContext();
		try
		{
			store.addPage(context, new SerializedPage(1, "type", new byte[] { 1, 1 }));
			store.addPage(context, new SerializedPage(2, "type", new byte[] { 2, 2 }));

			Path data = dataFile(folder);
			Path moved = folder.resolve("moved");
			Files.move(data, moved);
			Files.createDirectory(data);
			store.addPage(context, new SerializedPage(2, "type", new byte[] { 3, 3 }));
			Files.delete(data);
			Files.move(moved, data);

			assertNull(store.getPage(context, 2));
			assertArrayEquals(new byte[] { 1, 1 },
				((SerializedPage)store.getPage(context, 1)).getData());
		}
		finally
		{
			store.destroy();
		}
	}

	private static Path dataFile(Path folder) throws IOException
	{
		try (Stream<Path> paths = Files.walk(folder))
		{
			return paths.filter(path -> path.endsWith("data")).findFirst().orElseThrow();
		}
	}
}
