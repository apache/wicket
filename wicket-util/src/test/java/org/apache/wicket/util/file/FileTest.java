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
package org.apache.wicket.util.file;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.NotSerializableException;
import java.io.OutputStream;
import java.io.Serializable;
import java.nio.file.Path;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests for {@link File}
 */
class FileTest
{
	@TempDir
	Path folder;

	private RecordingFile file;

	@BeforeEach
	void createFile()
	{
		file = new RecordingFile(folder.resolve("object.ser").toString());
	}

	@Test
	void readsWrittenObject() throws Exception
	{
		writeAndRead("x".repeat(10));
	}

	@Test
	void readsWrittenObjectLargerThanBuffer() throws Exception
	{
		writeAndRead("x".repeat(20_000));
	}

	private void writeAndRead(String object) throws Exception
	{
		file.writeObject(object);

		assertTrue(file.outputClosed, "the output stream was not closed");
		assertEquals(object, file.readObject());
		assertTrue(file.inputClosed, "the input stream was not closed");
	}

	@Test
	void closesStreamWhenObjectCannotBeWritten()
	{
		assertThrows(NotSerializableException.class, () -> file.writeObject(new NotReallySerializable()));

		assertTrue(file.outputClosed, "the output stream was not closed");
	}

	@Test
	void closesStreamWhenObjectCannotBeRead() throws Exception
	{
		file.write("not an object");

		assertThrows(IOException.class, () -> file.readObject());

		assertTrue(file.inputClosed, "the input stream was not closed");
	}

	private static class NotReallySerializable implements Serializable
	{
		private static final long serialVersionUID = 1L;

		@SuppressWarnings("unused")
		private final Object field = new Object();
	}

	/**
	 * Records whether its streams were closed.
	 */
	private static class RecordingFile extends File
	{
		private static final long serialVersionUID = 1L;

		private boolean inputClosed;

		private boolean outputClosed;

		private RecordingFile(String pathname)
		{
			super(pathname);
		}

		@Override
		public InputStream inputStream() throws FileNotFoundException
		{
			return new BufferedInputStream(new FileInputStream(this))
			{
				@Override
				public void close() throws IOException
				{
					inputClosed = true;
					super.close();
				}
			};
		}

		@Override
		public OutputStream outputStream() throws FileNotFoundException
		{
			return new BufferedOutputStream(new FileOutputStream(this))
			{
				@Override
				public void close() throws IOException
				{
					outputClosed = true;
					super.close();
				}
			};
		}
	}
}
