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
package org.apache.wicket.markup.html.form.upload;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;

import jakarta.servlet.http.Part;

import org.apache.wicket.protocol.http.mock.MockHttpServletRequest;
import org.apache.wicket.protocol.http.servlet.MultipartServletWebRequestImpl;
import org.apache.wicket.request.resource.AbstractResource;
import org.apache.wicket.util.lang.Bytes;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Asserts that {@link FileUpload#writeTo(File)} saves the upload to the file it is given when the
 * upload arrived through the Servlet multipart API, the fallback
 * {@code MultipartServletWebRequestImpl#parseFileParts()} takes for a container that has already
 * parsed the request body.
 * <p>
 * On that path the upload is a {@code ServletPartFileItem} wrapping a {@link Part}.
 * {@link Part#write(String)} takes a file name, which the container resolves against the directory
 * named by its own multipart configuration, so handing it one cannot save the upload where the
 * application asked.
 */
class FileUploadServletPartWriteToTest extends WicketTestCase
{
	private static final String FIELD = "upload";

	private static final byte[] CONTENT = "uploaded content".getBytes(StandardCharsets.UTF_8);

	/** Stands in for the directory a container's multipart configuration names. */
	@TempDir
	private Path containerLocation;

	/** Stands in for the directory an application saves its uploads to. */
	@TempDir
	private Path applicationFolder;

	@Test
	void writeToSavesTheUploadToTheGivenFile() throws Exception
	{
		MockHttpServletRequest request = tester.getRequest();
		request.setUseMultiPartContentType(true);
		request.setPart(FIELD, new ContainerPart(FIELD, CONTENT, containerLocation));

		MultipartServletWebRequestImpl multipart =
			new MultipartServletWebRequestImpl(request, "", Bytes.MAX, "uploadId");
		multipart.parseFileParts();

		FileUpload upload = new FileUpload(multipart.getFile(FIELD).get(0));
		File target = applicationFolder.resolve("saved.txt").toFile();

		upload.writeTo(target);

		assertArrayEquals(CONTENT, Files.readAllBytes(target.toPath()),
			"the upload should be saved to the file writeTo was given");
		assertFalse(Files.exists(containerLocation.resolve(target.getName())),
			"the upload should not land in the container's multipart directory");
	}

	/**
	 * A {@link Part} that writes under its own directory for a relative name, as the containers do.
	 */
	private static class ContainerPart implements Part
	{
		private final LinkedHashMap<String, List<String>> headers = new LinkedHashMap<>();
		private final String fieldName;
		private final byte[] data;
		private final Path location;

		private ContainerPart(String fieldName, byte[] data, Path location)
		{
			this.fieldName = fieldName;
			this.data = data;
			this.location = location;
			headers.put(AbstractResource.CONTENT_DISPOSITION_HEADER_NAME,
				Arrays.asList("attachment;filename=uploaded.txt"));
		}

		@Override
		public InputStream getInputStream()
		{
			return new ByteArrayInputStream(data);
		}

		@Override
		public String getContentType()
		{
			return "text/plain";
		}

		@Override
		public String getName()
		{
			return fieldName;
		}

		@Override
		public String getSubmittedFileName()
		{
			return "uploaded.txt";
		}

		@Override
		public long getSize()
		{
			return data.length;
		}

		@Override
		public void write(String fileName) throws IOException
		{
			Path file = Path.of(fileName);
			Files.write(file.isAbsolute() ? file : location.resolve(file), data);
		}

		@Override
		public void delete()
		{
		}

		@Override
		public String getHeader(String name)
		{
			return headers.containsKey(name) ? headers.get(name).get(0) : null;
		}

		@Override
		public Collection<String> getHeaders(String name)
		{
			return headers.get(name);
		}

		@Override
		public Collection<String> getHeaderNames()
		{
			return headers.keySet();
		}
	}
}
