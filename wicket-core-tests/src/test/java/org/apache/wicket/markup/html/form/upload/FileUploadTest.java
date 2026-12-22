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
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.security.MessageDigest;
import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.TimeUnit;

import org.apache.commons.fileupload2.core.DiskFileItemFactory;
import org.apache.commons.fileupload2.core.FileItem;
import org.apache.wicket.util.file.File;
import org.apache.wicket.util.file.FileCleaner;
import org.apache.wicket.util.file.FileCleanerTrackerAdapter;
import org.apache.wicket.util.file.IFileCleaner;
import org.apache.wicket.util.tester.FormTester;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;

/**
 * Test of FileUpload
 *
 * @author Frank Bille (billen)
 */
class FileUploadTest extends WicketTestCase
{

	/**
	 * Test that when getting an input stream a new input stream is returned every time.
	 *
	 * Also test that the inputstream is saved internally for later closing.
	 *
	 * @throws Exception
	 */
	@Test
	void getInputStream() throws Exception
	{
		final IFileCleaner fileUploadCleaner = new FileCleaner();

		DiskFileItemFactory itemFactory = DiskFileItemFactory.builder()
					.setFileCleaningTracker(new FileCleanerTrackerAdapter(fileUploadCleaner))
					.get();

		FileItem fileItem = itemFactory.fileItemBuilder()
				.setContentType("text/java")
				.setFieldName("dummyFieldName")
				.setFormField(false)
				.setFileName("FileUploadTest.java")
				.get();

        // Initialize the upload
        fileItem.getOutputStream().close();

		// Get the internal list out
		Field inputStreamsField = FileUpload.class.getDeclaredField("inputStreamsToClose");
		inputStreamsField.setAccessible(true);

		FileUpload fileUpload = new FileUpload(fileItem);

		List<?> inputStreams = (List<?>)inputStreamsField.get(fileUpload);

		assertNull(inputStreams);

		InputStream is1 = fileUpload.getInputStream();
		inputStreams = (List<?>)inputStreamsField.get(fileUpload);

		assertEquals(1, inputStreams.size());

		InputStream is2 = fileUpload.getInputStream();
		inputStreams = (List<?>)inputStreamsField.get(fileUpload);

		assertEquals(2, inputStreams.size());

		assertNotSame(is1, is2);

		// Ok lets close all the streams
		try
		{
			fileUpload.closeStreams();
		}
		catch (Exception e)
		{
			fail();
		}

		inputStreams = (List<?>)inputStreamsField.get(fileUpload);

		assertNull(inputStreams);

		fileUploadCleaner.destroy();
	}

	/**
	 * @see <a href="https://issues.apache.org/jira/browse/WICKET-3715">WICKET-3715</a>
	 * @throws IOException
	 */
	@Test
	void writeToTempFile() throws IOException
	{
		tester.startPage(TestPage.class);

		File tmp = null;
		try
		{
			tmp = FileUploadFieldTest.writeTestFile(1);
			FormTester formtester = tester.newFormTester("form");
			formtester.setFile("upload", tmp, "text/plain");
			formtester.submit();

			TestPage page = (TestPage)tester.getLastRenderedPage();
			assertNotNull(page.testFile);
		}
		finally
		{
			if (tmp != null && tmp.exists())
			{
				tmp.delete();
			}
		}
	}

	/**
	 * The temporary file an upload is written to is readable by its owner alone, and the request
	 * the upload arrived in leaves nothing in its name.
	 *
	 * @throws Exception
	 */
	@Test
	void writeToTempFileIsPrivateToItsOwner() throws Exception
	{
		final IFileCleaner fileUploadCleaner = new FileCleaner();

		DiskFileItemFactory itemFactory = DiskFileItemFactory.builder()
			.setFileCleaningTracker(new FileCleanerTrackerAdapter(fileUploadCleaner))
			.get();

		FileItem fileItem = itemFactory.fileItemBuilder()
			.setContentType("text/plain")
			.setFieldName("dummyFieldName")
			.setFormField(false)
			.setFileName("FileUploadTest.txt")
			.get();

		byte[] content = "upload".getBytes(StandardCharsets.UTF_8);
		try (OutputStream output = fileItem.getOutputStream())
		{
			output.write(content);
		}

		java.io.File temp = new FileUpload(fileItem).writeToTempFile();
		Path path = temp.toPath();
		try
		{
			assertArrayEquals(content, Files.readAllBytes(path));

			assertFalse(temp.getName().contains("dummyFieldName"),
				"the field name is part of the name: " + temp.getName());

			if (path.getFileSystem().supportedFileAttributeViews().contains("posix"))
			{
				assertEquals(
					EnumSet.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE),
					Files.getPosixFilePermissions(path));
			}
		}
		finally
		{
			Files.deleteIfExists(path);
			fileUploadCleaner.destroy();
		}
	}

	@Test
	@Timeout(value = 5, unit = TimeUnit.SECONDS)
	void getDigestHandlesZeroNegativeAndLargeDiskBackedSizes(@TempDir Path tempDir) throws Exception
	{
		byte[] payload = "digest-payload".getBytes(StandardCharsets.UTF_8);
		byte[] expectedPayloadDigest = MessageDigest.getInstance("SHA-256").digest(payload);
		byte[] expectedEmptyDigest = MessageDigest.getInstance("SHA-256").digest(new byte[0]);

		Path emptyFile = Files.createFile(tempDir.resolve("empty.bin"));
		Path payloadFile = Files.write(tempDir.resolve("payload.bin"), payload);

		FileItem emptyDiskItem = Mockito.mock(FileItem.class);
		Mockito.when(emptyDiskItem.isInMemory()).thenReturn(false);
		Mockito.when(emptyDiskItem.getSize()).thenReturn(0L);
		Mockito.when(emptyDiskItem.getInputStream())
			.thenAnswer(inv -> guardZeroLengthReadLoop(Files.newInputStream(emptyFile)));
		assertArrayEquals(expectedEmptyDigest, new FileUpload(emptyDiskItem).getDigest("SHA-256"));

		for (long reportedSize : new long[] { -1L, (1L << 31) + 123L, 1L << 32 })
		{
			FileItem item = Mockito.mock(FileItem.class);
			Mockito.when(item.isInMemory()).thenReturn(false);
			Mockito.when(item.getSize()).thenReturn(reportedSize);
			Mockito.when(item.getInputStream())
				.thenAnswer(inv -> guardZeroLengthReadLoop(Files.newInputStream(payloadFile)));
			assertArrayEquals(expectedPayloadDigest, new FileUpload(item).getDigest("SHA-256"));
		}
	}

	private static InputStream guardZeroLengthReadLoop(InputStream delegate)
	{
		return new FilterInputStream(delegate)
		{
			private int zeroReads;

			@Override
			public int read(byte[] b, int off, int len) throws IOException
			{
				int read = super.read(b, off, len);
				if (read == 0 && ++zeroReads > 1000)
				{
					throw new IllegalStateException("Infinite zero-length read loop detected");
				}
				return read;
			}
		};
	}

	/** */
	public static class TestPage extends MockPageWithFormAndUploadField
	{
		/** */
		private static final long serialVersionUID = 1L;
		java.io.File testFile;

		@Override
		protected void handleFormSubmit() throws Exception
		{
			super.handleFormSubmit();
			testFile = getFileUpload().writeToTempFile();
		}
	}
}
