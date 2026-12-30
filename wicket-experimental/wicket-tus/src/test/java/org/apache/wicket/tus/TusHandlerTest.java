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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.ByteArrayInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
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
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;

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

	private static final String NO_SUCH_UPLOAD = "0123456789abcdef0123456789abcdef";

	@TempDir
	Path folder;

	private final Map<String, byte[]> stored = new ConcurrentHashMap<>();

	/** Whether the receiver fails to store a file. */
	private boolean failing;

	private final IUploadReceiver receiver = (upload, uploadFieldId) -> {
		if (failing)
		{
			throw new IllegalStateException("the disk is full");
		}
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
	};

	private MutableClock clock;

	private UploadRegistry registry;

	private TusHandler handler;

	private String query;

	/** The owner of the requests. */
	private String owner = SESSION;

	/** The path of the requests. */
	private String path = PATH;

	/** Where the bytes of a body break off, -1 never. */
	private int breakAt = -1;

	/** What other requests do while the next body arrives, {@code null} for nothing. */
	private Runnable meanwhile;

	/** The size of the disk, which holds nothing but the bytes of the uploads. */
	private long diskSize = 1L << 40;

	private TusAnswer answer;

	/** What the registry logged of the limits of all owners together. */
	private final List<String> warnings = new ArrayList<>();

	@BeforeEach
	void createTheRegistry()
	{
		clock = new MutableClock(Instant.parse("2026-11-24T10:00:00Z"));
		registry = new UploadRegistry(folder.resolve("parts"), receiver)
		{
			@Override
			long usableSpace() throws IOException
			{
				try (Stream<Path> files = Files.list(getFolder()))
				{
					return diskSize - files.mapToLong(file -> file.toFile().length()).sum();
				}
			}

			@Override
			protected InputStream wrapBody(InputStream body, ResumableUpload upload)
			{
				Runnable others = meanwhile;
				meanwhile = null;
				return others != null ? new PausingStream(body, others) : body;
			}

			@Override
			void warn(String message)
			{
				warnings.add(message);
			}
		}.setMaxFileSize(100)
			.setMaxChunkSize(40)
			.setClock(clock);
		handler = new TusHandler(registry);
		query = registry.newQuery("field", null, 100, SESSION);
	}

	private int send(String method, String uploadId, Map<String, String> headers, byte[] body)
	{
		Map<String, String> all = new HashMap<>(headers);
		all.putIfAbsent("Tus-Resumable", TusHandler.VERSION);
		answer = handler.answer(new Request(method, all, query, body, path, breakAt), uploadId,
			owner, SESSION);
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

	/**
	 * Creates an upload and sends its whole file, which goes to the receiver.
	 */
	private String store(int length, String name)
	{
		String id = create(length, name);
		assertEquals(204, patch(id, 0, bytes(length, 0)));
		assertTrue(find(id).isStored());
		return id;
	}

	private void assertStoredLimit(long length, String message)
	{
		assertEquals(429, send("POST", null, Map.of("Upload-Length", String.valueOf(length)),
			null), message);
		assertEquals(TusHandler.STORED_LIMIT, answer.getHeader(TusHandler.ERROR_HEADER));
	}

	private void assertNoRoom(long length, String message)
	{
		assertEquals(507, send("POST", null, Map.of("Upload-Length", String.valueOf(length)),
			null), message);
		assertEquals(TusHandler.NO_ROOM, answer.getHeader(TusHandler.ERROR_HEADER));
	}

	private void useOwner(String other)
	{
		owner = other;
		query = registry.newQuery("field", null, 100, owner);
	}

	private ResumableUpload find(String id)
	{
		return registry.find(id, owner);
	}

	private static String permissions(Path path) throws IOException
	{
		return PosixFilePermissions.toString(Files.getPosixFilePermissions(path));
	}

	private static String base64(String text)
	{
		return Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8));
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
		owner = "user-1";
		query = registry.newQuery("field", null, 100, owner);
		assertEquals(201, send("POST", null, Map.of("Upload-Length", "10"), null));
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

	@Test
	void refusesChunksThatDoNotFollowWhatItHolds()
	{
		String id = create(50, "a.txt");
		assertEquals(409, patch(id, 10, bytes(5, 0)), "not where the upload is");
		assertEquals("0", answer.getHeader("Upload-Offset"));
		assertEquals(413, patch(id, 0, bytes(41, 0)), "more than a chunk");
		assertEquals(TusHandler.CHUNK_TOO_LARGE, answer.getHeader(TusHandler.ERROR_HEADER));
		assertEquals(204, patch(id, 0, new byte[0]), "an empty chunk is fine");
		assertEquals(400, send("PATCH", id, Map.of("Upload-Offset", "x", "Content-Type",
			TusHandler.CHUNK_TYPE), bytes(5, 0)));
		assertEquals(415, send("PATCH", id, Map.of("Upload-Offset", "0", "Content-Type",
			"text/plain"), bytes(5, 0)));
		assertEquals(415, send("PATCH", id, Map.of("Upload-Offset", "0"), bytes(5, 0)),
			"without a type");
		assertEquals(204, send("PATCH", id, Map.of("upload-offset", "0", "content-type",
			TusHandler.CHUNK_TYPE), bytes(30, 0)), "the names of headers in any case");
		assertEquals(400, patch(id, 30, bytes(21, 30)), "beyond the length");
		assertEquals(30, find(id).getOffset());
		assertEquals(405, send("PUT", id, Map.of(), null));
		assertEquals("HEAD, PATCH, DELETE, OPTIONS", answer.getHeader("Allow"));
		assertEquals(404, patch(NO_SUCH_UPLOAD, 0, bytes(1, 0)));
		assertEquals(404, send("HEAD", "not-a-name", Map.of(), null));
		assertEquals(404, send("DELETE", NO_SUCH_UPLOAD, Map.of(), null));
	}

	@Test
	void refusesUploadsItCannotCreate()
	{
		assertEquals(400, send("POST", null, Map.of("Upload-Defer-Length", "1"), null),
			"the length has to be known");
		assertEquals(400, send("POST", null, Map.of(), null));
		assertEquals(400, send("POST", null, Map.of("Upload-Length", "-1"), null));
		assertEquals(400, send("POST", null, Map.of("Upload-Length", "1", "Upload-Metadata",
			"name !!!"), null));
		registry.setMaxMetadataLength(20);
		assertEquals(400, send("POST", null, Map.of("Upload-Length", "1", "Upload-Metadata",
			"filename " + "x".repeat(20)), null));
		assertEquals(0, registry.size());

		registry.setMaxBytesPerOwner(150L);
		create(100, "a.txt");
		assertEquals(413, send("POST", null, Map.of("Upload-Length", "60"), null));
		assertEquals(TusHandler.TOO_MUCH, answer.getHeader(TusHandler.ERROR_HEADER));
		registry.setMaxBytesPerOwner(null);
		assertEquals(400, registry.getMaxBytesPerOwner(), "four files at most");
		registry.setMaxUploadsPerOwner(2);
		create(1, "b.txt");
		assertEquals(403, send("POST", null, Map.of("Upload-Length", "1"), null));
		assertEquals(TusHandler.TOO_MANY_UPLOADS, answer.getHeader(TusHandler.ERROR_HEADER));
	}

	@Test
	void limitsTheNumberOfFilesAnOwnerStores()
	{
		registry.setMaxStoredFilesPerOwner(2);
		String id = store(10, "a.txt");
		assertEquals(201, send("POST", null, Map.of("Upload-Length", "0"), null));
		assertStoredLimit(0, "an empty file counts too");
		assertEquals(204, send("DELETE", id, Map.of(), null));
		assertStoredLimit(10, "a file stays with the receiver though its upload is deleted");
		assertEquals(2, stored.size());

		owner = "user-1";
		query = registry.newQuery("field", null, 100, owner);
		store(10, "b.txt");
	}

	@Test
	void limitsTheSizeOfTheFilesAnOwnerStores()
	{
		registry.setMaxStoredBytesPerOwner(50L);
		store(40, "a.txt");
		assertStoredLimit(11, "more than is left");
		store(10, "b.txt");
		assertStoredLimit(1, "nothing left");

		registry.setMaxStoredBytesPerOwner(null);
		assertEquals(UploadRegistry.DEFAULT_MAX_STORED_BYTES_PER_OWNER,
			registry.getMaxStoredBytesPerOwner());
		registry.setMaxFileSize(UploadRegistry.DEFAULT_MAX_STORED_BYTES_PER_OWNER);
		assertEquals(4 * registry.getMaxBytesPerOwner(), registry.getMaxStoredBytesPerOwner(),
			"four times what the unfinished uploads may have");
	}

	@Test
	void countsTheFilesStoredTogetherWithTheUnfinishedUploads()
	{
		registry.setMaxStoredFilesPerOwner(3).setMaxStoredBytesPerOwner(60L);
		store(20, "a.txt");
		String id = create(20, "b.txt");
		assertStoredLimit(21, "the length of an unfinished upload counts");
		String other = create(20, "c.txt");
		assertStoredLimit(0, "and so does its number");
		assertEquals(204, send("DELETE", other, Map.of(), null));
		other = create(20, "d.txt");
		assertEquals(204, patch(id, 0, bytes(20, 0)), "an upload created is never refused");
		assertEquals(204, patch(other, 0, bytes(20, 0)));
		assertEquals(3, stored.size());
		assertStoredLimit(0, "counted on, now as stored");
	}

	@Test
	void countsTheFilesStoredForAPeriod()
	{
		registry.setMaxStoredFilesPerOwner(2).setStoredLimitPeriod(Duration.ofMinutes(10));
		store(10, "a.txt");
		clock.add(Duration.ofMinutes(6));
		store(10, "b.txt");
		clock.add(Duration.ofMinutes(4).minusMillis(1));
		assertStoredLimit(10, "both stored less than ten minutes ago");
		clock.add(Duration.ofMillis(1));
		store(10, "c.txt");
		assertStoredLimit(10, "only the first no longer counts");

		clock.add(Duration.ofMinutes(10));
		registry.deleteExpired();
		registry.setStoredLimitPeriod(Duration.ofHours(1));
		store(10, "d.txt");
		store(10, "e.txt");
		assertStoredLimit(10, "those before were forgotten, not only passed over");
	}

	@Test
	void countsTheFilesOfASessionUntilItEnds()
	{
		registry.setMaxStoredFilesPerOwner(1);
		store(10, "a.txt");
		assertStoredLimit(10, "the session goes on");
		registry.endSession(SESSION);
		store(10, "b.txt");

		owner = "user-1";
		query = registry.newQuery("field", null, 100, owner);
		store(10, "c.txt");
		registry.endSession(SESSION);
		assertStoredLimit(10, "the user outlives the session");
	}

	@Test
	void countsNoFileStoredAsItsSessionEnds()
	{
		registry.setMaxStoredFilesPerOwner(1).setUploadsTracker(new EventsTracker()
		{
			@Override
			public void onProgress(String context, TrackedUpload upload)
			{
				// the session ends, in another request, before the file goes to the receiver
				Thread ending = new Thread(() -> registry.endSession(SESSION));
				ending.start();
				joinQuietly(ending);
			}
		});
		assertEquals(204, patch(create(10, "a.txt"), 0, bytes(10, 0)));
		assertEquals(1, stored.size());
		registry.setMaxTotalStoredFiles(1);
		assertNoRoom(0, "it counts for all owners together");
		registry.setMaxTotalStoredFiles(Integer.MAX_VALUE);
		create(10, "b.txt");
	}

	@Test
	void limitsTheNumberOfFilesAllOwnersStore()
	{
		registry.setMaxTotalStoredFiles(3)
			.setStoredLimitPeriod(Duration.ofMinutes(10))
			.setExpiryCheckInterval(Duration.ofHours(1));
		store(10, "a.txt");
		registry.endSession(SESSION);
		useOwner("user-1");
		store(10, "b.txt");
		String id = create(10, "c.txt");
		useOwner("user-2");
		assertNoRoom(0, "the file of a session that ended counts, and an unfinished upload does");
		useOwner("user-1");
		assertEquals(204, patch(id, 0, bytes(10, 0)), "an upload created is not refused later");
		assertNoRoom(0, "counted on, now as stored");

		clock.add(Duration.ofMinutes(10));
		store(10, "d.txt");
	}

	@Test
	void doesNotLimitTheNumberOfFilesAllOwnersStoreByDefault()
	{
		assertEquals(Integer.MAX_VALUE, registry.getMaxTotalStoredFiles());
	}

	@Test
	void warnsOncePerPeriodOfALimitOfAllOwners()
	{
		registry.setMaxTotalStoredFiles(1)
			.setMaxTotalStoredBytes(10L)
			.setStoredLimitPeriod(Duration.ofMinutes(10));
		store(10, "a.txt");
		assertEquals(List.of(), warnings);
		assertNoRoom(0, "too many files");
		assertNoRoom(0, "too many files");
		assertEquals(1, warnings.size());
		assertTrue(warnings.get(0).contains("maxTotalStoredFiles of 1 "), warnings.get(0));
		assertNoRoom(1, "too many bytes");
		assertNoRoom(1, "too many bytes");
		assertEquals(2, warnings.size());
		assertTrue(warnings.get(1).contains("maxTotalStoredBytes of 10 "), warnings.get(1));

		clock.add(Duration.ofMinutes(10));
		store(10, "b.txt");
		assertNoRoom(1, "too many bytes");
		assertEquals(3, warnings.size());
	}

	@Test
	void filesStopCountingForAllOwnersAlsoWhenTheClockWasSetBack()
	{
		registry.setMaxTotalStoredFiles(2).setStoredLimitPeriod(Duration.ofMinutes(10));
		store(10, "a.txt");
		clock.add(Duration.ofHours(-1));
		store(10, "b.txt");
		assertNoRoom(0, "both count");
		clock.add(Duration.ofMinutes(10));
		store(10, "c.txt");
	}

	@Test
	void limitsTheSizeOfTheFilesAllOwnersStore()
	{
		registry.setMaxTotalStoredBytes(50L)
			.setStoredLimitPeriod(Duration.ofMinutes(10))
			.setExpiryCheckInterval(Duration.ofHours(1));
		String id = create(30, "a.txt");
		useOwner("user-1");
		store(30, "b.txt");
		assertNoRoom(21, "more than is left");
		useOwner(SESSION);
		assertEquals(204, patch(id, 0, bytes(20, 0)), "the bytes counted as they arrive");
		assertNoRoom(1, "the bytes of an unfinished upload count for a new one too");
		assertEquals(507, patch(id, 20, bytes(10, 20)));
		assertEquals(TusHandler.NO_ROOM, answer.getHeader(TusHandler.ERROR_HEADER));
		assertEquals("20", answer.getHeader("Upload-Offset"));

		clock.add(Duration.ofMinutes(10));
		assertEquals(204, patch(id, 20, bytes(10, 20)), "goes on once the other file is past");
		assertArrayEquals(bytes(30, 0), stored.get("field/a.txt"));
		assertNoRoom(21, "its bytes counted once, now as stored");
		store(20, "c.txt");

		registry.setMaxTotalStoredBytes(null).setMaxStoredBytesPerOwner(17L << 30);
		assertEquals(170L << 30, registry.getMaxTotalStoredBytes(), "ten times that of an owner");
		registry.setMaxStoredBytesPerOwner(7L);
		assertEquals(160L << 30, registry.getMaxTotalStoredBytes(),
			"not lowered with that of an owner");
		registry.setMaxStoredBytesPerOwner(Long.MAX_VALUE);
		assertTrue(registry.getMaxTotalStoredBytes() > Long.MAX_VALUE - 10, "no limit either");
	}

	@Test
	void refusesWhatItHasNoRoomFor()
	{
		registry.setMaxTotalBytes(30L);
		assertEquals(507, send("POST", null, Map.of("Upload-Length", "31"), null),
			"a file that could not fit now");
		assertEquals(TusHandler.NO_ROOM, answer.getHeader(TusHandler.ERROR_HEADER));
		String id = create(30, "a.txt");
		String other = create(30, "b.txt");
		assertEquals(204, patch(id, 0, bytes(20, 0)));
		assertEquals(507, patch(other, 0, bytes(20, 0)), "the bytes counted as they arrive");
		assertEquals(TusHandler.NO_ROOM, answer.getHeader(TusHandler.ERROR_HEADER));
		assertEquals("0", answer.getHeader("Upload-Offset"));
		assertEquals(20, registry.getHeldBytes());

		registry.setMaxTotalBytes(null);
		assertEquals(4000, registry.getMaxTotalBytes(), "ten times what an owner may have");
		registry.setMinFreeSpace(Long.MAX_VALUE / 2);
		assertEquals(507, send("POST", null, Map.of("Upload-Length", "1"), null),
			"leaving the disk its free space");
		assertEquals(507, patch(other, 0, bytes(1, 0)));
	}

	@Test
	void keepsWhatArrivedOfAChunkThatBrokeOff()
	{
		String id = create(50, "a.txt");
		breakAt = 12;
		assertEquals(500, patch(id, 0, bytes(30, 0)));
		assertEquals("12", answer.getHeader("Upload-Offset"));
		assertEquals(12, registry.getHeldBytes(), "the room of the rest given back");
		breakAt = -1;
		assertEquals(200, send("HEAD", id, Map.of(), null));
		assertEquals("12", answer.getHeader("Upload-Offset"));
		assertEquals(204, patch(id, 12, bytes(38, 12)));
		assertArrayEquals(bytes(50, 0), stored.get("field/a.txt"));
	}

	@Test
	void leavesTheFreeSpaceToChunksArrivingTogether()
	{
		diskSize = 100;
		registry.setMinFreeSpace(50);
		String id = create(40, "a.txt");
		String other = create(40, "b.txt");
		meanwhile = () -> {
			assertEquals(507, patch(other, 0, bytes(21, 0)), "10 bytes written, 20 to come");
			assertEquals(TusHandler.NO_ROOM, answer.getHeader(TusHandler.ERROR_HEADER));
			assertEquals(507, send("POST", null, Map.of("Upload-Length", "21"), null));
			assertEquals(204, patch(other, 0, bytes(20, 0)), "the bytes written count once");
		};
		assertEquals(204, patch(id, 0, bytes(30, 0)));
	}

	@Test
	void givesBackTheFreeSpaceOfAChunkThatBrokeOff()
	{
		diskSize = 100;
		registry.setMinFreeSpace(50);
		String id = create(40, "a.txt");
		String other = create(40, "b.txt");
		meanwhile = () -> assertEquals(507, patch(other, 0, bytes(38, 0)), "20 bytes to come");
		breakAt = 12;
		assertEquals(500, patch(id, 0, bytes(30, 0)));
		breakAt = -1;
		assertEquals(204, patch(other, 0, bytes(38, 0)), "only 12 bytes arrived");
		assertEquals(507, patch(id, 12, bytes(1, 12)));
	}

	@Test
	void countsAChunkOnceItIsWrittenOnlyAsUsedSpace()
	{
		diskSize = 100;
		registry.setMinFreeSpace(50);
		String id = create(40, "a.txt");
		String other = create(40, "b.txt");
		meanwhile = () -> assertEquals(507, patch(other, 0, bytes(21, 0)), "20 bytes to come");
		assertEquals(204, patch(id, 0, bytes(30, 0)));
		assertEquals(507, patch(other, 0, bytes(21, 0)));
		assertEquals(204, patch(other, 0, bytes(20, 0)));
	}

	@Test
	void checksAndReservesTheFreeSpaceInOneStep() throws Exception
	{
		AtomicBoolean alsoReserved = new AtomicBoolean();
		Thread other = new Thread(() -> alsoReserved.set(registry.reserve(30)));
		registry = new UploadRegistry(folder.resolve("others"), receiver)
		{
			@Override
			long usableSpace()
			{
				if (other.getState() == Thread.State.NEW)
				{
					// goes on once the other chunk waits for its turn, or is done
					other.start();
					while (other.isAlive() && other.getState() != Thread.State.BLOCKED)
					{
						Thread.onSpinWait();
					}
				}
				return 100;
			}
		}.setMinFreeSpace(50);
		assertTrue(registry.reserve(30));
		other.join();
		assertFalse(alsoReserved.get(), "50 bytes may be used, 30 of them are reserved");
	}

	@Test
	void keepsTheFilesOfUploadsAccessibleToTheirOwnerOnly() throws IOException
	{
		assumeTrue(folder.getFileSystem().supportedFileAttributeViews().contains("posix"));
		Path parts = folder.resolve("parent").resolve("parts");
		registry = new UploadRegistry(parts, receiver).setMinFreeSpace(0);
		handler = new TusHandler(registry);
		query = registry.newQuery("field", null, 100, SESSION);
		String id = create(10, "a.txt");
		assertEquals("rwx------ rw-------",
			permissions(parts) + " " + permissions(parts.resolve(id)));
		assertEquals(permissions(Files.createDirectory(folder.resolve("default"))),
			permissions(parts.getParent()), "only the folder itself is private");
	}

	@Test
	void refusesFinallyAFileTheReceiverCannotStore()
	{
		EventsTracker tracker = new EventsTracker();
		registry.setUploadsTracker(tracker);
		failing = true;
		String id = create(10, "a.txt");
		assertEquals(500, patch(id, 0, bytes(10, 0)));
		assertEquals(TusHandler.UPLOAD_FAILED, answer.getHeader(TusHandler.ERROR_HEADER));
		assertNull(find(id));
		assertEquals(0, registry.getHeldBytes());
		assertEquals(List.of("deleted a.txt"), tracker.events);

		assertEquals(500, send("POST", null, Map.of("Upload-Length", "0"), null),
			"an empty file, stored as it is created");
		assertNull(answer.getHeader("Location"), "no address of an upload the server lost");
		assertEquals(0, registry.size());
	}

	@Test
	void takesAPostThatOverridesItsMethod()
	{
		String id = create(10, "a.txt");
		assertEquals(204, send("POST", id, Map.of("X-HTTP-Method-Override", "patch",
			"Upload-Offset", "0", "Content-Type", TusHandler.CHUNK_TYPE), bytes(4, 0)));
		assertEquals("4", answer.getHeader("Upload-Offset"));
		assertEquals(200, send("POST", id, Map.of("X-HTTP-Method-Override", "HEAD"), null));
		assertEquals("4", answer.getHeader("Upload-Offset"));
		assertEquals(405, send("GET", id, Map.of("X-HTTP-Method-Override", "DELETE"), null),
			"only a POST stands for another method");
		assertNotNull(find(id));
		assertEquals(204, send("POST", id, Map.of("X-HTTP-Method-Override", "DELETE"), null));
		assertNull(find(id));
	}

	@Test
	void holdsEveryRequestOfAnUploadToTheGrantItCarries()
	{
		query = registry.newQuery("field", "videos", 100, SESSION);
		String id = create(50, "a.txt");
		query = registry.newQuery("field", "attachments", 100, SESSION);
		assertEquals(404, send("HEAD", id, Map.of(), null), "an upload of another context");
		assertEquals(404, patch(id, 0, bytes(4, 0)));
		assertEquals(404, send("DELETE", id, Map.of(), null));
		query = registry.newQuery("field", null, 100, SESSION);
		assertEquals(404, send("HEAD", id, Map.of(), null), "nor of none");

		query = registry.newQuery("field", "videos", 40, SESSION);
		assertEquals(413, send("HEAD", id, Map.of(), null), "larger than the grant allows");
		assertEquals(TusHandler.UPLOAD_TOO_LARGE, answer.getHeader(TusHandler.ERROR_HEADER));
		assertEquals(413, patch(id, 0, bytes(4, 0)));
		assertEquals(0, find(id).getOffset());
		assertEquals(204, send("DELETE", id, Map.of(), null), "though it may delete it");

		query = query.replace("fileMaxSize=40", "fileMaxSize=400");
		assertEquals(403, send("POST", null, Map.of("Upload-Length", "10"), null),
			"a grant changed");
		assertEquals(TusHandler.GRANT_REFUSED, answer.getHeader(TusHandler.ERROR_HEADER));
	}

	@Test
	void goesOnWithAnUploadOnceItsGrantExpiredButStartsNoOther()
	{
		registry.setGrantExpiry(Duration.ofMinutes(10));
		query = registry.newQuery("field", null, 100, SESSION);
		String id = create(50, "a.txt");
		assertEquals(204, patch(id, 0, bytes(20, 0)));
		clock.add(Duration.ofMinutes(11));
		assertEquals(204, patch(id, 20, bytes(20, 20)), "an upload started goes on");
		assertEquals(200, send("HEAD", id, Map.of(), null));
		assertEquals(403, send("POST", null, Map.of("Upload-Length", "10"), null));
		assertEquals(TusHandler.GRANT_REFUSED, answer.getHeader(TusHandler.ERROR_HEADER));
		assertEquals(403, send("HEAD", NO_SUCH_UPLOAD, Map.of(), null),
			"nor asks about one the server does not have");
		assertEquals(204, patch(id, 40, bytes(10, 40)));
		assertArrayEquals(bytes(50, 0), stored.get("field/a.txt"));
	}

	@Test
	void keepsTheUploadsOfAnOwnerOtherThanTheSessionForLonger()
	{
		registry.setOwnerExpiry(Duration.ofDays(1));
		clock.add(Duration.ofDays(8));
		query = registry.newQuery("field", null, 100, SESSION);
		String ofSession = create(10, "a.txt");
		assertEquals("Wed, 02 Dec 2026 10:05:00 GMT", answer.getHeader("Upload-Expires"),
			"no bytes yet, and a day of two digits");
		assertEquals(204, patch(ofSession, 0, bytes(4, 0)));
		assertEquals("Wed, 02 Dec 2026 10:30:00 GMT", answer.getHeader("Upload-Expires"));

		owner = "user-1";
		query = registry.newQuery("field", null, 100, owner);
		String ofUser = create(10, "b.txt");
		assertEquals(204, patch(ofUser, 0, bytes(4, 0)));
		assertEquals("Thu, 03 Dec 2026 10:00:00 GMT", answer.getHeader("Upload-Expires"));
		clock.add(Duration.ofHours(2));
		registry.deleteExpired();
		assertNull(registry.find(ofSession, SESSION));
		assertNotNull(registry.find(ofUser, owner));
		clock.add(Duration.ofDays(1));
		registry.deleteExpired();
		assertNull(registry.find(ofUser, owner));
	}

	@Test
	void tellsWhatItHoldsOfAnUploadWithoutLettingACacheKeepIt()
	{
		String id = create(10, "a.txt");
		assertEquals(200, send("HEAD", id, Map.of(), null));
		assertEquals("no-store", answer.getHeader("Cache-Control"));
		assertEquals("0", answer.getHeader("Upload-Offset"));
		assertEquals("10", answer.getHeader("Upload-Length"));
		assertEquals("filename " + base64("a.txt"), answer.getHeader("Upload-Metadata"));
		assertEquals(404, send("HEAD", NO_SUCH_UPLOAD, Map.of(), null));
		assertEquals("no-store", answer.getHeader("Cache-Control"));

		assertEquals(201, send("POST", null, Map.of("Upload-Length", "10"), null));
		String location = answer.getHeader("Location");
		assertEquals(200, send("HEAD", location.substring(location.indexOf('/') + 1), Map.of(),
			null));
		assertNull(answer.getHeader("Upload-Metadata"), "none sent");
		assertEquals("a,b w7w=", TusHandler.metadataHeaderOf(TusHandler.metadataOf("a,b w7w=",
			4096)));
	}

	@Test
	void tellsTheAddressOfANewUploadRelativeToTheRequest()
	{
		path = "/app/resumable-uploads;jsessionid=abc";
		create(10, "a.txt");
		path = "/app/resumable-uploads/";
		assertEquals(201, send("POST", null, Map.of("Upload-Length", "10"), null));
		assertTrue(answer.getHeader("Location").matches("[0-9a-f]{32}"),
			answer.getHeader("Location"));
	}

	@Test
	void holdsUploadsToTheLimitsItsGettersReturn()
	{
		HmacGrantSigner signer = HmacGrantSigner.random();
		registry = new UploadRegistry(folder.resolve("others"), receiver, signer)
		{
			@Override
			public long getMaxFileSize()
			{
				return 200;
			}

			@Override
			public int getMaxUploadsPerOwner()
			{
				return 2;
			}
		}.setClock(clock);
		assertSame(signer, registry.getGrantSigner());
		handler = new TusHandler(registry);
		query = registry.newQuery("field", null, 1000, SESSION);
		assertEquals(800, registry.getMaxBytesPerOwner(), "four files at most");
		assertEquals(413, send("POST", null, Map.of("Upload-Length", "201"), null));
		create(200, "a.txt");
		create(10, "b.txt");
		assertEquals(403, send("POST", null, Map.of("Upload-Length", "1"), null));
		assertEquals(TusHandler.TOO_MANY_UPLOADS, answer.getHeader(TusHandler.ERROR_HEADER));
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

	/** A request of tus, its query parsed, its headers found ignoring case as in HTTP. */
	private static final class Request implements TusRequest
	{
		private final String method;

		private final Map<String, String> headers = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);

		private final Map<String, String> parameters = new LinkedHashMap<>();

		private final byte[] body;

		private final String path;

		private final int breakAt;

		Request(String method, Map<String, String> headers, String query, byte[] body, String path,
			int breakAt)
		{
			this.method = method;
			this.headers.putAll(headers);
			this.body = body;
			this.path = path;
			this.breakAt = breakAt;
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
			return path;
		}

		@Override
		public long getContentLength()
		{
			return body != null ? body.length : -1;
		}

		@Override
		public InputStream getBody()
		{
			InputStream in = new ByteArrayInputStream(body != null ? body : new byte[0]);
			return breakAt < 0 ? in : new BreakingStream(in, breakAt);
		}
	}

	/** A body whose connection breaks off after a number of bytes. */
	private static final class BreakingStream extends InputStream
	{
		private final InputStream in;

		private int left;

		BreakingStream(InputStream in, int breakAt)
		{
			this.in = in;
			left = breakAt;
		}

		@Override
		public int read() throws IOException
		{
			byte[] one = new byte[1];
			return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
		}

		@Override
		public int read(byte[] bytes, int offset, int length) throws IOException
		{
			if (left <= 0)
			{
				throw new IOException("the connection broke off");
			}
			int read = in.read(bytes, offset, Math.min(length, left));
			if (read > 0)
			{
				left -= read;
			}
			return read;
		}
	}

	/** A body that lets other requests go on once its first ten bytes are written. */
	private static final class PausingStream extends FilterInputStream
	{
		private final Runnable meanwhile;

		private int reads;

		PausingStream(InputStream in, Runnable meanwhile)
		{
			super(in);
			this.meanwhile = meanwhile;
		}

		@Override
		public int read(byte[] bytes, int offset, int length) throws IOException
		{
			reads++;
			if (reads == 2)
			{
				meanwhile.run();
			}
			return super.read(bytes, offset, reads == 1 ? Math.min(length, 10) : length);
		}
	}

	/** A tracker noting the uploads deleted and its destruction, and what else a test adds. */
	private static class EventsTracker implements IUploadsTracker
	{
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
