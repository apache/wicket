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
package org.apache.wicket.markup.html.form.upload.resource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;

import org.apache.wicket.WicketRuntimeException;
import org.apache.wicket.markup.html.form.upload.FileUpload;
import org.apache.wicket.util.file.File;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FolderUploadsFileManagerTest
{
	@TempDir
	Path tempDir;

	@Test
	void getFileRejectsTraversalInUploadFieldId()
	{
		FolderUploadsFileManager manager = new FolderUploadsFileManager(new File(tempDir.toFile()));

		assertThrows(SecurityException.class, () -> manager.getFile("../escaped", "safe.txt"));
	}

	@Test
	void getFileRejectsTraversalInClientFileName()
	{
		FolderUploadsFileManager manager = new FolderUploadsFileManager(new File(tempDir.toFile()));

		assertThrows(SecurityException.class, () -> manager.getFile("uploadField", "../../etc/passwd"));
	}

	@Test
	void storeRejectsTraversalInUploadFieldId() throws IOException
	{
		FolderUploadsFileManager manager = new FolderUploadsFileManager(new File(tempDir.toFile()));
		FileUpload fileUpload = newFileUpload("safe.txt", "content");

		assertThrows(SecurityException.class, () -> manager.store(fileUpload, "../escaped"));
	}

	@Test
	void storeKeepsFilesOfTheSameClientFileNameApart() throws IOException
	{
		FolderUploadsFileManager manager = new FolderUploadsFileManager(new File(tempDir.toFile()));

		String first = manager.store(newFileUpload("same.txt", "first"), "uploadField");
		String second = manager.store(newFileUpload("same.txt", "second"), "uploadField");

		assertNotEquals(first, second);
		assertEquals("first",
			Files.readString(manager.getFile("uploadField", first).toPath(), StandardCharsets.UTF_8));
		assertEquals("second",
			Files.readString(manager.getFile("uploadField", second).toPath(), StandardCharsets.UTF_8));
	}

	@Test
	void storeCreatesFilesAndFoldersAccessibleToTheirOwnerOnly() throws IOException
	{
		assumeTrue(tempDir.getFileSystem().supportedFileAttributeViews().contains("posix"));
		Path uploads = tempDir.resolve("parent").resolve("uploads");
		FolderUploadsFileManager manager = new FolderUploadsFileManager(new File(uploads.toFile()));

		String name = manager.store(newFileUpload("safe.txt", "content"), "uploadField");

		Path field = uploads.resolve("uploadField");
		assertEquals("rwx------ rwx------ rw-------", permissions(uploads) + " " +
			permissions(field) + " " + permissions(field.resolve(name)));
		assertEquals(permissions(Files.createDirectory(tempDir.resolve("default"))),
			permissions(uploads.getParent()));
	}

	@Test
	void storeIsNotBrokenOffByAnInterrupt() throws IOException
	{
		FolderUploadsFileManager manager = new FolderUploadsFileManager(new File(tempDir.toFile()));
		FileUpload fileUpload = newFileUpload("safe.txt", "content");

		String name;
		Thread.currentThread().interrupt();
		try
		{
			name = manager.store(fileUpload, "uploadField");
		}
		finally
		{
			Thread.interrupted();
		}

		assertEquals("content",
			Files.readString(manager.getFile("uploadField", name).toPath(), StandardCharsets.UTF_8));
	}

	@Test
	void storeLeavesNoPartialFileBehindWhenItFails() throws IOException
	{
		FolderUploadsFileManager manager = new FolderUploadsFileManager(new File(tempDir.toFile()));
		IOException failure = new IOException("the disk is full");
		InputStream failing = new InputStream()
		{
			@Override
			public int read() throws IOException
			{
				throw failure;
			}
		};
		FileUpload fileUpload = mock(FileUpload.class);
		when(fileUpload.getInputStream()).thenReturn(new SequenceInputStream(
			new ByteArrayInputStream("content".getBytes(StandardCharsets.UTF_8)), failing));

		WicketRuntimeException thrown = assertThrows(WicketRuntimeException.class,
			() -> manager.store(fileUpload, "uploadField"));

		assertSame(failure, thrown.getCause());
		assertEquals(0, tempDir.resolve("uploadField").toFile().list().length);
	}

	@SuppressWarnings("removal")
	@Test
	void saveRejectsTraversalInUploadFieldId() throws IOException
	{
		FolderUploadsFileManager manager = new FolderUploadsFileManager(new File(tempDir.toFile()));
		FileUpload fileUpload = mock(FileUpload.class);
		when(fileUpload.getClientFileName()).thenReturn("safe.txt");
		when(fileUpload.getInputStream())
			.thenReturn(new ByteArrayInputStream("content".getBytes(StandardCharsets.UTF_8)));

		assertThrows(SecurityException.class, () -> manager.save(fileUpload, "../escaped"));
	}

	@SuppressWarnings("removal")
	@Test
	void saveRejectsTraversalInClientFileName() throws IOException
	{
		FolderUploadsFileManager manager = new FolderUploadsFileManager(new File(tempDir.toFile()));
		FileUpload fileUpload = mock(FileUpload.class);
		when(fileUpload.getClientFileName()).thenReturn("../../etc/passwd");
		when(fileUpload.getInputStream())
			.thenReturn(new ByteArrayInputStream("content".getBytes(StandardCharsets.UTF_8)));

		assertThrows(SecurityException.class, () -> manager.save(fileUpload, "uploadField"));
	}

	@SuppressWarnings("removal")
	@Test
	void saveSucceedsWithValidUploadFieldIdAndClientFileName() throws IOException
	{
		FolderUploadsFileManager manager = new FolderUploadsFileManager(new File(tempDir.toFile()));
		FileUpload fileUpload = mock(FileUpload.class);
		when(fileUpload.getClientFileName()).thenReturn("safe.txt");
		when(fileUpload.getInputStream())
			.thenReturn(new ByteArrayInputStream("content".getBytes(StandardCharsets.UTF_8)));

		manager.save(fileUpload, "uploadField");

		Path savedFile = tempDir.resolve("uploadField").resolve("safe.txt");
		assertTrue(Files.exists(savedFile));
		assertEquals("content", Files.readString(savedFile, StandardCharsets.UTF_8));
	}

	private static String permissions(Path path) throws IOException
	{
		return PosixFilePermissions.toString(Files.getPosixFilePermissions(path));
	}

	private static FileUpload newFileUpload(String clientFileName, String content)
		throws IOException
	{
		FileUpload fileUpload = mock(FileUpload.class);
		when(fileUpload.getClientFileName()).thenReturn(clientFileName);
		when(fileUpload.getInputStream())
			.thenReturn(new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8)));
		return fileUpload;
	}
}
