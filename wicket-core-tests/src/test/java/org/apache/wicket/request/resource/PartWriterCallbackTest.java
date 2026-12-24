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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicBoolean;

import jakarta.servlet.http.HttpServletResponse;

import org.apache.wicket.ThreadContext;
import org.apache.wicket.WicketRuntimeException;
import org.apache.wicket.protocol.http.mock.MockHttpServletRequest;
import org.apache.wicket.protocol.http.mock.MockHttpServletResponse;
import org.apache.wicket.protocol.http.servlet.ResponseIOException;
import org.apache.wicket.protocol.http.servlet.ServletWebRequest;
import org.apache.wicket.protocol.http.servlet.ServletWebResponse;
import org.apache.wicket.request.Response;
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

	@Test
	void ioExceptionClosesTheStreamWhenCloseIsEnabled()
	{
		FailingInputStream stream = new FailingInputStream(new IOException("read failed"), null);
		ByteArrayResponse response = new ByteArrayResponse();

		IOException thrown = assertThrows(IOException.class,
			() -> new PartWriterCallback(stream, 10L, null, null).setClose(true)
				.writeData(new Attributes(tester.getRequestCycle().getRequest(), response)));

		assertEquals("read failed", thrown.getMessage());
		assertEquals(0, thrown.getSuppressed().length);
		assertTrue(stream.closed);
	}

	@Test
	void closeExceptionIsSuppressedWhenWriteFails()
	{
		FailingInputStream stream = new FailingInputStream(new IOException("read failed"),
			new IOException("close failed"));
		ByteArrayResponse response = new ByteArrayResponse();

		IOException thrown = assertThrows(IOException.class,
			() -> new PartWriterCallback(stream, 10L, null, null).setClose(true)
				.writeData(new Attributes(tester.getRequestCycle().getRequest(), response)));

		assertEquals("read failed", thrown.getMessage());
		assertEquals(1, thrown.getSuppressed().length);
		assertEquals("close failed", thrown.getSuppressed()[0].getMessage());
		assertTrue(stream.closed);
	}

	@Test
	void sameExceptionInstanceOnReadAndCloseIsNotSelfSuppressed()
	{
		IOException shared = new IOException("shared failure");
		FailingInputStream stream = new FailingInputStream(shared, shared);
		ByteArrayResponse response = new ByteArrayResponse();

		IOException thrown = assertThrows(IOException.class,
			() -> new PartWriterCallback(stream, 10L, null, null).setClose(true)
				.writeData(new Attributes(tester.getRequestCycle().getRequest(), response)));

		assertSame(shared, thrown);
		assertEquals(0, thrown.getSuppressed().length);
		assertTrue(stream.closed);
	}

	@Test
	void ioExceptionThroughRespondClosesStreamOnce()
	{
		FailingInputStream stream = new FailingInputStream(new IOException("read failed"), null);

		WicketRuntimeException thrown = assertThrows(WicketRuntimeException.class,
			() -> respond(partResource(stream, 10), null));

		assertEquals("read failed", thrown.getCause().getMessage());
		assertTrue(stream.closed);
		assertEquals(1, stream.closeCount);
	}

	@Test
	void ioExceptionLeavesStreamOpenWhenCloseIsDisabled()
	{
		FailingInputStream stream = new FailingInputStream(new IOException("read failed"), null);
		ByteArrayResponse response = new ByteArrayResponse();

		assertThrows(IOException.class,
			() -> new PartWriterCallback(stream, 10L, null, null).setClose(false)
				.writeData(new Attributes(tester.getRequestCycle().getRequest(), response)));

		assertFalse(stream.closed);
	}

	@Test
	void responseIoExceptionIsIgnoredAndClosesStream() throws IOException
	{
		TrackingInputStream stream = new TrackingInputStream(CONTENT, Integer.MAX_VALUE);
		Response abortingResponse = new ByteArrayResponse()
		{
			@Override
			public OutputStream getOutputStream()
			{
				return new OutputStream()
				{
					@Override
					public void write(int b)
					{
						throw new ResponseIOException(new IOException("client aborted"));
					}

					@Override
					public void write(byte[] b, int off, int len)
					{
						throw new ResponseIOException(new IOException("client aborted"));
					}
				};
			}
		};

		new PartWriterCallback(stream, 10L, null, null).setClose(true)
			.writeData(new Attributes(tester.getRequestCycle().getRequest(), abortingResponse));

		assertTrue(stream.closed);
	}

	@Test
	void notModifiedResponseClosesTheStream()
	{
		TrackingInputStream stream = new TrackingInputStream(CONTENT, Integer.MAX_VALUE);
		Instant lastModified = Instant.ofEpochSecond(1_700_000_000L);
		AbstractResource resource = new AbstractResource()
		{
			@Override
			protected ResourceResponse newResourceResponse(Attributes attributes)
			{
				ResourceResponse response = new ResourceResponse();
				response.setLastModified(lastModified);
				response.setContentLength(CONTENT.length());
				response.setAcceptRange(ContentRangeType.BYTES);
				response.setWriteCallback(
					new PartWriterCallback(stream, (long)CONTENT.length(), null, null)
						.setClose(true));
				return response;
			}
		};

		ServletWebRequest request = (ServletWebRequest)tester.getRequestCycle().getRequest();
		MockHttpServletRequest httpRequest = (MockHttpServletRequest)request.getContainerRequest();
		httpRequest.addDateHeader("If-Modified-Since",
			lastModified.plusSeconds(86_400).toEpochMilli());
		MockHttpServletResponse httpResponse = new MockHttpServletResponse(httpRequest);

		resource.respond(new Attributes(request, new ServletWebResponse(request, httpResponse)));

		assertEquals(HttpServletResponse.SC_NOT_MODIFIED, httpResponse.getStatus());
		assertEquals("", httpResponse.getDocument());
		assertTrue(stream.closed);
	}

	@Test
	void errorResponseClosesTheStream()
	{
		TrackingInputStream stream = new TrackingInputStream(CONTENT, Integer.MAX_VALUE);
		AbstractResource resource = new AbstractResource()
		{
			@Override
			protected ResourceResponse newResourceResponse(Attributes attributes)
			{
				ResourceResponse response = new ResourceResponse();
				response.setError(HttpServletResponse.SC_FORBIDDEN, "Forbidden");
				response.setWriteCallback(
					new PartWriterCallback(stream, (long)CONTENT.length(), null, null)
						.setClose(true));
				return response;
			}
		};

		MockHttpServletResponse response = respond(resource, null);

		assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
		assertTrue(stream.closed);
	}

	@Test
	void noContentStatusClosesTheStream()
	{
		TrackingInputStream stream = new TrackingInputStream(CONTENT, Integer.MAX_VALUE);
		AbstractResource resource = new AbstractResource()
		{
			@Override
			protected ResourceResponse newResourceResponse(Attributes attributes)
			{
				ResourceResponse response = new ResourceResponse();
				response.setStatusCode(HttpServletResponse.SC_NO_CONTENT);
				response.setWriteCallback(
					new PartWriterCallback(stream, (long)CONTENT.length(), null, null)
						.setClose(true));
				return response;
			}
		};

		MockHttpServletResponse response = respond(resource, null);

		assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
		assertEquals("", response.getDocument());
		assertTrue(stream.closed);
	}

	@Test
	void headerFailureClosesTheStreamAndClearsUnsatisfiableMark()
	{
		TrackingInputStream failingStream = new TrackingInputStream(CONTENT, Integer.MAX_VALUE);
		AbstractResource failingResource = new AbstractResource()
		{
			@Override
			protected ResourceResponse newResourceResponse(Attributes attributes)
			{
				RequestCycle cycle = RequestCycle.get();
				ResourceResponse response = new ResourceResponse();
				response.setContentLength(CONTENT.length());
				response.setAcceptRange(ContentRangeType.BYTES);
				response.getHeaders().addHeader("server", "forbidden");
				response.setWriteCallback(new PartWriterCallback(failingStream,
					(long)CONTENT.length(), cycle.getMetaData(CONTENT_RANGE_STARTBYTE),
					cycle.getMetaData(CONTENT_RANGE_ENDBYTE)).setClose(true));
				return response;
			}
		};

		assertThrows(IllegalArgumentException.class,
			() -> respond(failingResource, "bytes=30-"));
		assertTrue(failingStream.closed);

		// A subsequent resource in the same RequestCycle without a Range header must still write
		// its full body instead of inheriting the 416 mark or range metadata.
		TrackingInputStream nextStream = new TrackingInputStream(CONTENT, Integer.MAX_VALUE);
		MockHttpServletResponse nextResponse = respond(partResource(nextStream, 10), null);

		assertEquals(HttpServletResponse.SC_OK, nextResponse.getStatus());
		assertNull(nextResponse.getHeader("Content-Range"));
		assertEquals(CONTENT, nextResponse.getDocument());
		assertTrue(nextStream.closed);
	}

	@Test
	void missingRangeHeaderClearsPreviousRangeMetaData()
	{
		MockHttpServletResponse ranged = respond(partResource(stream(CONTENT), 10), "bytes=0-4");
		assertEquals(HttpServletResponse.SC_PARTIAL_CONTENT, ranged.getStatus());
		assertEquals("01234", ranged.getDocument());

		MockHttpServletResponse fullAfterNull = respond(partResource(stream(CONTENT), 10), null);
		assertEquals(HttpServletResponse.SC_OK, fullAfterNull.getStatus());
		assertNull(fullAfterNull.getHeader("Content-Range"));
		assertEquals(CONTENT, fullAfterNull.getDocument());
		assertNull(tester.getRequestCycle().getMetaData(AbstractResource.CONTENT_RANGE_STARTBYTE));
		assertNull(tester.getRequestCycle().getMetaData(AbstractResource.CONTENT_RANGE_ENDBYTE));

		respond(partResource(stream(CONTENT), 10), "bytes=0-4,5-9");
		MockHttpServletResponse fullAfterEmpty = respond(partResource(stream(CONTENT), 10), "");
		assertEquals(HttpServletResponse.SC_OK, fullAfterEmpty.getStatus());
		assertNull(fullAfterEmpty.getHeader("Content-Range"));
		assertEquals(CONTENT, fullAfterEmpty.getDocument());
	}

	@Test
	void respondWithoutRequestCycleDoesNotFail()
	{
		ServletWebRequest request = (ServletWebRequest)tester.getRequestCycle().getRequest();
		MockHttpServletRequest httpRequest = (MockHttpServletRequest)request.getContainerRequest();
		httpRequest.setHeader("range", null);
		MockHttpServletResponse httpResponse = new MockHttpServletResponse(httpRequest);
		AtomicBoolean written = new AtomicBoolean(false);
		AbstractResource resource = new AbstractResource()
		{
			@Override
			protected ResourceResponse newResourceResponse(Attributes attributes)
			{
				ResourceResponse response = new ResourceResponse();
				response.setWriteCallback(new WriteCallback()
				{
					@Override
					public void writeData(Attributes attributes)
					{
						written.set(true);
						attributes.getResponse().write(CONTENT);
					}
				});
				return response;
			}
		};

		RequestCycle previousCycle = RequestCycle.get();
		ThreadContext.setRequestCycle(null);
		try
		{
			resource.respond(
				new Attributes(request, new ServletWebResponse(request, httpResponse)));
		}
		finally
		{
			ThreadContext.setRequestCycle(previousCycle);
		}

		assertTrue(written.get());
		assertEquals(CONTENT, httpResponse.getDocument());
	}

	@Test
	void missingWriteCallbackThrowsIllegalStateException()
	{
		AbstractResource resource = new AbstractResource()
		{
			@Override
			protected ResourceResponse newResourceResponse(Attributes attributes)
			{
				return new ResourceResponse();
			}
		};

		assertThrows(IllegalStateException.class, () -> respond(resource, null));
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

	private static class FailingInputStream extends InputStream
	{
		private final IOException readException;
		private final IOException closeException;
		private boolean closed;
		private int closeCount;

		private FailingInputStream(IOException readException, IOException closeException)
		{
			this.readException = readException;
			this.closeException = closeException;
		}

		@Override
		public int read() throws IOException
		{
			throw readException;
		}

		@Override
		public int read(byte[] b, int off, int len) throws IOException
		{
			throw readException;
		}

		@Override
		public void close() throws IOException
		{
			closed = true;
			closeCount++;
			if (closeException != null)
			{
				throw closeException;
			}
		}
	}
}
