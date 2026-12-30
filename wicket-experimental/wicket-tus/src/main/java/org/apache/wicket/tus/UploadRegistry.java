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
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.PriorityQueue;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The resumable uploads a {@link TusHandler} serves, kept in memory, with the limits they are held
 * to: the bytes received go into files of their own in a folder until the file is whole, and then
 * to an {@link IUploadReceiver}. On a POSIX file system these files, and the folder if the registry
 * creates it, are accessible to their owner only.
 * <p>
 * The registry keeps no more than it is allowed to:
 * <ul>
 * <li>a file larger than its field allows, or larger than {@link #setMaxFileSize(long)}, is refused
 * as the client creates its upload, before a byte is sent;</li>
 * <li>an owner has at most {@link #setMaxUploadsPerOwner(int)} uploads running at once, their files
 * at most {@link #setMaxBytesPerOwner(Long)} together;</li>
 * <li>an owner stores at most {@link #setMaxStoredFilesPerOwner(int)} files, of at most
 * {@link #setMaxStoredBytesPerOwner(Long)} together, in {@link #setStoredLimitPeriod(Duration)},
 * its unfinished uploads included;</li>
 * <li>all owners together store at most {@link #setMaxTotalStoredBytes(Long)} in the same period,
 * the bytes received of their unfinished uploads included, and at most
 * {@link #setMaxTotalStoredFiles(int)} files when that is set;</li>
 * <li>the bytes received of the uploads of all owners together are at most
 * {@link #setMaxTotalBytes(Long)}, and leave at least {@link #setMinFreeSpace(long)} free on the
 * disk: they are counted as they arrive, so that uploads created and never sent take no room from
 * the others;</li>
 * <li>a request carries at most {@link #setMaxChunkSize(long)};</li>
 * <li>an upload the client sent nothing to for {@link #setExpiry(Duration)} is deleted, one that
 * belongs to an owner other than its session for {@link #setOwnerExpiry(Duration)}, one that
 * received no bytes yet for {@link #setEmptyExpiry(Duration)}, one whose file went to the receiver
 * for {@link #setStoredExpiry(Duration)}, and so are the uploads a session owns when it ends,
 * {@link #endSession(String)}, and all of them when the registry is {@link #destroy() destroyed};
 * the requests look for those at most every {@link #setExpiryCheckInterval(Duration)};</li>
 * <li>the header {@code Upload-Metadata} has at most {@link #setMaxMetadataLength(int)}
 * characters.</li>
 * </ul>
 * <p>
 * The registry does not delete the files that went to the receiver: the application has to remove
 * those it does not use, the files of a form that was never submitted for example.
 * <p>
 * Every limit is read through its getter, which a subclass may override, to take a limit from
 * elsewhere for example.
 * <p>
 * An {@link #setUploadsTracker(IUploadsTracker) uploads tracker} hears of each upload created, of
 * its bytes, of its file stored and of its end, and lists the uploads of an owner.
 * <p>
 * The registry lives in memory for as long as the application that serves it: it is not
 * serializable.
 *
 * @since 12.0.0
 */
public class UploadRegistry
{
	private static final Logger LOG = LoggerFactory.getLogger(UploadRegistry.class);

	/** The size of a file at most, by default: a gigabyte. */
	public static final long DEFAULT_MAX_FILE_SIZE = 1L << 30;

	/** The size of a request at most, by default: 16 megabytes. */
	public static final long DEFAULT_MAX_CHUNK_SIZE = 16L << 20;

	/** How long an upload is kept without news of the client, by default. */
	public static final Duration DEFAULT_EXPIRY = Duration.ofMinutes(30);

	/**
	 * How long an upload that received no bytes yet is kept without news of the client, by
	 * default.
	 */
	public static final Duration DEFAULT_EMPTY_EXPIRY = Duration.ofMinutes(5);

	/** The number of uploads an owner has running at once at most, by default. */
	public static final int DEFAULT_MAX_UPLOADS_PER_OWNER = 10;

	/** The number of files an owner stores in a period of time at most, by default. */
	public static final int DEFAULT_MAX_STORED_FILES_PER_OWNER = 1000;

	/**
	 * The size of the files an owner stores in a period of time together at most, by default: 16
	 * gigabytes.
	 */
	public static final long DEFAULT_MAX_STORED_BYTES_PER_OWNER = 16L << 30;

	/** The period of time the limits of the files stored hold for, by default. */
	public static final Duration DEFAULT_STORED_LIMIT_PERIOD = Duration.ofHours(1);

	/** The space left free on the disk, by default: 512 megabytes. */
	public static final long DEFAULT_MIN_FREE_SPACE = 512L << 20;

	/** How often, at most, the requests look for uploads that expired, by default. */
	public static final Duration DEFAULT_EXPIRY_CHECK_INTERVAL = Duration.ofMinutes(1);

	/** How long a request waits for another one writing the same upload, by default. */
	public static final Duration DEFAULT_LOCK_TIMEOUT = Duration.ofSeconds(3);

	/** The length of the header {@code Upload-Metadata} at most, by default. */
	public static final int DEFAULT_MAX_METADATA_LENGTH = 4096;

	/** The names of the uploads, and of their files: 32 hexadecimal digits. */
	private static final Pattern NAME_PATTERN = Pattern.compile("[0-9a-f]{32}");

	private static final SecureRandom RANDOM = new SecureRandom();

	private final Path folder;

	private final IUploadReceiver receiver;

	private final Map<String, ResumableUpload> uploads = new ConcurrentHashMap<>();

	private final Map<String, Set<ResumableUpload>> uploadsByOwner = new ConcurrentHashMap<>();

	/** The files each owner stored that count against its limits, guarded by {@code this}. */
	private final Map<String, List<StoredFile>> storedFilesByOwner = new HashMap<>();

	/**
	 * The files that count against the limits of all owners together, the oldest first, guarded by
	 * {@code this}.
	 */
	private final Queue<StoredFile> storedFiles = new PriorityQueue<>(
		Comparator.comparing(StoredFile::stored));

	/** The size of the {@link #storedFiles} together, guarded by {@code this}. */
	private long totalStoredBytes;

	/** When the log last told of each limit of all owners together, guarded by {@code this}. */
	private final Map<String, Instant> totalLimitWarnings = new HashMap<>();

	/** The bytes the uploads not stored hold, and those reserved for the chunks arriving. */
	private final AtomicLong heldBytes = new AtomicLong();

	/** The bytes reserved for the chunks arriving and not written to the disk yet. */
	private final AtomicLong unwrittenBytes = new AtomicLong();

	/**
	 * Held, shared, to tell the tracker of an event, and alone to mark it destroyed, once every
	 * request telling it something is done.
	 */
	private final ReentrantReadWriteLock tracking = new ReentrantReadWriteLock();

	private volatile boolean destroyed;

	private long maxFileSize = DEFAULT_MAX_FILE_SIZE;

	private long maxChunkSize = DEFAULT_MAX_CHUNK_SIZE;

	private int maxUploadsPerOwner = DEFAULT_MAX_UPLOADS_PER_OWNER;

	private Long maxBytesPerOwner;

	private int maxStoredFilesPerOwner = DEFAULT_MAX_STORED_FILES_PER_OWNER;

	private Long maxStoredBytesPerOwner;

	private int maxTotalStoredFiles = Integer.MAX_VALUE;

	private Long maxTotalStoredBytes;

	private Duration storedLimitPeriod = DEFAULT_STORED_LIMIT_PERIOD;

	private Long maxTotalBytes;

	private long minFreeSpace = DEFAULT_MIN_FREE_SPACE;

	private Duration expiry = DEFAULT_EXPIRY;

	private Duration ownerExpiry;

	private Duration emptyExpiry = DEFAULT_EMPTY_EXPIRY;

	private Duration storedExpiry;

	private Duration expiryCheckInterval = DEFAULT_EXPIRY_CHECK_INTERVAL;

	private Duration lockTimeout = DEFAULT_LOCK_TIMEOUT;

	private int maxMetadataLength = DEFAULT_MAX_METADATA_LENGTH;

	private IUploadGrantSigner grantSigner;

	private Duration grantExpiry;

	private IUploadsTracker uploadsTracker = new HeldUploads();

	private Clock clock = Clock.systemUTC();

	private volatile Instant swept = Instant.EPOCH;

	/**
	 * Creates the registry, signing the grants with a key of its own, see
	 * {@link HmacGrantSigner#random()}.
	 *
	 * @param folder
	 *            the folder of the bytes of unfinished uploads, which holds nothing else: the
	 *            files the uploads of an earlier run left there are deleted
	 * @param receiver
	 *            where the files go once they are whole
	 */
	public UploadRegistry(Path folder, IUploadReceiver receiver)
	{
		this(folder, receiver, HmacGrantSigner.random());
	}

	/**
	 * Creates the registry.
	 *
	 * @param folder
	 *            the folder of the bytes of unfinished uploads, which holds nothing else: the
	 *            files the uploads of an earlier run left there are deleted
	 * @param receiver
	 *            where the files go once they are whole
	 * @param grantSigner
	 *            what signs the grants, see {@link #setGrantSigner(IUploadGrantSigner)}
	 */
	public UploadRegistry(Path folder, IUploadReceiver receiver, IUploadGrantSigner grantSigner)
	{
		this.folder = Objects.requireNonNull(folder, "folder");
		this.receiver = Objects.requireNonNull(receiver, "receiver");
		this.grantSigner = Objects.requireNonNull(grantSigner, "grantSigner");
		deleteFiles();
	}

	/**
	 * @return the folder of the bytes of unfinished uploads
	 */
	public Path getFolder()
	{
		return folder;
	}

	/**
	 * @return where the files go once they are whole
	 */
	public IUploadReceiver getReceiver()
	{
		return receiver;
	}

	/**
	 * @return the size of a file at most, in bytes
	 */
	public long getMaxFileSize()
	{
		return maxFileSize;
	}

	/**
	 * Sets the size of a file at most, for all fields: the limits of a field can only be lower.
	 *
	 * @param maxFileSize
	 *            the size in bytes, {@link #DEFAULT_MAX_FILE_SIZE} by default
	 * @return {@code this}
	 */
	public UploadRegistry setMaxFileSize(long maxFileSize)
	{
		positive(maxFileSize >= 0, "maxFileSize must not be negative");
		this.maxFileSize = maxFileSize;
		return this;
	}

	/**
	 * @return the number of bytes a request carries at most
	 */
	public long getMaxChunkSize()
	{
		return maxChunkSize;
	}

	/**
	 * @param maxChunkSize
	 *            the number of bytes a request carries at most, {@link #DEFAULT_MAX_CHUNK_SIZE} by
	 *            default; it has to be less than a proxy in front of the server lets through
	 * @return {@code this}
	 */
	public UploadRegistry setMaxChunkSize(long maxChunkSize)
	{
		positive(maxChunkSize > 0, "maxChunkSize must be positive");
		this.maxChunkSize = maxChunkSize;
		return this;
	}

	/**
	 * @return the number of uploads an owner has running at once at most
	 */
	public int getMaxUploadsPerOwner()
	{
		return maxUploadsPerOwner;
	}

	/**
	 * Sets the number of unfinished uploads an owner has at once at most. The registry remembers as
	 * many uploads of the owner whose file went to the receiver, for a client asking how they
	 * ended, and forgets the oldest of them beyond.
	 *
	 * @param maxUploadsPerOwner
	 *            the number, {@link #DEFAULT_MAX_UPLOADS_PER_OWNER} by default
	 * @return {@code this}
	 */
	public UploadRegistry setMaxUploadsPerOwner(int maxUploadsPerOwner)
	{
		positive(maxUploadsPerOwner > 0, "maxUploadsPerOwner must be positive");
		this.maxUploadsPerOwner = maxUploadsPerOwner;
		return this;
	}

	/**
	 * @return the size of the unfinished uploads of an owner together at most, in bytes
	 */
	public long getMaxBytesPerOwner()
	{
		return maxBytesPerOwner != null ? maxBytesPerOwner
			: Math.min(Long.MAX_VALUE / 4, getMaxFileSize()) * 4;
	}

	/**
	 * @param maxBytesPerOwner
	 *            the size of the unfinished uploads of an owner together at most, in bytes; four
	 *            times {@link #getMaxFileSize()} by default, which {@code null} restores
	 * @return {@code this}
	 */
	public UploadRegistry setMaxBytesPerOwner(Long maxBytesPerOwner)
	{
		positive(maxBytesPerOwner == null || maxBytesPerOwner >= 0,
			"maxBytesPerOwner must not be negative");
		this.maxBytesPerOwner = maxBytesPerOwner;
		return this;
	}

	/**
	 * @return the number of files an owner stores in {@link #getStoredLimitPeriod()} at most
	 */
	public int getMaxStoredFilesPerOwner()
	{
		return maxStoredFilesPerOwner;
	}

	/**
	 * Sets the number of files an owner stores in {@link #setStoredLimitPeriod(Duration)} at most,
	 * empty ones included. A file counts once it went to the receiver, whatever becomes of it
	 * afterwards. The unfinished uploads of the owner count too, so that uploads running at once do
	 * not exceed the limit together. {@link Integer#MAX_VALUE} sets no limit.
	 *
	 * @param maxStoredFilesPerOwner
	 *            the number, {@link #DEFAULT_MAX_STORED_FILES_PER_OWNER} by default
	 * @return {@code this}
	 */
	public UploadRegistry setMaxStoredFilesPerOwner(int maxStoredFilesPerOwner)
	{
		positive(maxStoredFilesPerOwner > 0, "maxStoredFilesPerOwner must be positive");
		this.maxStoredFilesPerOwner = maxStoredFilesPerOwner;
		return this;
	}

	/**
	 * @return the size of the files an owner stores in {@link #getStoredLimitPeriod()} together at
	 *         most, in bytes
	 */
	public long getMaxStoredBytesPerOwner()
	{
		return maxStoredBytesPerOwner != null ? maxStoredBytesPerOwner
			: Math.max(DEFAULT_MAX_STORED_BYTES_PER_OWNER,
				Math.min(Long.MAX_VALUE / 4, getMaxBytesPerOwner()) * 4);
	}

	/**
	 * Sets the size of the files an owner stores in {@link #setStoredLimitPeriod(Duration)}
	 * together at most, counted as for {@link #setMaxStoredFilesPerOwner(int)}.
	 * {@link Long#MAX_VALUE} sets no limit.
	 *
	 * @param maxStoredBytesPerOwner
	 *            the size in bytes; {@link #DEFAULT_MAX_STORED_BYTES_PER_OWNER} by default, or
	 *            four times {@link #getMaxBytesPerOwner()} when that is more, which {@code null}
	 *            restores
	 * @return {@code this}
	 */
	public UploadRegistry setMaxStoredBytesPerOwner(Long maxStoredBytesPerOwner)
	{
		positive(maxStoredBytesPerOwner == null || maxStoredBytesPerOwner >= 0,
			"maxStoredBytesPerOwner must not be negative");
		this.maxStoredBytesPerOwner = maxStoredBytesPerOwner;
		return this;
	}

	/**
	 * @return the number of files all owners together store in {@link #getStoredLimitPeriod()} at
	 *         most
	 */
	public int getMaxTotalStoredFiles()
	{
		return maxTotalStoredFiles;
	}

	/**
	 * Sets the number of files all owners together store in {@link #setStoredLimitPeriod(Duration)}
	 * at most. There is no limit by default. The files are counted as for
	 * {@link #setMaxStoredFilesPerOwner(int)}, but a file still counts after its session ended.
	 * <p>
	 * Beyond the limit nobody can start an upload until the oldest files stop counting or
	 * unfinished uploads end. A client with enough sessions can reach it on purpose with empty
	 * files, and so block the uploads of all users. Set it only when the number of files is a
	 * problem of its own, and well above what the users need together.
	 *
	 * @param maxTotalStoredFiles
	 *            the number, or {@link Integer#MAX_VALUE} for no limit, the default
	 * @return {@code this}
	 */
	public UploadRegistry setMaxTotalStoredFiles(int maxTotalStoredFiles)
	{
		positive(maxTotalStoredFiles > 0, "maxTotalStoredFiles must be positive");
		this.maxTotalStoredFiles = maxTotalStoredFiles;
		return this;
	}

	/**
	 * @return the size of the files all owners together store in {@link #getStoredLimitPeriod()} at
	 *         most, in bytes
	 */
	public long getMaxTotalStoredBytes()
	{
		return maxTotalStoredBytes != null ? maxTotalStoredBytes
			: Math.max(DEFAULT_MAX_STORED_BYTES_PER_OWNER,
				Math.min(Long.MAX_VALUE / 10, getMaxStoredBytesPerOwner())) * 10;
	}

	/**
	 * Sets the size of the files all owners together store in
	 * {@link #setStoredLimitPeriod(Duration)} at most, so that a client starting one session after
	 * the other, each an owner with limits of its own, is held to a limit too. A file still counts
	 * after its session ended, and the bytes received of the unfinished uploads count as they
	 * arrive. A chunk that does not fit is refused. The upload keeps what arrived, and the user can
	 * resume it when there is room again, unless it {@link #setExpiry(Duration) expired} by then.
	 * {@link Long#MAX_VALUE} sets no limit.
	 *
	 * @param maxTotalStoredBytes
	 *            the size in bytes; ten times {@link #DEFAULT_MAX_STORED_BYTES_PER_OWNER} by
	 *            default, or ten times {@link #getMaxStoredBytesPerOwner()} when that is more,
	 *            which {@code null} restores
	 * @return {@code this}
	 */
	public UploadRegistry setMaxTotalStoredBytes(Long maxTotalStoredBytes)
	{
		positive(maxTotalStoredBytes == null || maxTotalStoredBytes >= 0,
			"maxTotalStoredBytes must not be negative");
		this.maxTotalStoredBytes = maxTotalStoredBytes;
		return this;
	}

	/**
	 * @return the period of time the limits of the files stored hold for
	 */
	public Duration getStoredLimitPeriod()
	{
		return storedLimitPeriod;
	}

	/**
	 * Sets the period of time the limits of the files stored hold for, those of an owner,
	 * {@link #setMaxStoredFilesPerOwner(int)} and {@link #setMaxStoredBytesPerOwner(Long)}, and
	 * those of all owners together, {@link #setMaxTotalStoredFiles(int)} and
	 * {@link #setMaxTotalStoredBytes(Long)}: a file stops counting once it was stored that long
	 * ago, and for its owner also once the session that owns it ends.
	 *
	 * @param storedLimitPeriod
	 *            the period, {@link #DEFAULT_STORED_LIMIT_PERIOD} by default
	 * @return {@code this}
	 */
	public UploadRegistry setStoredLimitPeriod(Duration storedLimitPeriod)
	{
		Objects.requireNonNull(storedLimitPeriod, "storedLimitPeriod");
		positive(!storedLimitPeriod.isNegative() && !storedLimitPeriod.isZero(),
			"storedLimitPeriod must be positive");
		this.storedLimitPeriod = storedLimitPeriod;
		return this;
	}

	/**
	 * @return the bytes received of the unfinished uploads of all owners together at most
	 */
	public long getMaxTotalBytes()
	{
		return maxTotalBytes != null ? maxTotalBytes
			: Math.min(Long.MAX_VALUE / 10, getMaxBytesPerOwner()) * 10;
	}

	/**
	 * Sets the bytes received of the unfinished uploads of all owners together at most, so that
	 * many owners together cannot take all the disk, short of {@link #getMinFreeSpace()}, from the
	 * uploads of the others. The bytes are counted as they arrive, not as an upload is created: an
	 * upload created and never sent takes no room. A file is refused at once when it would not fit
	 * now, and a chunk that does not fit is refused: the upload keeps what arrived, and the user
	 * resumes it later. {@link Long#MAX_VALUE} sets no limit, but the bytes count against
	 * {@link #setMaxTotalStoredBytes(Long)} too.
	 *
	 * @param maxTotalBytes
	 *            the size in bytes; ten times {@link #getMaxBytesPerOwner()} by default, which
	 *            {@code null} restores
	 * @return {@code this}
	 */
	public UploadRegistry setMaxTotalBytes(Long maxTotalBytes)
	{
		positive(maxTotalBytes == null || maxTotalBytes >= 0,
			"maxTotalBytes must not be negative");
		this.maxTotalBytes = maxTotalBytes;
		return this;
	}

	/**
	 * @return the space the uploads leave free on the disk of the folder, in bytes, checked as each
	 *         chunk arrives
	 */
	public long getMinFreeSpace()
	{
		return minFreeSpace;
	}

	/**
	 * @param minFreeSpace
	 *            the space the uploads leave free on the disk of the folder, in bytes,
	 *            {@link #DEFAULT_MIN_FREE_SPACE} by default
	 * @return {@code this}
	 */
	public UploadRegistry setMinFreeSpace(long minFreeSpace)
	{
		positive(minFreeSpace >= 0, "minFreeSpace must not be negative");
		this.minFreeSpace = minFreeSpace;
		return this;
	}

	/**
	 * @return how long an upload is kept without news of the client
	 */
	public Duration getExpiry()
	{
		return expiry;
	}

	/**
	 * @param expiry
	 *            how long an upload is kept without news of the client, {@link #DEFAULT_EXPIRY} by
	 *            default; the client is told when its upload expires
	 * @return {@code this}
	 */
	public UploadRegistry setExpiry(Duration expiry)
	{
		Objects.requireNonNull(expiry, "expiry");
		positive(!expiry.isNegative() && !expiry.isZero(), "expiry must be positive");
		this.expiry = expiry;
		return this;
	}

	/**
	 * @return how long an upload that belongs to an owner other than its session is kept without
	 *         news of the client
	 */
	public Duration getOwnerExpiry()
	{
		return ownerExpiry != null ? ownerExpiry : getExpiry();
	}

	/**
	 * Sets how long an upload that belongs to an owner other than its session, the signed-in user
	 * for example, is kept without news of the client. Such an upload outlives its session, and the
	 * user may come back to it much later than to an upload of the session: a day rather than half
	 * an hour, for example.
	 *
	 * @param ownerExpiry
	 *            the expiry, {@code null} by default for {@link #getExpiry()}
	 * @return {@code this}
	 */
	public UploadRegistry setOwnerExpiry(Duration ownerExpiry)
	{
		positive(ownerExpiry == null || (!ownerExpiry.isNegative() && !ownerExpiry.isZero()),
			"ownerExpiry must be positive");
		this.ownerExpiry = ownerExpiry;
		return this;
	}

	/**
	 * @return how long an upload that received no bytes yet is kept without news of the client
	 */
	public Duration getEmptyExpiry()
	{
		return emptyExpiry;
	}

	/**
	 * Sets how long an upload that received no bytes yet is kept without news of the client, when
	 * that is shorter than its {@link #setExpiry(Duration) expiry}, so that uploads created and
	 * never sent do not count against the limits of their owner for long.
	 *
	 * @param emptyExpiry
	 *            the expiry, {@link #DEFAULT_EMPTY_EXPIRY} by default
	 * @return {@code this}
	 */
	public UploadRegistry setEmptyExpiry(Duration emptyExpiry)
	{
		Objects.requireNonNull(emptyExpiry, "emptyExpiry");
		positive(!emptyExpiry.isNegative() && !emptyExpiry.isZero(),
			"emptyExpiry must be positive");
		this.emptyExpiry = emptyExpiry;
		return this;
	}

	/**
	 * @return how long an upload whose file went to the receiver is kept without news of the
	 *         client, {@code null} for as long as an unfinished upload of its owner
	 */
	public Duration getStoredExpiry()
	{
		return storedExpiry;
	}

	/**
	 * Sets how long an upload whose file went to the receiver is kept without news of the client,
	 * when that is shorter than its {@link #setExpiry(Duration) expiry}. It is kept only for a
	 * client that lost the answer completing it and asks how it ended: one that comes back later is
	 * told there is no such upload, and sends the whole file again. Such an upload holds no bytes
	 * and counts against no limit of the unfinished uploads, and an owner keeps at most
	 * {@link #setMaxUploadsPerOwner(int) as many as it may run at once}, the oldest forgotten
	 * first, so by default it is kept as long as an unfinished upload of its owner. How long its
	 * file counts against the limits of the files stored is up to
	 * {@link #setStoredLimitPeriod(Duration)}.
	 *
	 * @param storedExpiry
	 *            the expiry, {@code null} by default for that of an unfinished upload
	 * @return {@code this}
	 */
	public UploadRegistry setStoredExpiry(Duration storedExpiry)
	{
		positive(storedExpiry == null || (!storedExpiry.isNegative() && !storedExpiry.isZero()),
			"storedExpiry must be positive");
		this.storedExpiry = storedExpiry;
		return this;
	}

	/**
	 * @return what signs the grants of the fields and checks those the clients send
	 */
	public IUploadGrantSigner getGrantSigner()
	{
		return grantSigner;
	}

	/**
	 * Sets what signs the grants of the fields, the id of a field and the limits of its uploads,
	 * and checks those the clients send with each request. By default it is the one the registry
	 * was created with, an {@link HmacGrantSigner#random()} unless told otherwise, whose key the
	 * registry keeps in memory.
	 * <p>
	 * The uploads themselves are kept in memory: a key that outlives a restart does not let an
	 * upload outlive it.
	 *
	 * @param grantSigner
	 *            the signer
	 * @return {@code this}
	 */
	public UploadRegistry setGrantSigner(IUploadGrantSigner grantSigner)
	{
		this.grantSigner = Objects.requireNonNull(grantSigner, "grantSigner");
		return this;
	}

	/**
	 * @return how long after a page rendered the grant of its field lets the client start uploads,
	 *         {@code null} when the grants do not expire
	 */
	public Duration getGrantExpiry()
	{
		if (grantExpiry != null)
		{
			return grantExpiry;
		}
		return getGrantSigner().isBoundToSession() ? null : getOwnerExpiry();
	}

	/**
	 * Sets how long after a page rendered the grant of its field lets the client start uploads,
	 * and ask about those the server no longer has. An upload started goes on for as long as the
	 * server keeps it, see {@link #setExpiry(Duration)}, however long ago its page rendered. Once
	 * the grant has expired, the page has to be loaded again for new uploads. The expiry is sent
	 * along with the grant and signed with it.
	 * <p>
	 * By default a grant whose signer's key ends with the session, see
	 * {@link IUploadGrantSigner#isBoundToSession()}, does not expire: it holds as long as the
	 * session that rendered it. Any other expires after {@link #getOwnerExpiry()}.
	 *
	 * @param grantExpiry
	 *            the expiry, {@code null} by default
	 * @return {@code this}
	 */
	public UploadRegistry setGrantExpiry(Duration grantExpiry)
	{
		positive(grantExpiry == null || (!grantExpiry.isNegative() && !grantExpiry.isZero()),
			"grantExpiry must be positive");
		this.grantExpiry = grantExpiry;
		return this;
	}

	/**
	 * @return what keeps track of the uploads, and lists those of an owner
	 */
	public IUploadsTracker getUploadsTracker()
	{
		return uploadsTracker;
	}

	/**
	 * Sets what keeps track of the uploads, one for the whole registry: it hears of each upload
	 * created, of the bytes of each request, of each file stored and of each upload the server no
	 * longer has, each with its context, and lists the uploads of an owner in a context. By default
	 * it keeps nothing and lists the unfinished uploads the registry holds,
	 * {@link #getUploads(String, String)}. Its {@link IUploadsTracker#destroy()} is called once the
	 * registry is {@link #destroy() destroyed}.
	 *
	 * @param uploadsTracker
	 *            the tracker
	 * @return {@code this}
	 */
	public UploadRegistry setUploadsTracker(IUploadsTracker uploadsTracker)
	{
		this.uploadsTracker = Objects.requireNonNull(uploadsTracker, "uploadsTracker");
		return this;
	}

	/**
	 * @return how often, at most, the requests look for uploads that expired
	 */
	public Duration getExpiryCheckInterval()
	{
		return expiryCheckInterval;
	}

	/**
	 * Sets how often, at most, the requests look for uploads that expired, and delete them: each
	 * look goes through all the uploads.
	 *
	 * @param expiryCheckInterval
	 *            the interval, {@link #DEFAULT_EXPIRY_CHECK_INTERVAL} by default;
	 *            {@link Duration#ZERO} to look at every request
	 * @return {@code this}
	 */
	public UploadRegistry setExpiryCheckInterval(Duration expiryCheckInterval)
	{
		Objects.requireNonNull(expiryCheckInterval, "expiryCheckInterval");
		positive(!expiryCheckInterval.isNegative(), "expiryCheckInterval must not be negative");
		this.expiryCheckInterval = expiryCheckInterval;
		return this;
	}

	/**
	 * @return how long a request waits for another one writing the same upload
	 */
	public Duration getLockTimeout()
	{
		return lockTimeout;
	}

	/**
	 * Sets how long a request waits for another one writing the same upload, a chunk sent again
	 * while the first one still arrives for example, before it is answered {@code 423 Locked},
	 * which the client tries again after a while.
	 *
	 * @param lockTimeout
	 *            the timeout, {@link #DEFAULT_LOCK_TIMEOUT} by default
	 * @return {@code this}
	 */
	public UploadRegistry setLockTimeout(Duration lockTimeout)
	{
		Objects.requireNonNull(lockTimeout, "lockTimeout");
		positive(!lockTimeout.isNegative(), "lockTimeout must not be negative");
		this.lockTimeout = lockTimeout;
		return this;
	}

	/**
	 * @return the length of the header {@code Upload-Metadata} at most
	 */
	public int getMaxMetadataLength()
	{
		return maxMetadataLength;
	}

	/**
	 * Sets the length of the header {@code Upload-Metadata} at most, in characters: the name and
	 * the type of the file, and what else a client tells, in base64. A longer one is refused with
	 * {@code 400 Bad Request}.
	 *
	 * @param maxMetadataLength
	 *            the length, {@link #DEFAULT_MAX_METADATA_LENGTH} by default
	 * @return {@code this}
	 */
	public UploadRegistry setMaxMetadataLength(int maxMetadataLength)
	{
		positive(maxMetadataLength > 0, "maxMetadataLength must be positive");
		this.maxMetadataLength = maxMetadataLength;
		return this;
	}

	/**
	 * Sets the clock of the registry, which tells when uploads and grants expire.
	 *
	 * @param clock
	 *            the clock, the system's in UTC by default
	 * @return {@code this}
	 */
	public UploadRegistry setClock(Clock clock)
	{
		this.clock = Objects.requireNonNull(clock, "clock");
		return this;
	}

	/**
	 * @return the current time, by the clock of the registry
	 */
	public Instant now()
	{
		return clock.instant();
	}

	/**
	 * Lets the bytes of a chunk be read through another stream, one counting or scanning them for
	 * example. Returns the body itself by default.
	 *
	 * @param body
	 *            the body of the request
	 * @param upload
	 *            the upload the chunk belongs to
	 * @return the stream to read
	 */
	protected InputStream wrapBody(InputStream body, ResumableUpload upload)
	{
		return body;
	}

	/**
	 * Creates the grant of a field, which expires after {@link #getGrantExpiry()}.
	 *
	 * @param uploadFieldId
	 *            the id the files are stored under, unique in the application, a single line
	 * @param context
	 *            the part of the application the uploads belong to, {@code null} for none, a single
	 *            line
	 * @param fileMaxSize
	 *            the size of each file at most, in bytes; {@link #getMaxFileSize()} holds too
	 * @return the grant
	 */
	public UploadGrant newGrant(String uploadFieldId, String context, long fileMaxSize)
	{
		positive(uploadFieldId != null && !uploadFieldId.isEmpty(),
			"uploadFieldId must not be empty");
		positive(UploadGrant.isLine(uploadFieldId), "uploadFieldId must be a single line");
		positive(UploadGrant.isLine(context), "context must be a single line");
		Duration grantExpiry = getGrantExpiry();
		return UploadGrant.of(uploadFieldId, context, fileMaxSize,
			grantExpiry != null ? now().plus(grantExpiry) : null);
	}

	/**
	 * Creates the query that a tus client adds to the URL of each of its requests: the id its files
	 * are stored under and the size of each file at most, signed with the
	 * {@link #setGrantSigner(IUploadGrantSigner) signer of the grants} for an owner, so the client
	 * cannot change them, nor hand them to another owner, and valid for {@link #getGrantExpiry()}.
	 * Once a file is whole, the answer tells the name it was stored under in the header
	 * {@value TusHandler#FILE_NAME_HEADER}, which the client hands back to the application.
	 * <p>
	 * The id has to be unique in the application and must not come from the client. The name the
	 * client hands back does: the application has to check that the id is one it gave the
	 * client's owner.
	 *
	 * @param uploadFieldId
	 *            the id the files are stored under
	 * @param context
	 *            the part of the application the uploads belong to, {@code null} for none
	 * @param fileMaxSize
	 *            the size of each file at most, in bytes; {@link #getMaxFileSize()} holds too
	 * @param owner
	 *            the owner the client uploads for
	 * @return the query, without its {@code ?}
	 */
	public String newQuery(String uploadFieldId, String context, long fileMaxSize, String owner)
	{
		return newGrant(uploadFieldId, context, fileMaxSize).query(getGrantSigner(), owner);
	}

	/**
	 * @param context
	 *            a context, {@code null} for every context
	 * @param owner
	 *            an owner
	 * @return the unfinished uploads of the owner in the context the registry holds, the oldest
	 *         first: it keeps one whose file went to the receiver only for a client asking how it
	 *         ended, see {@link #setStoredExpiry(Duration)}, and is no record of the files stored
	 */
	public List<TrackedUpload> getUploads(String context, String owner)
	{
		Objects.requireNonNull(owner, "owner");
		return uploadsOf(owner).stream()
			.filter(upload -> !upload.isStored() &&
				(context == null || context.equals(upload.getContext())))
			.sorted(Comparator.comparing(ResumableUpload::getCreated))
			.map(TrackedUpload::of)
			.toList();
	}

	/**
	 * Deletes an upload the registry holds, and its bytes, unless a request writes them: the user
	 * discarded it, or the application took the file it stored, which stays with the receiver. The
	 * tracker hears of it, {@link IUploadsTracker#onDeleted(String, TrackedUpload)}.
	 *
	 * @param owner
	 *            the owner of the upload
	 * @param uploadId
	 *            the id of the upload
	 * @return whether the registry deleted it: not when it holds no such upload of the owner, or a
	 *         request keeps writing it
	 */
	public boolean deleteUpload(String owner, String uploadId)
	{
		ResumableUpload upload = find(uploadId, owner);
		return upload != null && delete(upload);
	}

	/**
	 * @param id
	 *            the id of an upload
	 * @param owner
	 *            an owner
	 * @return the upload of the id if it belongs to the owner, {@code null} otherwise
	 */
	public ResumableUpload find(String id, String owner)
	{
		if (id == null || owner == null || !NAME_PATTERN.matcher(id).matches())
		{
			return null;
		}
		ResumableUpload upload = uploads.get(id);
		return upload != null && upload.getOwner().equals(owner) ? upload : null;
	}

	/**
	 * Deletes the uploads a session owns, the HTTP session having ended: at once, or once the
	 * request writing one is done. The uploads of another owner, the signed-in user for example,
	 * outlive it.
	 *
	 * @param sessionId
	 *            the id of the session
	 */
	public void endSession(String sessionId)
	{
		for (ResumableUpload upload : uploadsOf(sessionId))
		{
			if (upload.isEndingWithSession())
			{
				end(upload);
			}
		}
		synchronized (this)
		{
			storedFilesByOwner.remove(sessionId);
		}
	}

	/**
	 * Deletes the uploads the client sent nothing to for longer than their expiry, and those that
	 * ended while a request wrote them, but not those a request is writing. The requests do so
	 * themselves at most every {@link #getExpiryCheckInterval()}.
	 */
	public void deleteExpired()
	{
		deleteExpired(true);
	}

	/**
	 * @return the bytes held by the unfinished uploads, and reserved for the chunks arriving
	 */
	public long getHeldBytes()
	{
		return heldBytes.get();
	}

	/**
	 * Deletes all the uploads and their files, as the application stops, those a request writes
	 * once it is done, and then {@link IUploadsTracker#destroy() destroys} the tracker, once every
	 * request telling it something is done: it hears nothing afterwards.
	 */
	public void destroy()
	{
		new ArrayList<>(uploads.values()).forEach(this::end);
		deleteFiles();
		Lock destroying = tracking.writeLock();
		destroying.lock();
		try
		{
			destroyed = true;
		}
		finally
		{
			destroying.unlock();
		}
		try
		{
			getUploadsTracker().destroy();
		}
		catch (RuntimeException e)
		{
			LOG.warn("The tracker of the uploads failed as the registry was destroyed", e);
		}
	}

	/**
	 * An event of an upload, for the tracker.
	 */
	@FunctionalInterface
	interface UploadEvent
	{
		void tell(IUploadsTracker tracker, String context, TrackedUpload upload);
	}

	/**
	 * Tells the tracker of an event of an upload, logging what it throws, unless the tracker is
	 * destroyed or being destroyed.
	 */
	void track(ResumableUpload upload, UploadEvent event)
	{
		Lock telling = tracking.readLock();
		telling.lock();
		try
		{
			if (destroyed)
			{
				return;
			}
			event.tell(getUploadsTracker(), upload.getContext(), TrackedUpload.of(upload));
		}
		catch (RuntimeException e)
		{
			LOG.warn("The tracker of the uploads failed on {}", upload, e);
		}
		finally
		{
			telling.unlock();
		}
	}

	/**
	 * @return the uploads of an owner, finished or not
	 */
	private List<ResumableUpload> uploadsOf(String owner)
	{
		Set<ResumableUpload> own = uploadsByOwner.get(owner);
		return own != null ? List.copyOf(own) : List.of();
	}

	/**
	 * Creates an upload, unless it breaks a limit.
	 *
	 * @return the upload, whose lock the current thread holds from before other requests and the
	 *         end of its session could find it: it is to tell the tracker and let go of it
	 * @throws Refusal
	 *             when it breaks a limit
	 */
	synchronized ResumableUpload create(String owner, boolean endingWithSession, UploadGrant grant,
		long length, Map<String, String> metadata) throws Refusal
	{
		if (length > Math.min(getMaxFileSize(), grant.fileMaxSize()))
		{
			throw new Refusal(413, TusHandler.UPLOAD_TOO_LARGE);
		}
		List<ResumableUpload> own = uploadsOf(owner).stream()
			.filter(upload -> !upload.isStored())
			.toList();
		if (own.size() >= getMaxUploadsPerOwner())
		{
			throw new Refusal(403, TusHandler.TOO_MANY_UPLOADS);
		}
		long ownBytes = own.stream().mapToLong(ResumableUpload::getLength).sum();
		if (ownBytes + length > getMaxBytesPerOwner())
		{
			throw new Refusal(413, TusHandler.TOO_MUCH);
		}
		List<StoredFile> stored = storedFilesByOwner.getOrDefault(owner, new ArrayList<>());
		stored.removeIf(this::isPast);
		long storedBytes = stored.stream().mapToLong(StoredFile::length).sum();
		if (own.size() + stored.size() >= getMaxStoredFilesPerOwner() ||
			ownBytes + storedBytes + length > getMaxStoredBytesPerOwner())
		{
			throw new Refusal(429, TusHandler.STORED_LIMIT);
		}
		if (!mayHold(heldBytes.get() + length) || !hasRoom(length) || !mayStoreAnotherFile())
		{
			throw new Refusal(507, TusHandler.NO_ROOM);
		}
		byte[] random = new byte[16];
		RANDOM.nextBytes(random);
		String id = HexFormat.of().formatHex(random);
		try
		{
			Path file = Files.createFile(folder.resolve(id), ownerOnly("rw-------"));
			ResumableUpload upload = new ResumableUpload(id, owner, grant.context(),
				endingWithSession, grant.uploadFieldId(), length, metadata, file, now());
			upload.lock.lock();
			uploads.put(id, upload);
			uploadsByOwner.compute(owner, (key, known) -> {
				Set<ResumableUpload> all = known != null ? known : ConcurrentHashMap.newKeySet();
				all.add(upload);
				return all;
			});
			return upload;
		}
		catch (IOException e)
		{
			LOG.warn("Could not create the file of an upload in {}", folder, e);
			throw new Refusal(507, TusHandler.NO_ROOM);
		}
	}

	/**
	 * @return whether the limits of all owners together let the unfinished uploads hold a number of
	 *         bytes beside the files stored
	 */
	private boolean mayHold(long bytes)
	{
		dropPast();
		if (totalStoredBytes + bytes > getMaxTotalStoredBytes())
		{
			warnOfTotalLimit("maxTotalStoredBytes", getMaxTotalStoredBytes());
			return false;
		}
		return bytes <= getMaxTotalBytes();
	}

	/**
	 * @return whether the limit of all owners together lets an upload be created beside the
	 *         unfinished ones and the files stored
	 */
	private boolean mayStoreAnotherFile()
	{
		long unfinished = uploads.values().stream().filter(upload -> !upload.isStored()).count();
		if (unfinished + storedFiles.size() >= getMaxTotalStoredFiles())
		{
			warnOfTotalLimit("maxTotalStoredFiles", getMaxTotalStoredFiles());
			return false;
		}
		return true;
	}

	/**
	 * Logs that a limit of all owners together refuses uploads, at most once for each limit in
	 * {@link #getStoredLimitPeriod()}.
	 */
	private void warnOfTotalLimit(String setting, long limit)
	{
		Instant now = now();
		Instant last = totalLimitWarnings.get(setting);
		if (last == null || !last.plus(getStoredLimitPeriod()).isAfter(now))
		{
			totalLimitWarnings.put(setting, now);
			warn("Refused an upload: it does not fit within " + setting + " of " + limit +
				" for all users together in " + getStoredLimitPeriod());
		}
	}

	void warn(String message)
	{
		LOG.warn(message);
	}

	/**
	 * Drops the files stored too long ago to count against the limits of all owners together.
	 */
	private void dropPast()
	{
		while (!storedFiles.isEmpty() && isPast(storedFiles.element()))
		{
			totalStoredBytes -= storedFiles.remove().length();
		}
	}

	/**
	 * @return whether the disk of the folder has room for more bytes beside those reserved, leaving
	 *         free the space it has to
	 */
	private boolean hasRoom(long bytes)
	{
		try
		{
			createFolder();
			// read first: bytes written meanwhile are counted twice, never missed
			long unwritten = unwrittenBytes.get();
			return usableSpace() - unwritten - bytes >= getMinFreeSpace();
		}
		catch (IOException e)
		{
			return false;
		}
	}

	/**
	 * @return the space on the disk of the folder the uploads could take, in bytes
	 */
	long usableSpace() throws IOException
	{
		return Files.getFileStore(folder).getUsableSpace();
	}

	/**
	 * Reserves room for bytes of an upload about to arrive, unless they would break a limit of all
	 * owners together or leave too little space on the disk. As they arrive, they are
	 * {@link #written(long) written}, and the rest is {@link #release(long) released}.
	 *
	 * @param bytes
	 *            the number of bytes
	 * @return whether there is room for them
	 */
	synchronized boolean reserve(long bytes)
	{
		if (!mayHold(heldBytes.get() + bytes) || !hasRoom(bytes))
		{
			return false;
		}
		heldBytes.addAndGet(bytes);
		unwrittenBytes.addAndGet(bytes);
		return true;
	}

	/**
	 * Takes note that reserved bytes are on the disk now, where the usable space no longer includes
	 * them.
	 *
	 * @param bytes
	 *            the number of bytes
	 */
	void written(long bytes)
	{
		unwrittenBytes.addAndGet(-bytes);
	}

	/**
	 * Gives back room reserved for bytes that did not arrive.
	 *
	 * @param bytes
	 *            the number of bytes
	 */
	void release(long bytes)
	{
		unwrittenBytes.addAndGet(-bytes);
		heldBytes.addAndGet(-bytes);
	}

	/**
	 * Hands the whole file of an upload to the receiver, for an upload field.
	 *
	 * @param upload
	 *            the upload, whose lock the current thread holds
	 * @param uploadFieldId
	 *            the id of the field
	 */
	void store(ResumableUpload upload, String uploadFieldId)
	{
		String name = Objects.requireNonNull(receiver.receive(upload, uploadFieldId),
			"the name the receiver stored the file under");
		upload.deleteFile();
		// at once, so that create() counts the file at every moment, as unfinished or as stored
		synchronized (this)
		{
			Instant now = now();
			upload.stored(uploadFieldId, name, now);
			heldBytes.addAndGet(-upload.getOffset());
			StoredFile file = new StoredFile(upload.getLength(), now);
			storedFiles.add(file);
			totalStoredBytes += file.length();
			// the end of its session dropped the files of the owner, or is about to
			if (!upload.isEnding())
			{
				storedFilesByOwner.computeIfAbsent(upload.getOwner(), key -> new ArrayList<>())
					.add(file);
			}
		}
		track(upload, IUploadsTracker::onStored);
		forgetOldStored(upload.getOwner());
	}

	/**
	 * Forgets the oldest uploads of an owner whose file went to the receiver, beyond as many as the
	 * owner has unfinished ones at most.
	 */
	private void forgetOldStored(String owner)
	{
		List<ResumableUpload> stored = uploadsOf(owner).stream()
			.filter(ResumableUpload::isStored)
			.sorted(Comparator.comparing(ResumableUpload::getTouched))
			.toList();
		for (int index = 0; index < stored.size() - getMaxUploadsPerOwner(); index++)
		{
			forgetUnlessWritten(stored.get(index));
		}
	}

	/**
	 * Deletes an upload and its bytes, waiting a moment for a request writing them.
	 *
	 * @return whether it was deleted: not while a request keeps writing it
	 */
	boolean delete(ResumableUpload upload)
	{
		try
		{
			if (!upload.lock.tryLock(getLockTimeout().toMillis(), TimeUnit.MILLISECONDS))
			{
				return false;
			}
		}
		catch (InterruptedException e)
		{
			Thread.currentThread().interrupt();
			return false;
		}
		try
		{
			forget(upload);
			return true;
		}
		finally
		{
			upload.lock.unlock();
		}
	}

	/**
	 * Forgets an upload and deletes its bytes.
	 *
	 * @param upload
	 *            the upload, whose lock the current thread holds
	 */
	private void forget(ResumableUpload upload)
	{
		if (uploads.remove(upload.getId(), upload))
		{
			upload.forget();
			uploadsByOwner.computeIfPresent(upload.getOwner(), (key, own) -> {
				own.remove(upload);
				return own.isEmpty() ? null : own;
			});
			if (!upload.isStored())
			{
				heldBytes.addAndGet(-upload.getOffset());
			}
			track(upload, IUploadsTracker::onDeleted);
		}
		upload.deleteFile();
	}

	/**
	 * Forgets an upload unless a request writes it.
	 */
	private void forgetUnlessWritten(ResumableUpload upload)
	{
		if (upload.lock.tryLock())
		{
			try
			{
				forget(upload);
			}
			finally
			{
				upload.lock.unlock();
			}
		}
	}

	/**
	 * Deletes an upload whose owner ended, or all of them as the registry is destroyed: at once, or
	 * once the request writing it is done, see {@link #endIfEnding(ResumableUpload)}.
	 */
	private void end(ResumableUpload upload)
	{
		upload.end();
		forgetUnlessWritten(upload);
	}

	/**
	 * Deletes an upload that ended while a request wrote it, once that request let go of it.
	 *
	 * @param upload
	 *            the upload, whose lock the current thread no longer holds
	 */
	void endIfEnding(ResumableUpload upload)
	{
		if (upload.isEnding())
		{
			forgetUnlessWritten(upload);
		}
	}

	/**
	 * Deletes the uploads the client sent nothing to for longer than the expiry, and those that
	 * ended while a request wrote them, at most once every {@link #getExpiryCheckInterval()} unless
	 * forced, but not those a request is writing.
	 *
	 * @param force
	 *            whether to look now, however recently it looked
	 */
	void deleteExpired(boolean force)
	{
		Instant now = now();
		if (!force && swept.plus(getExpiryCheckInterval()).isAfter(now))
		{
			return;
		}
		swept = now;
		for (ResumableUpload upload : new ArrayList<>(uploads.values()))
		{
			if (upload.isEnding() || !expiresAt(upload).isAfter(now))
			{
				forgetUnlessWritten(upload);
			}
		}
		synchronized (this)
		{
			dropPast();
			storedFilesByOwner.values().removeIf(files -> {
				files.removeIf(this::isPast);
				return files.isEmpty();
			});
		}
	}

	/**
	 * @return whether a file was stored too long ago to count against the limits
	 */
	private boolean isPast(StoredFile file)
	{
		return !file.stored().plus(getStoredLimitPeriod()).isAfter(now());
	}

	/**
	 * @return when an upload expires, unless the client sends something
	 */
	Instant expiresAt(ResumableUpload upload)
	{
		Duration kept = upload.isEndingWithSession() ? getExpiry() : getOwnerExpiry();
		Duration shorter = upload.isStored() ? getStoredExpiry()
			: upload.receivedNothing() ? getEmptyExpiry() : null;
		if (shorter != null && shorter.compareTo(kept) < 0)
		{
			kept = shorter;
		}
		return upload.getTouched().plus(kept);
	}

	/**
	 * @return the number of uploads the registry holds, finished or not, of all owners
	 */
	public int size()
	{
		return uploads.size();
	}

	/**
	 * Deletes the files of uploads in the folder, but not those of the uploads a request still
	 * writes: the request deletes them once it is done.
	 */
	private void deleteFiles()
	{
		if (!Files.isDirectory(folder))
		{
			return;
		}
		try (Stream<Path> files = Files.list(folder))
		{
			for (Path file : files.filter(path -> {
				String name = path.getFileName().toString();
				return NAME_PATTERN.matcher(name).matches() && !uploads.containsKey(name);
			}).toList())
			{
				Files.deleteIfExists(file);
			}
		}
		catch (IOException e)
		{
			LOG.warn("Could not delete the files of resumable uploads in {}", folder, e);
		}
	}

	/**
	 * Creates the folder unless it exists, accessible to its owner only. Missing parents get the
	 * default permissions.
	 */
	private void createFolder() throws IOException
	{
		if (!Files.isDirectory(folder))
		{
			Files.createDirectories(folder.toAbsolutePath().normalize().getParent());
			Files.createDirectories(folder, ownerOnly("rwx------"));
		}
	}

	/**
	 * @return the permissions as an attribute for a new file or folder, none unless the file system
	 *         is a POSIX one
	 */
	private FileAttribute<?>[] ownerOnly(String permissions)
	{
		if (!folder.getFileSystem().supportedFileAttributeViews().contains("posix"))
		{
			return new FileAttribute<?>[0];
		}
		return new FileAttribute<?>[] {
			PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString(permissions)) };
	}

	private static void positive(boolean condition, String message)
	{
		if (!condition)
		{
			throw new IllegalArgumentException(message);
		}
	}

	/**
	 * The tracker by default: it keeps nothing, and lists the unfinished uploads the registry holds
	 * and deletes them.
	 */
	private final class HeldUploads implements IUploadsTracker
	{
		@Override
		public List<TrackedUpload> getUploads(String context, String owner)
		{
			return UploadRegistry.this.getUploads(context, owner);
		}

		@Override
		public void delete(String context, String owner, String uploadId)
		{
			deleteUpload(owner, uploadId);
		}
	}

	/**
	 * A file that went to the receiver: its length and when it did.
	 */
	private record StoredFile(long length, Instant stored)
	{
	}

	/**
	 * A limit an upload breaks: the status the client is told, and the key of the error.
	 */
	static final class Refusal extends Exception
	{
		private static final long serialVersionUID = 1L;

		final int status;

		final String error;

		Refusal(int status, String error)
		{
			super(error, null, false, false);
			this.status = status;
			this.error = error;
		}
	}
}
