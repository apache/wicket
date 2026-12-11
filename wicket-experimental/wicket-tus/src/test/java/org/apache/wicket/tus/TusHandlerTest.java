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
package org.apache.wicket.tus;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The tus protocol and the registry of the uploads, on their own: no web framework, no servlet.
 */
class TusHandlerTest
{
	private static final String PATH = "/app/resumable-uploads";

	private static final String SESSION = "session-1";

	@TempDir
	Path folder;

	private final Map<String, byte[]> stored = new ConcurrentHashMap<>();

	private MutableClock clock;

	private UploadRegistry registry;

	private TusHandler handler;

	private String query;

	private TusAnswer answer;

	@BeforeEach
	void createTheRegistry()
	{
		clock = new MutableClock(Instant.parse("2026-11-24T10:00:00Z"));
		registry = new UploadRegistry(folder.resolve("parts"), (upload, uploadFieldId) -> {
			try
			{
				stored.put(uploadFieldId + "/" + upload.getClientFileName(),
					Files.readAllBytes(upload.getFile()));
			}
			catch (IOException e)
			{
				throw new IllegalStateException(e);
			}
			return upload.getClientFileName();
		}).setMaxFileSize(100).setMaxChunkSize(40).setClock(clock);
		handler = new TusHandler(registry);
		query = registry.newQuery("field", null, 100, SESSION);
	}

	private int send(String method, String uploadId, Map<String, String> headers, byte[] body)
	{
		Map<String, String> all = new HashMap<>(headers);
		all.putIfAbsent("Tus-Resumable", TusHandler.VERSION);
		answer = handler.answer(new Request(method, all, query, body), uploadId, SESSION, SESSION);
		return answer.getStatus();
	}

	private String create(long length, String name)
	{
		String metadata = "filename " +
			Base64.getEncoder().encodeToString(name.getBytes(StandardCharsets.UTF_8));
		assertEquals(201, send("POST", null, Map.of("Upload-Length", String.valueOf(length),
			"Upload-Metadata", metadata), null));
		String location = answer.getHeader("Location");
		assertTrue(location.startsWith("resumable-uploads/"), location);
		return location.substring(location.indexOf('/') + 1);
	}

	private int patch(String id, long offset, byte[] bytes)
	{
		return send("PATCH", id, Map.of("Upload-Offset", String.valueOf(offset), "Content-Type",
			TusHandler.CHUNK_TYPE), bytes);
	}

	private ResumableUpload find(String id)
	{
		return registry.find(id, SESSION);
	}

	private static byte[] bytes(int length, int from)
	{
		byte[] bytes = new byte[length];
		for (int index = 0; index < length; index++)
		{
			bytes[index] = (byte)(from + index);
		}
		return bytes;
	}

	@Test
	void sendsAFileInChunksToTheReceiver()
	{
		String id = create(50, "a.txt");
		assertEquals("0", answer.getHeader("Upload-Offset"));
		assertEquals("1.0.0", answer.getHeader("Tus-Resumable"));
		assertEquals(204, patch(id, 0, bytes(40, 0)));
		assertEquals("40", answer.getHeader("Upload-Offset"));
		assertEquals(204, patch(id, 40, bytes(10, 40)));
		assertEquals("a.txt", answer.getHeader(TusHandler.FILE_NAME_HEADER));
		assertArrayEquals(bytes(50, 0), stored.get("field/a.txt"));
		assertEquals(200, send("HEAD", id, Map.of(), null));
		assertEquals("a.txt", answer.getHeader(TusHandler.FILE_NAME_HEADER));
		assertEquals(0, registry.getHeldBytes());
		assertEquals(204, send("DELETE", id, Map.of(), null));
		assertNull(find(id));
	}

	@Test
	void refusesRequestsItCannotTake()
	{
		assertEquals(204, send("OPTIONS", null, Map.of(), null));
		assertEquals("100", answer.getHeader("Tus-Max-Size"));
		assertEquals(412, send("POST", null, Map.of("Tus-Resumable", "0.2.2"), null));
		query = registry.newQuery("field", null, 100, "another owner");
		assertEquals(403, send("POST", null, Map.of("Upload-Length", "10"), null));
		assertEquals(TusHandler.GRANT_REFUSED, answer.getHeader(TusHandler.ERROR_HEADER));
		query = registry.newQuery("field", null, 100, SESSION);
		assertEquals(413, send("POST", null, Map.of("Upload-Length", "101"), null));
		assertEquals(TusHandler.UPLOAD_TOO_LARGE, answer.getHeader(TusHandler.ERROR_HEADER));
		assertEquals(405, send("PATCH", null, Map.of(), null));
	}

	@Test
	void readsTheHeadersOfTus()
	{
		assertEquals(Map.of(), TusHandler.metadataOf(null, 4096));
		assertEquals(Map.of("a", "", "b", "ü"), TusHandler.metadataOf("a,b w7w=", 4096));
		assertNull(TusHandler.metadataOf("a x y", 4096));
		assertNull(TusHandler.metadataOf("a,a", 4096));
		assertNull(TusHandler.metadataOf("x".repeat(5000), 4096));
		assertNull(TusHandler.metadataOf("a,b w7w=", 7), "too long");
		assertEquals(12, TusHandler.number("12"));
		assertEquals(-1, TusHandler.number("+12"));
		assertEquals(-1, TusHandler.number("9999999999999999999"));
		assertEquals(-1, TusHandler.number(""));
		assertEquals("upload", ResumableUpload.clientFileNameOf(".."));
		assertEquals("b.txt", ResumableUpload.clientFileNameOf("a\\b.txt"));
		assertEquals("ab.txt", ResumableUpload.clientFileNameOf("a\u0000b.txt"));
		assertEquals(255, ResumableUpload.clientFileNameOf("x".repeat(300)).length());
	}

	@Test
	void waitsForAnotherRequestWritingTheUploadAsLongAsItIsTold() throws Exception
	{
		String id = create(10, "a.txt");
		Writer writer = new Writer(find(id));
		registry.setLockTimeout(Duration.ofMillis(10));
		try
		{
			assertEquals(423, patch(id, 0, bytes(4, 0)));
		}
		finally
		{
			writer.done();
		}
		assertEquals(204, patch(id, 0, bytes(4, 0)));
	}

	@Test
	void tellsTheClientToAskAgainWhileTheFileIsStored()
	{
		String id = create(10, "a.txt");
		find(id).setOffset(10, clock.instant());
		assertEquals(423, send("HEAD", id, Map.of(), null), "complete, not yet stored");
		assertNull(answer.getHeader("Upload-Offset"));
	}

	@Test
	void looksForExpiredUploadsAsOftenAsItIsTold()
	{
		String id = create(10, "a.txt");
		registry.setExpiryCheckInterval(Duration.ofHours(1));
		registry.deleteExpired();
		clock.add(Duration.ofMinutes(31));
		registry.deleteExpired(false);
		assertNotNull(find(id), "looked less than an hour ago");
		registry.setExpiryCheckInterval(Duration.ZERO);
		registry.deleteExpired(false);
		assertNull(find(id));
	}

	@Test
	void deletesTheUploadsOfAnEndedSessionOnceTheRequestWritingThemIsDone() throws Exception
	{
		EventsTracker tracker = new EventsTracker();
		registry.setUploadsTracker(tracker);
		String id = create(10, "a.txt");
		assertEquals(204, patch(id, 0, bytes(4, 0)));
		ResumableUpload upload = find(id);
		Writer writer = new Writer(upload);
		try
		{
			registry.endSession(SESSION);
			assertNotNull(find(id), "not under the request writing it");
			assertTrue(Files.exists(upload.getFile()));
			assertEquals(List.of(), tracker.events);
		}
		finally
		{
			writer.done();
		}
		registry.endIfEnding(upload);
		assertNull(find(id), "once the request is done");
		assertFalse(Files.exists(upload.getFile()));
		assertEquals(List.of("deleted a.txt"), tracker.events);
		assertEquals(0, registry.getHeldBytes());

		String other = create(10, "b.txt");
		ResumableUpload stopping = find(other);
		writer = new Writer(stopping);
		try
		{
			registry.destroy();
			assertTrue(Files.exists(stopping.getFile()), "not under the request writing it");
		}
		finally
		{
			writer.done();
		}
		registry.endIfEnding(stopping);
		assertFalse(Files.exists(stopping.getFile()));
		assertEquals(List.of("deleted a.txt", "destroyed"), tracker.events,
			"the tracker hears nothing once destroyed");
	}

	@Test
	void keepsTheUploadsOfAnotherOwnerBeyondTheSession()
	{
		assertEquals(201, handler.answer(new Request("POST", Map.of("Tus-Resumable", "1.0.0",
			"Upload-Length", "10"), registry.newQuery("field", null, 100, "user-1"), null), null,
			"user-1", SESSION).getStatus());
		registry.endSession(SESSION);
		assertEquals(1, registry.getUploads(null, "user-1").size());
	}

	@Test
	void sweepsAnUploadThatEndedWhileARequestWroteIt() throws Exception
	{
		String id = create(10, "a.txt");
		assertEquals(204, patch(id, 0, bytes(4, 0)));
		Writer writer = new Writer(find(id));
		try
		{
			registry.endSession(SESSION);
		}
		finally
		{
			writer.done();
		}
		assertNotNull(find(id));
		registry.deleteExpired();
		assertNull(find(id), "though it did not expire");
	}

	@Test
	void tellsTheTrackerNothingOnceItIsBeingDestroyed() throws Exception
	{
		String id = create(10, "a.txt");
		ResumableUpload upload = find(id);
		Writer writer = new Writer(upload);
		EventsTracker tracker = new EventsTracker()
		{
			private static final long serialVersionUID = 1L;

			@Override
			public void destroy()
			{
				events.add("destroying");
				// the request writing the upload is done as the tracker is being destroyed
				writer.doneNow();
				registry.endIfEnding(upload);
				events.add("destroyed");
			}
		};
		registry.setUploadsTracker(tracker);
		registry.destroy();
		assertNull(find(id), "deleted once the request is done");
		assertEquals(List.of("destroying", "destroyed"), tracker.events);
	}

	@Test
	void destroysTheTrackerOnceTheRequestsTellingItSomethingAreDone() throws Exception
	{
		String id = create(10, "a.txt");
		ResumableUpload upload = find(id);
		CountDownLatch telling = new CountDownLatch(1);
		CountDownLatch told = new CountDownLatch(1);
		EventsTracker tracker = new EventsTracker()
		{
			private static final long serialVersionUID = 1L;

			@Override
			public void onProgress(String context, TrackedUpload tracked)
			{
				telling.countDown();
				awaitQuietly(told);
				events.add("progress");
			}
		};
		registry.setUploadsTracker(tracker);
		Thread request = new Thread(() -> registry.track(upload, IUploadsTracker::onProgress));
		request.start();
		telling.await();
		Thread stopping = new Thread(registry::destroy);
		stopping.start();
		waitUntil(() -> stopping.getState() == Thread.State.WAITING || !stopping.isAlive());
		assertEquals(List.of("deleted a.txt"), tracker.events,
			"not destroyed while a request tells it something");
		told.countDown();
		request.join();
		stopping.join();
		assertEquals(List.of("deleted a.txt", "progress", "destroyed"), tracker.events);
	}

	@Test
	void tellsTheTrackerOfANewUploadBeforeItsSessionEndsIt()
	{
		EventsTracker tracker = new EventsTracker()
		{
			private static final long serialVersionUID = 1L;

			@Override
			public void onCreated(String context, TrackedUpload upload)
			{
				// the session ends, in another request, as the tracker hears of the upload
				Thread ending = new Thread(() -> registry.endSession(SESSION));
				ending.start();
				joinQuietly(ending);
				events.add("created " + upload.clientFileName());
			}
		};
		registry.setUploadsTracker(tracker);
		String id = create(10, "a.txt");
		assertNull(find(id), "deleted with its session");
		assertEquals(List.of("created a.txt", "deleted a.txt"), tracker.events);
	}

	private static void awaitQuietly(CountDownLatch latch)
	{
		try
		{
			latch.await();
		}
		catch (InterruptedException e)
		{
			Thread.currentThread().interrupt();
		}
	}

	private static void joinQuietly(Thread thread)
	{
		try
		{
			thread.join();
		}
		catch (InterruptedException e)
		{
			Thread.currentThread().interrupt();
		}
	}

	/**
	 * Waits, for ten seconds at most, until a condition holds.
	 */
	private static void waitUntil(BooleanSupplier condition) throws InterruptedException
	{
		long end = System.nanoTime() + Duration.ofSeconds(10).toNanos();
		while (!condition.getAsBoolean())
		{
			assertTrue(System.nanoTime() < end, "timed out");
			Thread.sleep(10);
		}
	}

	/** A request of tus, its query parsed. */
	private static final class Request implements TusRequest
	{
		private final String method;

		private final Map<String, String> headers;

		private final Map<String, String> parameters = new LinkedHashMap<>();

		private final byte[] body;

		Request(String method, Map<String, String> headers, String query, byte[] body)
		{
			this.method = method;
			this.headers = headers;
			this.body = body;
			for (String pair : query.split("&"))
			{
				int equals = pair.indexOf('=');
				parameters.put(pair.substring(0, equals),
					URLDecoder.decode(pair.substring(equals + 1), StandardCharsets.UTF_8));
			}
		}

		@Override
		public String getMethod()
		{
			return method;
		}

		@Override
		public String getHeader(String name)
		{
			return headers.get(name);
		}

		@Override
		public String getQueryParameter(String name)
		{
			return parameters.get(name);
		}

		@Override
		public String getPath()
		{
			return PATH;
		}

		@Override
		public long getContentLength()
		{
			return body != null ? body.length : -1;
		}

		@Override
		public InputStream getBody()
		{
			return new ByteArrayInputStream(body != null ? body : new byte[0]);
		}
	}

	/** A tracker noting the uploads deleted and its destruction, and what else a test adds. */
	private static class EventsTracker implements IUploadsTracker
	{
		private static final long serialVersionUID = 1L;

		final List<String> events = Collections.synchronizedList(new ArrayList<>());

		@Override
		public void onDeleted(String context, TrackedUpload upload)
		{
			events.add("deleted " + upload.clientFileName());
		}

		@Override
		public void destroy()
		{
			events.add("destroyed");
		}

		@Override
		public List<TrackedUpload> getUploads(String context, String owner)
		{
			return List.of();
		}

		@Override
		public void delete(String context, String owner, String uploadId)
		{
		}
	}

	/** Holds the lock of an upload in a thread of its own, as a request writing it does. */
	private static final class Writer
	{
		private final CountDownLatch done = new CountDownLatch(1);

		private final Thread thread;

		Writer(ResumableUpload upload) throws InterruptedException
		{
			CountDownLatch locked = new CountDownLatch(1);
			thread = new Thread(() -> {
				upload.lock.lock();
				try
				{
					locked.countDown();
					done.await();
				}
				catch (InterruptedException e)
				{
					Thread.currentThread().interrupt();
				}
				finally
				{
					upload.lock.unlock();
				}
			});
			thread.start();
			locked.await();
		}

		void done() throws InterruptedException
		{
			done.countDown();
			thread.join();
		}

		/** Lets go of the upload, where no checked exception may be thrown. */
		void doneNow()
		{
			done.countDown();
			joinQuietly(thread);
		}
	}

	/** A clock the test moves. */
	private static final class MutableClock extends Clock
	{
		private Instant now;

		MutableClock(Instant now)
		{
			this.now = now;
		}

		void add(Duration duration)
		{
			now = now.plus(duration);
		}

		@Override
		public ZoneOffset getZone()
		{
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(ZoneId zone)
		{
			return this;
		}

		@Override
		public Instant instant()
		{
			return now;
		}
	}
}
