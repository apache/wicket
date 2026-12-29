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

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.StandardOpenOption;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.StringJoiner;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The tus protocol 1.0, with its extensions creation, termination and expiration, over the uploads
 * of an {@link UploadRegistry}: a {@code POST} at the path the handler serves creates an upload,
 * {@code HEAD}, {@code PATCH} and {@code DELETE} at the URL of an upload ask how many bytes it
 * holds, append a chunk to it and delete it. A {@code POST} naming another method in
 * {@code X-HTTP-Method-Override} stands for it, for a proxy refusing {@code PATCH} or
 * {@code DELETE}.
 * <p>
 * Each request for an upload is held to the {@link UploadGrant grant} it carries in its query: an
 * upload of another context is none of its, and one larger than it allows is refused. A request
 * without the header {@code Tus-Resumable} is refused, which a form of another site cannot send
 * without asking the browser first.
 * <p>
 * Refusals carry the key of their error in the header {@value #ERROR_HEADER}, which a client
 * reports and takes as final. The answer that completes an upload, and any {@code HEAD} after it,
 * carries the name the file was stored under in the header {@value #FILE_NAME_HEADER}.
 * <p>
 * It uses nothing but the JDK: an adapter reads its request as a {@link TusRequest}, and writes the
 * {@link TusAnswer} to its response. Like its registry, it lives in memory and is not
 * serializable.
 *
 * @since 12.0.0
 */
public class TusHandler
{
	private static final Logger LOG = LoggerFactory.getLogger(TusHandler.class);

	/** The version of tus spoken. */
	public static final String VERSION = "1.0.0";

	/** The extensions of tus spoken. */
	public static final String EXTENSIONS = "creation,termination,expiration";

	/** The content type of the chunks. */
	public static final String CHUNK_TYPE = "application/offset+octet-stream";

	/**
	 * The header of the answer that completes an upload, and of a {@code HEAD} after it: the name
	 * the receiver stored the file under.
	 */
	public static final String FILE_NAME_HEADER = "Wicket-Upload-File-Name";

	/** The header of a refusal: the key of its error. */
	public static final String ERROR_HEADER = "Wicket-Upload-Error";

	/** The error of a request whose grant is missing, changed, of another owner or expired. */
	public static final String GRANT_REFUSED = "resumableUploadGrantRefused";

	/** The error of a file larger than its field or the registry allows. */
	public static final String UPLOAD_TOO_LARGE = "resumableUploadTooLarge";

	/** The error of an owner that has as many uploads running as it may. */
	public static final String TOO_MANY_UPLOADS = "resumableUploadTooMany";

	/** The error of an owner whose uploads would hold more bytes than it may. */
	public static final String TOO_MUCH = "resumableUploadTooMuch";

	/**
	 * The error of an owner that stored as many files, or as many bytes, as it may in a period of
	 * time.
	 */
	public static final String STORED_LIMIT = "resumableUploadStoredLimit";

	/** The error of a file, or a chunk, the server has no room for. */
	public static final String NO_ROOM = "resumableUploadNoRoom";

	/** The error of an upload the server could not create or store. */
	public static final String UPLOAD_FAILED = "uploadToResourceFailed";

	/** The error of a chunk larger than the registry takes. */
	public static final String CHUNK_TOO_LARGE = "uploadTooLarge";

	private static final int BUFFER = 64 * 1024;

	/**
	 * The IMF-fixdate of RFC 7231 that tus asks for, whose day has two digits, unlike that of
	 * {@link DateTimeFormatter#RFC_1123_DATE_TIME}.
	 */
	private static final DateTimeFormatter HTTP_DATE = DateTimeFormatter
		.ofPattern("EEE, dd MMM yyyy HH:mm:ss 'GMT'", Locale.ENGLISH)
		.withZone(ZoneOffset.UTC);

	private final UploadRegistry registry;

	/**
	 * @param registry
	 *            the uploads the handler serves
	 */
	public TusHandler(UploadRegistry registry)
	{
		this.registry = Objects.requireNonNull(registry, "registry");
	}

	/**
	 * @return the uploads the handler serves
	 */
	public UploadRegistry getRegistry()
	{
		return registry;
	}

	/**
	 * Answers a request of tus.
	 *
	 * @param request
	 *            the request
	 * @param uploadId
	 *            the last segment of the path below the one the handler serves, the id of an
	 *            upload, {@code null} or empty for the path itself
	 * @param owner
	 *            who the uploads of the request belong to, the id of its HTTP session or of its
	 *            signed-in user for example; {@code null} when it may not upload. It must not come
	 *            from the client: only the requests of the same owner find an upload, and the
	 *            limits per owner count its uploads together.
	 * @param sessionId
	 *            the id of the HTTP session of the request, {@code null} without one: an upload
	 *            whose owner is its session ends with it, see
	 *            {@link UploadRegistry#endSession(String)}
	 * @return the answer, for the adapter to write; the address in its header {@code Location} is
	 *         relative to {@link TusRequest#getPath()}
	 */
	public TusAnswer answer(TusRequest request, String uploadId, String owner, String sessionId)
	{
		String method = request.getMethod().toUpperCase(Locale.ROOT);
		String override = request.getHeader("X-HTTP-Method-Override");
		if ("POST".equals(method) && override != null)
		{
			method = override.trim().toUpperCase(Locale.ROOT);
		}
		TusAnswer answer = new TusAnswer();
		if ("OPTIONS".equals(method))
		{
			answer.header("Tus-Version", VERSION);
			answer.header("Tus-Extension", EXTENSIONS);
			answer.header("Tus-Max-Size", String.valueOf(registry.getMaxFileSize()));
			return answer.status(204);
		}
		if (!VERSION.equals(request.getHeader("Tus-Resumable")))
		{
			return answer.header("Tus-Version", VERSION).status(412);
		}
		UploadGrant grant = UploadGrant.of(request::getQueryParameter, registry.getGrantSigner(),
			owner);
		if (grant == null)
		{
			return answer.refuse(403, GRANT_REFUSED);
		}
		registry.deleteExpired(false);
		boolean expired = grant.isExpired(registry.now());
		if (uploadId == null || uploadId.isEmpty())
		{
			if (!"POST".equals(method))
			{
				return answer.header("Allow", "POST, OPTIONS").status(405);
			}
			return expired ? answer.refuse(403, GRANT_REFUSED)
				: create(grant, request, owner, sessionId, answer);
		}
		ResumableUpload upload = registry.find(uploadId, owner);
		if (upload != null && !Objects.equals(upload.getContext(), grant.context()))
		{
			upload = null;
		}
		if (upload == null && expired)
		{
			// an expired grant goes on with the uploads the server keeps, and starts no others
			return answer.refuse(403, GRANT_REFUSED);
		}
		if (upload != null && !"DELETE".equals(method) &&
			upload.getLength() > grant.fileMaxSize())
		{
			return answer.refuse(413, UPLOAD_TOO_LARGE);
		}
		return switch (method)
		{
			case "HEAD" -> head(grant, upload, answer);
			case "PATCH" -> patch(grant, upload, request, answer);
			case "DELETE" -> delete(upload, answer);
			default -> answer.header("Allow", "HEAD, PATCH, DELETE, OPTIONS").status(405);
		};
	}

	private TusAnswer create(UploadGrant grant, TusRequest request, String owner, String sessionId,
		TusAnswer answer)
	{
		if (owner == null)
		{
			return answer.refuse(403, UPLOAD_FAILED);
		}
		if (request.getHeader("Upload-Defer-Length") != null)
		{
			return answer.status(400);
		}
		long length = number(request.getHeader("Upload-Length"));
		Map<String, String> metadata = metadataOf(request.getHeader("Upload-Metadata"),
			registry.getMaxMetadataLength());
		if (length < 0 || metadata == null || metadata.size() > registry.getMaxMetadataPairs())
		{
			return answer.status(400);
		}
		answer.header("Tus-Max-Size", String.valueOf(registry.getMaxFileSize()));
		ResumableUpload upload;
		try
		{
			upload = registry.create(owner, owner.equals(sessionId), grant, length, metadata);
		}
		catch (UploadRegistry.Refusal refusal)
		{
			return answer.refuse(refusal.status, refusal.error);
		}
		// the upload comes locked: what ends it before the tracker heard of it waits until then
		try
		{
			registry.track(upload, IUploadsTracker::onCreated);
			answer.header("Location", locationOf(request, upload));
			answer.header("Upload-Offset", "0");
			if (upload.isComplete())
			{
				return completed(grant, upload, answer.status(201));
			}
			expires(upload, answer);
			return answer.status(201);
		}
		finally
		{
			upload.lock.unlock();
			registry.endIfEnding(upload);
		}
	}

	/**
	 * @return the URL of an upload relative to that of the request creating it, whatever path a
	 *         proxy maps the application to
	 */
	private static String locationOf(TusRequest request, ResumableUpload upload)
	{
		String path = request.getPath().replaceAll(";.*$", "");
		if (path.endsWith("/"))
		{
			return upload.getId();
		}
		return path.substring(path.lastIndexOf('/') + 1) + "/" + upload.getId();
	}

	private TusAnswer head(UploadGrant grant, ResumableUpload upload, TusAnswer answer)
	{
		// what a cache kept would tell the client a stale offset
		answer.header("Cache-Control", "no-store");
		if (upload == null)
		{
			return answer.status(404);
		}
		if (upload.isComplete() && !upload.isStored())
		{
			// the receiver is storing it: the client asks again
			return answer.status(423);
		}
		answer.header("Upload-Offset", String.valueOf(upload.getOffset()));
		answer.header("Upload-Length", String.valueOf(upload.getLength()));
		if (!upload.getMetadata().isEmpty())
		{
			answer.header("Upload-Metadata", metadataHeaderOf(upload.getMetadata()));
		}
		if (upload.isStored() && grant.uploadFieldId().equals(upload.getStoredFieldId()))
		{
			answer.header(FILE_NAME_HEADER, upload.getStoredName());
		}
		expires(upload, answer);
		return answer.status(200);
	}

	private TusAnswer patch(UploadGrant grant, ResumableUpload upload, TusRequest request,
		TusAnswer answer)
	{
		if (upload == null)
		{
			return answer.status(404);
		}
		String type = request.getContentType();
		if (type == null || !type.toLowerCase(Locale.ROOT).startsWith(CHUNK_TYPE))
		{
			return answer.status(415);
		}
		long offset = number(request.getHeader("Upload-Offset"));
		if (offset < 0)
		{
			return answer.status(400);
		}
		long contentLength = request.getContentLength();
		if (contentLength > registry.getMaxChunkSize())
		{
			return answer.refuse(413, CHUNK_TOO_LARGE);
		}
		try
		{
			if (!upload.lock.tryLock(registry.getLockTimeout().toMillis(),
				TimeUnit.MILLISECONDS))
			{
				return answer.status(423);
			}
		}
		catch (InterruptedException e)
		{
			Thread.currentThread().interrupt();
			return answer.status(423);
		}
		try
		{
			return patchLocked(grant, upload, request, offset, contentLength, answer);
		}
		finally
		{
			upload.lock.unlock();
			registry.endIfEnding(upload);
		}
	}

	private TusAnswer patchLocked(UploadGrant grant, ResumableUpload upload,
		TusRequest request, long offset, long contentLength, TusAnswer answer)
	{
		if (upload.isForgotten() || upload.isStored())
		{
			// deleted while the request waited, or whole already
			return answer.header("Upload-Offset", String.valueOf(upload.getOffset()))
				.status(upload.isStored() ? 409 : 404);
		}
		if (offset != upload.getOffset())
		{
			return answer.header("Upload-Offset", String.valueOf(upload.getOffset())).status(409);
		}
		long left = upload.getLength() - offset;
		if (contentLength > left)
		{
			return answer.status(400);
		}
		long most = Math.min(registry.getMaxChunkSize(), left);
		long incoming = contentLength >= 0 ? contentLength : most;
		if (!registry.reserve(incoming))
		{
			return answer.header("Upload-Offset", String.valueOf(upload.getOffset()))
				.refuse(507, NO_ROOM);
		}
		long before = upload.getOffset();
		boolean broken;
		try
		{
			broken = !append(upload, request, incoming);
		}
		finally
		{
			registry.release(incoming - (upload.getOffset() - before));
		}
		if (upload.getOffset() > before)
		{
			registry.track(upload, IUploadsTracker::onProgress);
		}
		answer.header("Upload-Offset", String.valueOf(upload.getOffset()));
		if (upload.isComplete())
		{
			return completed(grant, upload, answer.status(204));
		}
		expires(upload, answer);
		// what arrived is kept: the browser asks how far it got and sends the rest
		return answer.status(broken ? 500 : 204);
	}

	/**
	 * Appends the body of a request to the bytes of an upload, at most a number of them, keeping
	 * all that arrived when the body breaks off.
	 *
	 * @return whether the body was read to its end, or to the most
	 */
	private boolean append(ResumableUpload upload, TusRequest request, long most)
	{
		long position = upload.getOffset();
		try (FileChannel out = FileChannel.open(upload.getFile(), StandardOpenOption.WRITE))
		{
			// what a request that broke off wrote beyond the offset is not part of the upload
			out.truncate(position);
			try (InputStream in = registry.wrapBody(request.getBody(), upload))
			{
				byte[] buffer = new byte[BUFFER];
				long left = most;
				while (left > 0)
				{
					int read = in.read(buffer, 0, (int)Math.min(buffer.length, left));
					if (read < 0)
					{
						break;
					}
					ByteBuffer bytes = ByteBuffer.wrap(buffer, 0, read);
					while (bytes.hasRemaining())
					{
						position += out.write(bytes, position);
					}
					left -= read;
					upload.setOffset(position, registry.now());
					registry.written(read);
				}
				return true;
			}
			catch (IOException e)
			{
				LOG.debug("The chunk of {} broke off at {}", upload, position, e);
				return false;
			}
		}
		catch (IOException e)
		{
			LOG.warn("Could not write {}", upload, e);
			return false;
		}
	}

	/**
	 * Hands the whole file of an upload to the receiver, for the field of the request.
	 */
	private TusAnswer completed(UploadGrant grant, ResumableUpload upload, TusAnswer answer)
	{
		try
		{
			registry.store(upload, grant.uploadFieldId());
		}
		catch (RuntimeException e)
		{
			LOG.error("Could not store {}", upload, e);
			registry.delete(upload);
			answer.withoutHeader("Location");
			return answer.refuse(500, UPLOAD_FAILED);
		}
		answer.header(FILE_NAME_HEADER, upload.getStoredName());
		expires(upload, answer);
		return answer;
	}

	private TusAnswer delete(ResumableUpload upload, TusAnswer answer)
	{
		if (upload == null)
		{
			return answer.status(404);
		}
		return answer.status(registry.delete(upload) ? 204 : 423);
	}

	private void expires(ResumableUpload upload, TusAnswer answer)
	{
		answer.header("Upload-Expires", HTTP_DATE.format(registry.expiresAt(upload)));
	}

	/**
	 * @return a header as a number of bytes, -1 when it is none
	 */
	static long number(String header)
	{
		if (header == null || header.isEmpty() || header.length() > 18 ||
			!header.chars().allMatch(c -> c >= '0' && c <= '9'))
		{
			return -1;
		}
		return Long.parseLong(header);
	}

	/**
	 * @param header
	 *            the header
	 * @param longest
	 *            its length at most
	 * @return the pairs of Upload-Metadata, their values decoded from base64 as UTF-8; empty
	 *         without the header, {@code null} when it is not valid or too long
	 */
	static Map<String, String> metadataOf(String header, int longest)
	{
		Map<String, String> metadata = new LinkedHashMap<>();
		if (header == null || header.isBlank())
		{
			return metadata;
		}
		if (header.length() > longest)
		{
			return null;
		}
		for (String pair : header.split(","))
		{
			String[] parts = pair.trim().split(" ");
			if (parts.length > 2 || parts[0].isEmpty() || metadata.containsKey(parts[0]))
			{
				return null;
			}
			try
			{
				metadata.put(parts[0], parts.length == 1 ? ""
					: new String(Base64.getDecoder().decode(parts[1]), StandardCharsets.UTF_8));
			}
			catch (IllegalArgumentException e)
			{
				return null;
			}
		}
		return metadata;
	}

	/**
	 * @param metadata
	 *            the pairs of an upload's {@code Upload-Metadata}
	 * @return the header again, its values in base64
	 */
	static String metadataHeaderOf(Map<String, String> metadata)
	{
		Base64.Encoder base64 = Base64.getEncoder();
		StringJoiner header = new StringJoiner(",");
		metadata.forEach((key, value) -> header.add(value.isEmpty() ? key
			: key + " " + base64.encodeToString(value.getBytes(StandardCharsets.UTF_8))));
		return header.toString();
	}
}
