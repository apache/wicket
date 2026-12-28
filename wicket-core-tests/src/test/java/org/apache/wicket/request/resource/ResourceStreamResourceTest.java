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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;

import jakarta.servlet.http.HttpServletResponse;

import org.apache.wicket.Application;
import org.apache.wicket.ThreadContext;
import org.apache.wicket.WicketRuntimeException;
import org.apache.wicket.protocol.http.mock.MockHttpServletRequest;
import org.apache.wicket.protocol.http.mock.MockHttpServletResponse;
import org.apache.wicket.protocol.http.servlet.ResponseIOException;
import org.apache.wicket.protocol.http.servlet.ServletWebRequest;
import org.apache.wicket.protocol.http.servlet.ServletWebResponse;
import org.apache.wicket.request.Response;
import org.apache.wicket.request.resource.AbstractResource.ContentRangeType;
import org.apache.wicket.request.resource.AbstractResource.ResourceResponse;
import org.apache.wicket.request.resource.IResource.Attributes;
import org.apache.wicket.response.ByteArrayResponse;
import org.apache.wicket.util.lang.Bytes;
import org.apache.wicket.util.resource.AbstractResourceStream;
import org.apache.wicket.util.resource.AbstractResourceStreamWriter;
import org.apache.wicket.util.resource.IResourceStream;
import org.apache.wicket.util.resource.ResourceStreamNotFoundException;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.Test;

/**
 * Tests for {@link ResourceStreamResource}, focusing on {@link IResourceStream} lifecycle and
 * cleanup across normal, error, and bodyless paths.
 */
class ResourceStreamResourceTest extends WicketTestCase
{
	private static final Instant LAST_MODIFIED = Instant.ofEpochSecond(1_700_000_000L);

	@Test
	void resourceStreamWriterClosesStreamOnceAfterNormalWrite()
	{
		AtomicInteger closeCountWhileWriting = new AtomicInteger(-1);
		TrackingWriterStream writer = new TrackingWriterStream("hello writer", null, null)
		{
			private static final long serialVersionUID = 1L;

			@Override
			public void write(OutputStream output) throws IOException
			{
				closeCountWhileWriting.set(closeCount);
				super.write(output);
			}
		};
		ResourceStreamResource resource = new ResourceStreamResource(writer)
			.setFileName("sample.txt")
			.setCacheDuration(Duration.ofMinutes(5))
			.setContentDisposition(ContentDisposition.ATTACHMENT)
			.setTextEncoding("UTF-8");

		MockHttpServletResponse response = respond(resource, null, null);

		assertEquals(HttpServletResponse.SC_OK, response.getStatus());
		assertEquals("hello writer", response.getDocument());
		assertEquals(0, closeCountWhileWriting.get());
		assertEquals(1, writer.closeCount);
	}

	@Test
	void resourceStreamWriterClosesStreamWhenWriteThrowsIOException()
	{
		IOException writeFailure = new IOException("write failed");
		TrackingWriterStream writer = new TrackingWriterStream(null, writeFailure, null);

		WicketRuntimeException thrown = assertThrows(WicketRuntimeException.class,
			() -> respond(new ResourceStreamResource(writer), null, null));

		assertSame(writeFailure, thrown.getCause());
		assertEquals(0, writeFailure.getSuppressed().length);
		assertEquals(1, writer.closeCount);
	}

	@Test
	void resourceStreamWriterClosesStreamWhenWriteThrowsRuntimeException()
	{
		IllegalStateException writeFailure = new IllegalStateException("write boom");
		TrackingWriterStream writer = new TrackingWriterStream(null, writeFailure, null);

		IllegalStateException thrown = assertThrows(IllegalStateException.class,
			() -> respond(new ResourceStreamResource(writer), null, null));

		assertSame(writeFailure, thrown);
		assertEquals(0, thrown.getSuppressed().length);
		assertEquals(1, writer.closeCount);
	}

	@Test
	void resourceStreamWriterClosesStreamWhenWriteThrowsError()
	{
		AssertionError writeFailure = new AssertionError("write error");
		TrackingWriterStream writer = new TrackingWriterStream(null, writeFailure, null);

		AssertionError thrown = assertThrows(AssertionError.class,
			() -> respond(new ResourceStreamResource(writer), null, null));

		assertSame(writeFailure, thrown);
		assertEquals(0, thrown.getSuppressed().length);
		assertEquals(1, writer.closeCount);
	}

	@Test
	void resourceStreamWriterClosesStreamWhenGetOutputStreamThrows()
	{
		ResponseIOException outputFailure = new ResponseIOException(
			new IOException("client disconnected"));
		TrackingWriterStream writer = new TrackingWriterStream("ignored", null, null);
		Response failingResponse = new ByteArrayResponse()
		{
			@Override
			public OutputStream getOutputStream()
			{
				throw outputFailure;
			}
		};

		ResponseIOException thrown = assertThrows(ResponseIOException.class,
			() -> new ResourceStreamResource(writer)
				.respond(new Attributes(tester.getRequestCycle().getRequest(), failingResponse)));

		assertSame(outputFailure, thrown);
		assertEquals(0, thrown.getSuppressed().length);
		assertEquals(1, writer.closeCount);
	}

	@Test
	void resourceStreamWriterSuppressesIOExceptionFromCloseWhenWriteFails()
	{
		IOException writeFailure = new IOException("write failed");
		IOException closeFailure = new IOException("close failed");
		TrackingWriterStream writer = new TrackingWriterStream(null, writeFailure, closeFailure);

		WicketRuntimeException thrown = assertThrows(WicketRuntimeException.class,
			() -> respond(new ResourceStreamResource(writer), null, null));

		assertSame(writeFailure, thrown.getCause());
		assertEquals(1, writeFailure.getSuppressed().length);
		assertSame(closeFailure, writeFailure.getSuppressed()[0]);
		assertEquals(1, writer.closeCount);
	}

	@Test
	void resourceStreamWriterSuppressesRuntimeExceptionFromCloseWhenWriteFails()
	{
		IOException writeFailure = new IOException("write failed");
		IllegalStateException closeFailure = new IllegalStateException("close failed");
		TrackingWriterStream writer = new TrackingWriterStream(null, writeFailure, closeFailure);

		WicketRuntimeException thrown = assertThrows(WicketRuntimeException.class,
			() -> respond(new ResourceStreamResource(writer), null, null));

		assertSame(writeFailure, thrown.getCause());
		assertEquals(1, writeFailure.getSuppressed().length);
		assertSame(closeFailure, writeFailure.getSuppressed()[0]);
		assertEquals(1, writer.closeCount);
	}

	@Test
	void resourceStreamWriterDoesNotSelfSuppressSameIOExceptionOnWriteAndClose()
	{
		IOException shared = new IOException("shared io failure");
		TrackingWriterStream writer = new TrackingWriterStream(null, shared, shared);

		WicketRuntimeException thrown = assertThrows(WicketRuntimeException.class,
			() -> respond(new ResourceStreamResource(writer), null, null));

		assertSame(shared, thrown.getCause());
		assertEquals(0, shared.getSuppressed().length);
		assertEquals(1, writer.closeCount);
	}

	@Test
	void resourceStreamWriterDoesNotSelfSuppressSameRuntimeExceptionOnWriteAndClose()
	{
		IllegalStateException shared = new IllegalStateException("shared runtime failure");
		TrackingWriterStream writer = new TrackingWriterStream(null, shared, shared);

		IllegalStateException thrown = assertThrows(IllegalStateException.class,
			() -> respond(new ResourceStreamResource(writer), null, null));

		assertSame(shared, thrown);
		assertEquals(0, shared.getSuppressed().length);
		assertEquals(1, writer.closeCount);
	}

	@Test
	void resourceStreamWriterIgnoresIOExceptionFromCloseAfterSuccessfulWrite()
	{
		TrackingWriterStream writer = new TrackingWriterStream("written ok", null,
			new IOException("close failed"));

		MockHttpServletResponse response = respond(new ResourceStreamResource(writer), null, null);

		assertEquals(HttpServletResponse.SC_OK, response.getStatus());
		assertEquals("written ok", response.getDocument());
		assertEquals(1, writer.closeCount);
	}

	@Test
	void resourceStreamWriterPropagatesRuntimeExceptionFromCloseAfterSuccessfulWrite()
	{
		IllegalStateException closeFailure = new IllegalStateException("close failed");
		TrackingWriterStream writer = new TrackingWriterStream("written ok", null, closeFailure);

		IllegalStateException thrown = assertThrows(IllegalStateException.class,
			() -> respond(new ResourceStreamResource(writer), null, null));

		assertSame(closeFailure, thrown);
		assertEquals(1, writer.closeCount);
	}

	@Test
	void inputStreamResourceStreamsContentAndClosesOnceAfterWrite()
	{
		AtomicInteger closeCountWhileReading = new AtomicInteger(-1);
		TrackingInputResourceStream stream = new TrackingInputResourceStream("hello stream", null,
			null)
		{
			private static final long serialVersionUID = 1L;

			@Override
			public InputStream getInputStream()
			{
				return new ByteArrayInputStream("hello stream".getBytes(StandardCharsets.US_ASCII))
				{
					@Override
					public int read(byte[] b, int off, int len)
					{
						closeCountWhileReading.compareAndSet(-1, closeCount);
						return super.read(b, off, len);
					}
				};
			}
		};

		ResourceStreamResource resource = new ResourceStreamResource(stream);
		MockHttpServletResponse response = respond(resource, null, null);

		assertEquals(HttpServletResponse.SC_OK, response.getStatus());
		assertEquals("hello stream", response.getDocument());
		assertEquals(0, closeCountWhileReading.get());
		assertEquals(1, stream.closeCount);
	}

	@Test
	void inputStreamResourceSuppressesRuntimeExceptionFromCloseWhenReadFails()
	{
		IOException readFailure = new IOException("read failed");
		IllegalStateException closeFailure = new IllegalStateException("close failed");
		TrackingInputResourceStream stream = new TrackingInputResourceStream(null, readFailure,
			closeFailure);

		WicketRuntimeException thrown = assertThrows(WicketRuntimeException.class,
			() -> respond(new ResourceStreamResource(stream), null, null));

		assertSame(readFailure, thrown.getCause());
		assertEquals(1, readFailure.getSuppressed().length);
		assertSame(closeFailure, readFailure.getSuppressed()[0]);
		assertEquals(1, stream.closeCount);
	}

	@Test
	void inputStreamResourceSuppressesIOExceptionFromCloseWhenReadFails()
	{
		IOException readFailure = new IOException("read failed");
		IOException closeFailure = new IOException("close failed");
		TrackingInputResourceStream stream = new TrackingInputResourceStream(null, readFailure,
			closeFailure);

		WicketRuntimeException thrown = assertThrows(WicketRuntimeException.class,
			() -> respond(new ResourceStreamResource(stream), null, null));

		assertSame(readFailure, thrown.getCause());
		assertEquals(1, readFailure.getSuppressed().length);
		assertSame(closeFailure, readFailure.getSuppressed()[0]);
		assertEquals(1, stream.closeCount);
	}

	@Test
	void nullResourceStreamThrowsIllegalStateException()
	{
		ResourceStreamResource resource = new ResourceStreamResource();

		assertThrows(IllegalStateException.class, () -> respond(resource, null, null));
	}

	@Test
	void missingInputStreamReturns404AndClosesOnceWithoutReadingMetadata()
	{
		AtomicInteger metadataReads = new AtomicInteger();
		AtomicInteger closeCount = new AtomicInteger();
		IResourceStream missing = new AbstractResourceStream()
		{
			private static final long serialVersionUID = 1L;

			@Override
			public InputStream getInputStream() throws ResourceStreamNotFoundException
			{
				throw new ResourceStreamNotFoundException("missing");
			}

			@Override
			public Bytes length()
			{
				metadataReads.incrementAndGet();
				throw new IllegalStateException("length must not be read after 404");
			}

			@Override
			public String getContentType()
			{
				metadataReads.incrementAndGet();
				throw new IllegalStateException("contentType must not be read after 404");
			}

			@Override
			public void close()
			{
				closeCount.incrementAndGet();
			}
		};

		MockHttpServletResponse response = respond(new ResourceStreamResource(missing), null, null);

		assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
		assertEquals(0, metadataReads.get());
		assertEquals(1, closeCount.get());
	}

	@Test
	void setupFailureAfterGetInputStreamClosesStreamOnceAndSuppressesCloseFailure()
	{
		IllegalStateException lengthFailure = new IllegalStateException("length failed");
		IllegalStateException closeFailure = new IllegalStateException("close failed");
		AtomicInteger closeCount = new AtomicInteger();
		IResourceStream stream = new AbstractResourceStream()
		{
			private static final long serialVersionUID = 1L;

			@Override
			public InputStream getInputStream()
			{
				return new ByteArrayInputStream("abc".getBytes(StandardCharsets.US_ASCII));
			}

			@Override
			public Bytes length()
			{
				throw lengthFailure;
			}

			@Override
			public void close()
			{
				closeCount.incrementAndGet();
				throw closeFailure;
			}
		};

		IllegalStateException thrown = assertThrows(IllegalStateException.class,
			() -> respond(new ResourceStreamResource(stream), null, null));

		assertSame(lengthFailure, thrown);
		assertEquals(1, thrown.getSuppressed().length);
		assertSame(closeFailure, thrown.getSuppressed()[0]);
		assertEquals(1, closeCount.get());
	}

	@Test
	void setupFailureInLastModifiedClosesStreamOnce()
	{
		IllegalStateException mtimeFailure = new IllegalStateException("mtime failed");
		TrackingWriterStream writer = new TrackingWriterStream("ignored", null, null)
		{
			private static final long serialVersionUID = 1L;

			@Override
			public Instant lastModifiedTime()
			{
				throw mtimeFailure;
			}
		};

		IllegalStateException thrown = assertThrows(IllegalStateException.class,
			() -> respond(new ResourceStreamResource(writer), null, null));

		assertSame(mtimeFailure, thrown);
		assertEquals(1, writer.closeCount);
	}

	@Test
	void notModifiedClosesInputResourceStreamOnce()
	{
		AtomicInteger getInputStreamCalls = new AtomicInteger();
		TrackingInputResourceStream stream = new TrackingInputResourceStream("cached", null, null)
		{
			private static final long serialVersionUID = 1L;

			@Override
			public Instant lastModifiedTime()
			{
				return LAST_MODIFIED;
			}

			@Override
			public InputStream getInputStream() throws ResourceStreamNotFoundException
			{
				getInputStreamCalls.incrementAndGet();
				return super.getInputStream();
			}
		};

		MockHttpServletResponse response = respond(new ResourceStreamResource(stream),
			LAST_MODIFIED.plusSeconds(86_400), null);

		assertEquals(HttpServletResponse.SC_NOT_MODIFIED, response.getStatus());
		assertEquals("", response.getDocument());
		assertEquals(0, getInputStreamCalls.get());
		assertEquals(1, stream.closeCount);
	}

	@Test
	void notModifiedIsAnsweredWhenCloseFails()
	{
		TrackingInputResourceStream stream = new TrackingInputResourceStream("cached", null,
			new NullPointerException("never opened"))
		{
			private static final long serialVersionUID = 1L;

			@Override
			public Instant lastModifiedTime()
			{
				return LAST_MODIFIED;
			}
		};

		MockHttpServletResponse response = respond(new ResourceStreamResource(stream),
			LAST_MODIFIED.plusSeconds(86_400), null);

		assertEquals(HttpServletResponse.SC_NOT_MODIFIED, response.getStatus());
		assertEquals(1, stream.closeCount);
	}

	@Test
	void notModifiedClosesResourceStreamWriterOnce()
	{
		AtomicInteger writeCalls = new AtomicInteger();
		TrackingWriterStream writer = new TrackingWriterStream("cached", null, null)
		{
			private static final long serialVersionUID = 1L;

			@Override
			public Instant lastModifiedTime()
			{
				return LAST_MODIFIED;
			}

			@Override
			public void write(OutputStream output) throws IOException
			{
				writeCalls.incrementAndGet();
				super.write(output);
			}
		};

		MockHttpServletResponse response = respond(new ResourceStreamResource(writer),
			LAST_MODIFIED.plusSeconds(86_400), null);

		assertEquals(HttpServletResponse.SC_NOT_MODIFIED, response.getStatus());
		assertEquals("", response.getDocument());
		assertEquals(0, writeCalls.get());
		assertEquals(1, writer.closeCount);
	}

	@Test
	void bodylessStatusInSubclassDiscardsCallbackAndClosesStreamOnce()
	{
		TrackingWriterStream writer = new TrackingWriterStream("ignored", null, null);
		ResourceStreamResource writerResource = new ResourceStreamResource(writer)
		{
			private static final long serialVersionUID = 1L;

			@Override
			protected ResourceResponse newResourceResponse(Attributes attributes)
			{
				ResourceResponse data = super.newResourceResponse(attributes);
				data.setStatusCode(HttpServletResponse.SC_NO_CONTENT);
				return data;
			}
		};

		MockHttpServletResponse writerResponse = respond(writerResource, null, null);

		assertEquals(HttpServletResponse.SC_NO_CONTENT, writerResponse.getStatus());
		assertEquals("", writerResponse.getDocument());
		assertEquals(1, writer.closeCount);

		TrackingInputResourceStream stream = new TrackingInputResourceStream("ignored", null, null);
		ResourceStreamResource streamResource = new ResourceStreamResource(stream)
		{
			private static final long serialVersionUID = 1L;

			@Override
			protected ResourceResponse newResourceResponse(Attributes attributes)
			{
				ResourceResponse data = super.newResourceResponse(attributes);
				data.setStatusCode(HttpServletResponse.SC_NO_CONTENT);
				return data;
			}
		};

		MockHttpServletResponse streamResponse = respond(streamResource, null, null);

		assertEquals(HttpServletResponse.SC_NO_CONTENT, streamResponse.getStatus());
		assertEquals("", streamResponse.getDocument());
		assertEquals(1, stream.closeCount);
	}

	@Test
	void unsatisfiableRangeInSubclassDiscardsCallbackAndClosesStreamOnce()
	{
		TrackingInputResourceStream stream = new TrackingInputResourceStream("0123456789", null,
			null);
		ResourceStreamResource resource = new ResourceStreamResource(stream)
		{
			private static final long serialVersionUID = 1L;

			@Override
			protected ResourceResponse newResourceResponse(Attributes attributes)
			{
				ResourceResponse data = super.newResourceResponse(attributes);
				data.setAcceptRange(ContentRangeType.BYTES);
				return data;
			}
		};

		MockHttpServletResponse response = respond(resource, null, "bytes=100-");

		assertEquals(HttpServletResponse.SC_REQUESTED_RANGE_NOT_SATISFIABLE, response.getStatus());
		assertEquals("", response.getDocument());
		assertEquals(1, stream.closeCount);
	}

	@Test
	void bodylessStatusIsAnsweredWhenCloseFails()
	{
		TrackingWriterStream writer = new TrackingWriterStream("ignored", null,
			new IllegalStateException("close failed"));
		ResourceStreamResource resource = new ResourceStreamResource(writer)
		{
			private static final long serialVersionUID = 1L;

			@Override
			protected ResourceResponse newResourceResponse(Attributes attributes)
			{
				ResourceResponse data = super.newResourceResponse(attributes);
				data.setStatusCode(HttpServletResponse.SC_NO_CONTENT);
				return data;
			}
		};

		MockHttpServletResponse response = respond(resource, null, null);

		assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
		assertEquals(1, writer.closeCount);
	}

	@Test
	void headerFailureDiscardsCallbackAndClosesStreamOnce()
	{
		TrackingInputResourceStream stream = new TrackingInputResourceStream("content", null, null);
		ResourceStreamResource resource = new ResourceStreamResource(stream)
		{
			private static final long serialVersionUID = 1L;

			@Override
			protected ResourceResponse newResourceResponse(Attributes attributes)
			{
				ResourceResponse data = super.newResourceResponse(attributes);
				data.getHeaders().addHeader("server", "forbidden");
				return data;
			}
		};

		assertThrows(IllegalArgumentException.class, () -> respond(resource, null, null));
		assertEquals(1, stream.closeCount);
	}

	@Test
	void headerFailureSuppressesRuntimeExceptionFromDiscard()
	{
		IllegalStateException closeFailure = new IllegalStateException("close failed");
		TrackingInputResourceStream stream = new TrackingInputResourceStream("content", null,
			closeFailure);
		ResourceStreamResource resource = new ResourceStreamResource(stream)
		{
			private static final long serialVersionUID = 1L;

			@Override
			protected ResourceResponse newResourceResponse(Attributes attributes)
			{
				ResourceResponse data = super.newResourceResponse(attributes);
				data.getHeaders().addHeader("server", "forbidden");
				return data;
			}
		};

		IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
			() -> respond(resource, null, null));

		assertEquals(1, thrown.getSuppressed().length);
		assertSame(closeFailure, thrown.getSuppressed()[0]);
		assertEquals(1, stream.closeCount);
	}

	@Test
	void headerFailureDoesNotSelfSuppressSameExceptionFromDiscard()
	{
		IllegalStateException shared = new IllegalStateException("shared failure");
		TrackingInputResourceStream stream = new TrackingInputResourceStream("content", null,
			shared);
		ResourceStreamResource resource = new ResourceStreamResource(stream)
		{
			private static final long serialVersionUID = 1L;

			@Override
			protected void setResponseHeaders(ResourceResponse resourceResponse,
				Attributes attributes)
			{
				throw shared;
			}
		};

		IllegalStateException thrown = assertThrows(IllegalStateException.class,
			() -> respond(resource, null, null));

		assertSame(shared, thrown);
		assertEquals(0, thrown.getSuppressed().length);
		assertEquals(1, stream.closeCount);
	}

	@Test
	void contentTypeFallbackWorksWithAndWithoutApplication()
	{
		TrackingWriterStream withMime = new TrackingWriterStream("data", null, null)
		{
			private static final long serialVersionUID = 1L;

			@Override
			public String getContentType()
			{
				return "text/plain";
			}

			@Override
			public Bytes length()
			{
				return Bytes.bytes(4);
			}
		};
		MockHttpServletResponse mimeResponse = respond(new ResourceStreamResource(withMime), null,
			null);
		assertEquals("text/plain", mimeResponse.getContentType());
		assertEquals("4", mimeResponse.getHeader("Content-Length"));
		assertEquals(1, withMime.closeCount);

		TrackingWriterStream withoutAppStream = new TrackingWriterStream("data", null, null)
		{
			private static final long serialVersionUID = 1L;

			@Override
			public Instant lastModifiedTime()
			{
				return null;
			}
		};
		ResourceStreamResource withoutAppResource = new ResourceStreamResource(withoutAppStream)
			.setFileName("sample.txt");

		ServletWebRequest request = (ServletWebRequest)tester.getRequestCycle().getRequest();
		MockHttpServletRequest httpRequest = (MockHttpServletRequest)request.getContainerRequest();
		MockHttpServletResponse httpResponse = new MockHttpServletResponse(httpRequest);
		Attributes attributes = new Attributes(request,
			new ServletWebResponse(request, httpResponse));
		ResourceResponse captured;
		Application previousApp = Application.get();
		ThreadContext.setApplication(null);
		try
		{
			captured = withoutAppResource.newResourceResponse(attributes);
		}
		finally
		{
			ThreadContext.setApplication(previousApp);
		}

		assertNull(captured.getLastModified());
		assertNull(withoutAppResource.getCacheDuration());
		try
		{
			captured.getWriteCallback().writeData(attributes);
		}
		catch (IOException e)
		{
			throw new AssertionError(e);
		}
		assertEquals("data", httpResponse.getDocument());
		assertEquals(1, withoutAppStream.closeCount);
	}

	private MockHttpServletResponse respond(ResourceStreamResource resource,
		Instant ifModifiedSince, String range)
	{
		ServletWebRequest request = (ServletWebRequest)tester.getRequestCycle().getRequest();
		MockHttpServletRequest httpRequest = (MockHttpServletRequest)request.getContainerRequest();
		httpRequest.setHeader("range", range);
		if (ifModifiedSince != null)
		{
			httpRequest.addDateHeader("If-Modified-Since", ifModifiedSince.toEpochMilli());
		}
		MockHttpServletResponse httpResponse = new MockHttpServletResponse(httpRequest);
		resource.respond(new Attributes(request, new ServletWebResponse(request, httpResponse)));
		return httpResponse;
	}

	private static class TrackingWriterStream extends AbstractResourceStreamWriter
	{
		private static final long serialVersionUID = 1L;

		private final String content;
		private final Throwable writeFailure;
		private final Throwable closeFailure;
		protected int closeCount;

		private TrackingWriterStream(String content, Throwable writeFailure, Throwable closeFailure)
		{
			this.content = content;
			this.writeFailure = writeFailure;
			this.closeFailure = closeFailure;
		}

		@Override
		public void write(OutputStream output) throws IOException
		{
			if (writeFailure != null)
			{
				rethrow(writeFailure);
			}
			output.write(content.getBytes(StandardCharsets.US_ASCII));
		}

		@Override
		public void close() throws IOException
		{
			closeCount++;
			if (closeFailure != null)
			{
				rethrow(closeFailure);
			}
		}
	}

	private static class TrackingInputResourceStream extends AbstractResourceStream
	{
		private static final long serialVersionUID = 1L;

		private final String content;
		private final Throwable readFailure;
		private final Throwable closeFailure;
		protected int closeCount;

		private TrackingInputResourceStream(String content, Throwable readFailure,
			Throwable closeFailure)
		{
			this.content = content;
			this.readFailure = readFailure;
			this.closeFailure = closeFailure;
		}

		@Override
		public InputStream getInputStream() throws ResourceStreamNotFoundException
		{
			if (readFailure != null)
			{
				return new InputStream()
				{
					@Override
					public int read() throws IOException
					{
						rethrow(readFailure);
						return -1;
					}

					@Override
					public int read(byte[] b, int off, int len) throws IOException
					{
						rethrow(readFailure);
						return -1;
					}
				};
			}
			return new ByteArrayInputStream(content.getBytes(StandardCharsets.US_ASCII));
		}

		@Override
		public Bytes length()
		{
			return content != null ? Bytes.bytes(content.length()) : null;
		}

		@Override
		public void close() throws IOException
		{
			closeCount++;
			if (closeFailure != null)
			{
				rethrow(closeFailure);
			}
		}
	}

	private static void rethrow(Throwable failure) throws IOException
	{
		if (failure instanceof IOException iox)
		{
			throw iox;
		}
		if (failure instanceof RuntimeException rx)
		{
			throw rx;
		}
		if (failure instanceof Error err)
		{
			throw err;
		}
		throw new AssertionError(failure);
	}
}
