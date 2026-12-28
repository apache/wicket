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
package org.apache.wicket.protocol.http.servlet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicReference;

import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;

import org.apache.commons.fileupload2.core.DiskFileItemFactory;
import org.apache.wicket.protocol.http.mock.MockHttpServletRequest;
import org.apache.wicket.util.WicketTestTag;
import org.apache.wicket.util.lang.Bytes;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Tests the {@link UploadInfo} that is kept while the parts of a multipart request are parsed.
 */
class MultipartServletWebRequestProgressTest extends WicketTestCase
{
	/**
	 * A container answers {@code -1} for {@link HttpServletRequest#getContentLength()} when the
	 * length does not fit an {@code int}, which must not end up as the size of the upload.
	 */
	@Test
	void totalBytesOverTwoGigabytes() throws Exception
	{
		UploadInfo info = parse(3L * Integer.MAX_VALUE, 0);

		assertEquals(3L * Integer.MAX_VALUE, info.getTotalBytes());
		assertEquals(0, info.getPercentageComplete());
	}

	@Test
	@Tag(WicketTestTag.SLOW)
	void bytesUploadedOverTwoGigabytes() throws Exception
	{
		UploadInfo info = parse(2L * Integer.MAX_VALUE, Integer.MAX_VALUE);

		assertTrue(info.getBytesUploaded() > Integer.MAX_VALUE);
		assertEquals(50, info.getPercentageComplete());
	}

	/**
	 * Parses a request with a content length and a number of bytes in front of its first part.
	 *
	 * @return the progress when all of the request is read
	 */
	private UploadInfo parse(long contentLength, long preamble) throws Exception
	{
		tester.getApplication().getApplicationSettings().setUploadProgressUpdatesEnabled(true);
		MockHttpServletRequest request = tester.getRequest();
		request.setUseMultiPartContentType(true);
		request.getPostParameters().setParameterValue("field", "value");
		HttpServletRequest largeRequest = new HttpServletRequestWrapper(request)
		{
			@Override
			public int getContentLength()
			{
				return -1;
			}

			@Override
			public long getContentLengthLong()
			{
				return contentLength;
			}

			@Override
			public ServletInputStream getInputStream() throws IOException
			{
				return new PreambleInputStream(preamble, super.getInputStream());
			}
		};
		AtomicReference<UploadInfo> uploadInfo = new AtomicReference<>();

		MultipartServletWebRequestImpl multipart = new MultipartServletWebRequestImpl(largeRequest,
			"", Bytes.MAX, "upload", DiskFileItemFactory.builder().get())
		{
			@Override
			protected void onUploadCompleted()
			{
				uploadInfo.set(getUploadInfo(getContainerRequest(), "upload"));
				super.onUploadCompleted();
			}
		};
		multipart.parseFileParts();

		assertEquals("value",
			multipart.getRequestParameters().getParameterValue("field").toString());
		return uploadInfo.get();
	}

	private static class PreambleInputStream extends ServletInputStream
	{
		private long preamble;
		private final ServletInputStream body;

		private PreambleInputStream(long preamble, ServletInputStream body)
		{
			this.preamble = preamble;
			this.body = body;
		}

		@Override
		public int read() throws IOException
		{
			if (preamble > 0)
			{
				preamble--;
				return 0;
			}
			return body.read();
		}

		@Override
		public int read(byte[] b, int off, int len) throws IOException
		{
			if (preamble > 0)
			{
				int read = (int)Math.min(len, preamble);
				Arrays.fill(b, off, off + read, (byte)0);
				preamble -= read;
				return read;
			}
			return body.read(b, off, len);
		}

		@Override
		public boolean isFinished()
		{
			return body.isFinished();
		}

		@Override
		public boolean isReady()
		{
			return true;
		}

		@Override
		public void setReadListener(ReadListener readListener)
		{
			throw new UnsupportedOperationException();
		}
	}
}
