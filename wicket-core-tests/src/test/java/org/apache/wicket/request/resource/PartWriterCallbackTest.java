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
package org.apache.wicket.request.resource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import org.apache.wicket.protocol.http.mock.MockHttpServletRequest;
import org.apache.wicket.protocol.http.mock.MockHttpServletResponse;
import org.apache.wicket.protocol.http.servlet.ServletWebRequest;
import org.apache.wicket.protocol.http.servlet.ServletWebResponse;
import org.apache.wicket.request.cycle.RequestCycle;
import org.apache.wicket.request.resource.AbstractResource.ContentRangeType;
import org.apache.wicket.request.resource.IResource.Attributes;
import org.apache.wicket.response.ByteArrayResponse;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.Test;

/**
 * Tests for {@link PartWriterCallback}, and for the byte ranges {@link AbstractResource} answers
 * with it
 */
class PartWriterCallbackTest extends WicketTestCase
{
	private static final String CONTENT = "0123456789";

	@Test
	void unsatisfiableRangeClosesTheStream()
	{
		TrackingInputStream stream = new TrackingInputStream(CONTENT, Integer.MAX_VALUE);

		MockHttpServletResponse response = respond(partResource(stream, 10), "bytes=30-");

		assertEquals(416, response.getStatus());
		assertEquals("bytes */10", response.getHeader("Content-Range"));
		assertEquals("", response.getDocument());
		assertTrue(stream.closed);
	}

	@Test
	void unsatisfiableRangeGetsNoBodyFromAnyWriteCallback()
	{
		AbstractResource resource = new AbstractResource()
		{
			@Override
			protected ResourceResponse newResourceResponse(Attributes attributes)
			{
				ResourceResponse response = new ResourceResponse();
				response.setContentLength(CONTENT.length());
				response.setAcceptRange(ContentRangeType.BYTES);
				response.setWriteCallback(new WriteCallback()
				{
					@Override
					public void writeData(Attributes attributes)
					{
						attributes.getResponse().write(CONTENT);
					}
				});
				return response;
			}
		};

		MockHttpServletResponse response = respond(resource, "bytes=10-");

		assertEquals(416, response.getStatus());
		assertEquals("", response.getDocument());
	}

	@Test
	void rangeOnEmptyContentIsIgnored()
	{
		MockHttpServletResponse response = respond(partResource(stream(""), 0), "bytes=0-");

		assertEquals(200, response.getStatus());
		assertNull(response.getHeader("Content-Range"));
		assertEquals("0", response.getHeader("Content-Length"));
		assertEquals("", response.getDocument());
	}

	@Test
	void rangeOnUnknownLengthIsIgnored()
	{
		for (String range : new String[] { "bytes=-5", "bytes=-0", "bytes=0-", "bytes=2-4" })
		{
			MockHttpServletResponse response = respond(partResource(stream(CONTENT), -1), range);

			assertEquals(200, response.getStatus(), range);
			assertNull(response.getHeader("Content-Range"), range);
			assertEquals(CONTENT, response.getDocument(), range);
		}
	}

	@Test
	void firstOfSeveralRangesStartingPastTheEndServesTheWholeContent()
	{
		MockHttpServletResponse response = respond(partResource(stream(CONTENT), 10),
			"bytes=20-30,0-4");

		assertEquals(200, response.getStatus());
		assertNull(response.getHeader("Content-Range"));
		assertEquals("10", response.getHeader("Content-Length"));
		assertEquals(CONTENT, response.getDocument());
	}

	@Test
	void openEndedRangeEndsAtTheContentLength()
	{
		// the stream holds more than the content length declared for it
		MockHttpServletResponse response = respond(partResource(stream(CONTENT + "abc"), 10),
			"bytes=7-");

		assertEquals(206, response.getStatus());
		assertEquals("bytes 7-9/10", response.getHeader("Content-Range"));
		assertEquals("789", response.getDocument());
	}

	@Test
	void shortSkipsStillStartAtTheFirstByte()
	{
		MockHttpServletResponse response = respond(
			partResource(new TrackingInputStream(CONTENT, 1), 10), "bytes=5-7");

		assertEquals(206, response.getStatus());
		assertEquals("bytes 5-7/10", response.getHeader("Content-Range"));
		assertEquals("567", response.getDocument());
	}

	@Test
	void streamEndingBeforeTheRangeWritesNothing() throws IOException
	{
		ByteArrayResponse response = new ByteArrayResponse();

		// the stream holds less than the content length declared for it
		new PartWriterCallback(stream(CONTENT), 20L, 15L, -1L)
			.writeData(new Attributes(tester.getRequestCycle().getRequest(), response));

		assertEquals(0, response.getBytes().length);
	}

	/**
	 * The keys keep holding the first and the last byte. A suffix range cannot be stored in them
	 * before the content length is known, so it leaves them unset, like an invalid range.
	 */
	@Test
	void rangeKeysHoldTheFirstAndTheLastByte()
	{
		assertRangeKeys("bytes=3-7", 3L, 7L);
		assertRangeKeys("bytes=3-", 3L, -1L);
		assertRangeKeys("bytes=30-", 30L, -1L);
		assertRangeKeys("bytes=3-99,0-1", 3L, 99L);
		assertRangeKeys("bytes=-5", null, null);
		assertRangeKeys("bytes=-0", null, null);
		assertRangeKeys("bytes=7-3", null, null);
		assertRangeKeys("bytes=5", null, null);
	}

	private void assertRangeKeys(String range, Long startbyte, Long endbyte)
	{
		Long[] keys = new Long[2];
		respond(new AbstractResource()
		{
			@Override
			protected ResourceResponse newResourceResponse(Attributes attributes)
			{
				keys[0] = RequestCycle.get().getMetaData(CONTENT_RANGE_STARTBYTE);
				keys[1] = RequestCycle.get().getMetaData(CONTENT_RANGE_ENDBYTE);
				ResourceResponse response = new ResourceResponse();
				response.setWriteCallback(new PartWriterCallback(stream(""), 0L, null, null));
				return response;
			}
		}, range);

		assertEquals(startbyte, keys[0], range);
		assertEquals(endbyte, keys[1], range);
	}

	private MockHttpServletResponse respond(AbstractResource resource, String range)
	{
		ServletWebRequest request = (ServletWebRequest)tester.getRequestCycle().getRequest();
		MockHttpServletRequest httpRequest = (MockHttpServletRequest)request.getContainerRequest();
		httpRequest.setHeader("range", range);
		MockHttpServletResponse httpResponse = new MockHttpServletResponse(httpRequest);
		resource.respond(new Attributes(request, new ServletWebResponse(request, httpResponse)));
		return httpResponse;
	}

	/**
	 * A resource that serves the given stream with a {@link PartWriterCallback}, the way
	 * {@link PackageResource} does
	 */
	private static AbstractResource partResource(InputStream stream, long contentLength)
	{
		return new AbstractResource()
		{
			@Override
			protected ResourceResponse newResourceResponse(Attributes attributes)
			{
				RequestCycle cycle = RequestCycle.get();
				ResourceResponse response = new ResourceResponse();
				response.setContentLength(contentLength);
				response.setAcceptRange(ContentRangeType.BYTES);
				response.setWriteCallback(new PartWriterCallback(stream, contentLength,
					cycle.getMetaData(CONTENT_RANGE_STARTBYTE),
					cycle.getMetaData(CONTENT_RANGE_ENDBYTE)).setClose(true));
				return response;
			}
		};
	}

	private static InputStream stream(String content)
	{
		return new ByteArrayInputStream(content.getBytes(StandardCharsets.US_ASCII));
	}

	/**
	 * A stream that skips at most {@code maxSkip} bytes at a time, and tells whether it was closed
	 */
	private static class TrackingInputStream extends ByteArrayInputStream
	{
		private final int maxSkip;

		private boolean closed;

		private TrackingInputStream(String content, int maxSkip)
		{
			super(content.getBytes(StandardCharsets.US_ASCII));
			this.maxSkip = maxSkip;
		}

		@Override
		public synchronized long skip(long n)
		{
			return super.skip(Math.min(n, maxSkip));
		}

		@Override
		public void close()
		{
			closed = true;
		}
	}
}
