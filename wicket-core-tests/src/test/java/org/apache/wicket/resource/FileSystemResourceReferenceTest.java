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
package org.apache.wicket.resource;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.FileSystemAlreadyExistsException;
import java.nio.file.Path;
import java.util.Collections;

import org.apache.wicket.core.util.lang.WicketObjects;
import org.apache.wicket.protocol.http.mock.MockHttpServletRequest;
import org.apache.wicket.protocol.http.mock.MockHttpServletResponse;
import org.apache.wicket.protocol.http.servlet.ServletWebRequest;
import org.apache.wicket.protocol.http.servlet.ServletWebResponse;
import org.apache.wicket.request.resource.IResource.Attributes;
import org.apache.wicket.util.io.ByteArrayOutputStream;
import org.apache.wicket.util.io.IOUtils;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.Test;

/**
 * Test for FileSystemResourceReference
 * 
 * @author Tobias Soloschenko
 *
 */
class FileSystemResourceReferenceTest extends WicketTestCase
{

	/**
	 * Test ZIP files
	 * 
	 * @throws IOException
	 *             if the ZIP file or the file content can't be read
	 * @throws URISyntaxException
	 *             if the URI is not readable
	 */
	@Test
	void testFileSystemResourceReferenceWithZip() throws IOException, URISyntaxException
	{
		InputStream inputStream = null;
		try
		{
			URL resource = FileSystemResourceReferenceTest.class.getResource("FileSystemResourceReferenceTest.zip");
			URI uri = URI.create("jar:" + resource.toURI() + "!/folderInZip/FileSystemResourceReference.txt");
			FileSystem fs = null;
			try {
				fs = FileSystems.newFileSystem(uri, Collections.emptyMap());
			} catch (FileSystemAlreadyExistsException e) {
				fs = FileSystems.getFileSystem(uri);
			}
			Path path = fs.getPath("/folderInZip/FileSystemResourceReference.txt");
			final FileSystemResource fileSystemResource = new FileSystemResource(path);
			FileSystemResourceReference fileSystemResourceReference = new FileSystemResourceReference(
				"test", path)
			{
				private static final long serialVersionUID = 1L;

				@Override
				protected FileSystemResource getFileSystemResource()
				{
					return fileSystemResource;
				}
			};
			// Size
			assertEquals(fileSystemResource.getSize(), 39);

			// Content
			inputStream = fileSystemResource.getInputStream();
			ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
			IOUtils.copy(inputStream, outputStream);
			assertEquals("FileSystemResourceReference.zip content", outputStream.toString());
		}
		finally
		{
			IOUtils.closeQuietly(inputStream);
		}
	}

	/**
	 * Test normal files
	 * 
	 * @throws IOException
	 *             if the file can't be read
	 * @throws URISyntaxException
	 *             if the URI is not readable
	 */
	@Test
	void testFileSystemResourceReferenceWithNormalFile() throws IOException,
		URISyntaxException
	{
		InputStream inputStream = null;
		try
		{
			URL resource = FileSystemResourceReferenceTest.class.getResource("FileSystemResourceReference.txt");
			Path path = FileSystemResourceReference.getPath(resource.toURI());
			final FileSystemResource fileSystemResource = new FileSystemResource(path);
			FileSystemResourceReference fileSystemResourceReference = new FileSystemResourceReference(
				"test", path)
			{
				private static final long serialVersionUID = 1L;

				@Override
				protected FileSystemResource getFileSystemResource()
				{
					return fileSystemResource;
				}
			};
			// Size
			assertEquals(fileSystemResource.getSize(), 54);

			// Content
			inputStream = fileSystemResource.getInputStream();
			ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
			IOUtils.copy(inputStream, outputStream);
			assertEquals("FileSystemResourceReference.zip content in normal file",
				outputStream.toString());
		}
		finally
		{
			IOUtils.closeQuietly(inputStream);
		}
	}

	/**
	 * Test mime types
	 * 
	 * @throws IOException
	 *             if the file or the mime type can't be read
	 * @throws URISyntaxException
	 *             if the URI is not readable
	 */
	@Test
	void testMimeTypeEqual() throws IOException, URISyntaxException
	{
		URL resource = FileSystemResourceReferenceTest.class.getResource("FileSystemResourceReference.txt");
		Path path = FileSystemResourceReference.getPath(resource.toURI());
		final FileSystemResource fileSystemResource = new FileSystemResource(path)
		{

			private static final long serialVersionUID = 1L;

			protected String getMimeType() throws IOException
			{
				return "test/mime1";
			}
		};
		FileSystemResourceReference fileSystemResourceReference = new FileSystemResourceReference(
			"test", path)
		{
			private static final long serialVersionUID = 1L;

			@Override
			protected FileSystemResource getFileSystemResource()
			{
				return fileSystemResource;
			}
		};
		assertEquals("test/mime1", fileSystemResource.getMimeType());
	}

	/**
	 * Test mime type detection with java.nio.file.spi.FileTypeDetector
	 * 
	 * @throws IOException
	 *             if the file can't be read
	 * @throws URISyntaxException
	 *             if the
	 */
	@Test
	void testMimeTypeDetection() throws IOException, URISyntaxException
	{
		// uke > unknown extension :-)
		URL resource = FileSystemResourceReferenceTest.class.getResource("FileSystemResourceReference.uke");
		Path path = FileSystemResourceReference.getPath(resource.toURI());

		final FileSystemResource fileSystemResource = new FileSystemResource(path);
		FileSystemResourceReference fileSystemResourceReference = new FileSystemResourceReference(
			"test", path)
		{
			private static final long serialVersionUID = 1L;

			protected FileSystemResource getFileSystemResource()
			{
				return fileSystemResource;

			}
		};
		assertEquals("text/plain_provided_by_detector", fileSystemResource.getMimeType());

		final FileSystemResource fileSystemResourceMime = new FileSystemResource(path)
		{
			private static final long serialVersionUID = 1L;

			protected String getMimeType() throws IOException
			{
				return "text/plain";
			}
		};
		FileSystemResourceReference fileSystemResourceReferenceOverriddenMime = new FileSystemResourceReference(
			"test", path)
		{
			private static final long serialVersionUID = 1L;

			@Override
			protected FileSystemResource getFileSystemResource()
			{
				return fileSystemResourceMime;
			}
		};
		assertEquals("text/plain", fileSystemResourceMime.getMimeType());
	}

	/**
	 * Test serialization of {@link FileSystemResource}
	 */
	@Test
	void testSerialization() throws IOException, URISyntaxException
	{
		InputStream inputStream = null;
		try
		{
			URL resource = FileSystemResourceReferenceTest.class.getResource("FileSystemResourceReference.txt");
			Path path = FileSystemResourceReference.getPath(resource.toURI());
			final FileSystemResource fileSystemResource = new FileSystemResource(path);
			final FileSystemResource cloned = WicketObjects.cloneObject(fileSystemResource);

			assertEquals(cloned.getSize(), 54);

			// Content
			inputStream = cloned.getInputStream();
			ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
			IOUtils.copy(inputStream, outputStream);
			assertEquals("FileSystemResourceReference.zip content in normal file",
					outputStream.toString());
		}
		finally
		{
			IOUtils.closeQuietly(inputStream);
		}
	}


	/**
	 * Byte ranges of a file, served with a {@code PartWriterCallback}
	 *
	 * @throws IOException
	 *             if the file can't be read
	 * @throws URISyntaxException
	 *             if the URI is not readable
	 */
	@Test
	void testContentRange() throws IOException, URISyntaxException
	{
		URL resource = FileSystemResourceReferenceTest.class.getResource("FileSystemResourceReference.txt");
		FileSystemResource fileSystemResource = new FileSystemResource(
			FileSystemResourceReference.getPath(resource.toURI()));

		assertRangeResponse(fileSystemResource, "bytes=0-9", 206, "bytes 0-9/54", "FileSystem");
		assertRangeResponse(fileSystemResource, "bytes=50-", 206, "bytes 50-53/54", "file");
		assertRangeResponse(fileSystemResource, "bytes=-4", 200, null,
			"FileSystemResourceReference.zip content in normal file");
		assertRangeResponse(fileSystemResource, "bytes=43-99", 206, "bytes 43-53/54", "normal file");
		assertRangeResponse(fileSystemResource, "bytes=54-", 416, "bytes */54", "");
		assertRangeResponse(fileSystemResource, "bytes=9-3", 200, null,
			"FileSystemResourceReference.zip content in normal file");
	}

	private void assertRangeResponse(FileSystemResource fileSystemResource, String range,
		int status, String contentRange, String body)
	{
		ServletWebRequest request = (ServletWebRequest)tester.getRequestCycle().getRequest();
		MockHttpServletRequest httpRequest = (MockHttpServletRequest)request.getContainerRequest();
		httpRequest.setHeader("range", range);
		MockHttpServletResponse httpResponse = new MockHttpServletResponse(httpRequest);
		fileSystemResource.respond(
			new Attributes(request, new ServletWebResponse(request, httpResponse)));

		assertEquals(status, httpResponse.getStatus(), range);
		assertEquals(contentRange, httpResponse.getHeader("Content-Range"), range);
		assertEquals(body, httpResponse.getDocument(), range);
	}
}
