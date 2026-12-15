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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.fail;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.file.FileSystems;
import java.nio.file.attribute.PosixFilePermission;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import org.apache.commons.fileupload2.core.DiskFileItemFactory;
import org.apache.commons.fileupload2.core.FileItem;
import org.apache.wicket.util.file.File;
import org.apache.wicket.util.file.FileCleaner;
import org.apache.wicket.util.file.FileCleanerTrackerAdapter;
import org.apache.wicket.util.file.IFileCleaner;
import org.apache.wicket.util.string.Strings;
import org.apache.wicket.util.tester.FormTester;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.Test;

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
	 * The temporary file lands in a directory the other users of the machine can read and list, so
	 * neither the upload nor the path it is reachable under may be exposed to them.
	 *
	 * @throws IOException
	 */
	@Test
	void writeToTempFileIsNotExposedToOtherUsers() throws IOException
	{
		assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"));

		tester.startPage(TestPage.class);

		// the mock session has no id of its own until something asks the container for one
		tester.getSession().bind();

		File tmp = null;
		java.io.File written = null;
		try
		{
			tmp = FileUploadFieldTest.writeTestFile(1);
			FormTester formtester = tester.newFormTester("form");
			formtester.setFile("upload", tmp, "text/plain");
			formtester.submit();

			String sessionId = tester.getSession().getId();
			assertFalse(Strings.isEmpty(sessionId));

			written = ((TestPage)tester.getLastRenderedPage()).testFile;
			assertNotNull(written);

			assertFalse(written.getAbsolutePath().contains(sessionId),
				"the path carries the session id: " + written.getAbsolutePath());

			Set<PosixFilePermission> permissions = java.nio.file.Files
				.getPosixFilePermissions(written.toPath().getParent());
			assertEquals(EnumSet.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE,
				PosixFilePermission.OWNER_EXECUTE), permissions);
		}
		finally
		{
			if (written != null)
			{
				written.delete();
				written.getParentFile().delete();
			}
			if (tmp != null && tmp.exists())
			{
				tmp.delete();
			}
		}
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
