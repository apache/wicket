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
package org.apache.wicket.upload.resumable;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

import org.apache.wicket.Application;
import org.apache.wicket.IApplicationListener;
import org.apache.wicket.Session;
import org.apache.wicket.markup.html.form.upload.FileUpload;
import org.apache.wicket.markup.html.form.upload.resource.FolderUploadsFileManager;
import org.apache.wicket.markup.html.form.upload.resource.IUploadsFileManager;
import org.apache.wicket.request.cycle.RequestCycle;
import org.apache.wicket.request.resource.IResource;
import org.apache.wicket.request.resource.ResourceReference;
import org.apache.wicket.tus.HmacGrantSigner;
import org.apache.wicket.tus.IUploadGrantSigner;
import org.apache.wicket.tus.IUploadReceiver;
import org.apache.wicket.tus.IUploadsTracker;
import org.apache.wicket.tus.ResumableUpload;
import org.apache.wicket.tus.TrackedUpload;
import org.apache.wicket.tus.TusHandler;
import org.apache.wicket.tus.UploadGrant;
import org.apache.wicket.tus.UploadRegistry;
import org.apache.wicket.util.lang.Args;
import org.apache.wicket.util.lang.Bytes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The resource {@link ResumableUploadToResourceField} sends its files to, in chunks, over the
 * open <a href="https://tus.io/protocols/resumable-upload">tus protocol 1.0</a>: the browser
 * creates an upload ({@code POST}), appends chunks to it ({@code PATCH}), asks how many bytes the
 * server holds after a pause, a broken connection or a reload of the page ({@code HEAD}) and may
 * delete it ({@code DELETE}). Once the server holds the whole file, it goes to the
 * {@link IUploadsFileManager}, as the files sent to a
 * {@link org.apache.wicket.markup.html.form.upload.resource.FileUploadResourceReference} do, and
 * the field hears of it as of those.
 * <p>
 * The application mounts it once, in {@code init()}:
 *
 * <pre>
 * mountResource("/resumable-uploads",
 * 	new ResumableUploadResourceReference(new FolderUploadsFileManager(folder)));
 * </pre>
 *
 * Each upload gets a random name below that path. The bytes received go into files of their own in
 * a folder, {@link #getFolder()}, until the file is whole. What the server knows of the uploads is
 * kept in memory.
 * <p>
 * Every request carries the id of the upload field, the context of its uploads and the size of each
 * of its files at most, its grant, signed by the field with the
 * {@link #setGrantSigner(IUploadGrantSigner) signer of the grants}, so the browser cannot change
 * them. Each request for an upload is held to the grant it carries: the upload has to be one of its
 * context, and its file no larger than the grant allows. An upload belongs to an owner,
 * {@link #getCurrentOwner()}: by default the HTTP session that created it, so that the requests of
 * another session are told there is no such upload, and a request without a session creates none.
 * The grant is made for the owner of the page that rendered it, and refused to any other. An
 * application whose users sign in can make an upload belong to its user instead, and outlive the
 * session: once the user is back, in a new session, the field offers to go on with it. The signer's
 * key decides whether a page rendered in the earlier session can go on too: by default the key is
 * one of the session, so the page has to be loaded again; with a key of the application,
 * {@link HmacGrantSigner}, the page goes on as long as its grant has not
 * {@link #setGrantExpiry(Duration) expired}. A request without the header {@code Tus-Resumable} is
 * refused, which a form of another site cannot send without asking the browser first.
 * <p>
 * An {@link #setUploadsTracker(IUploadsTracker) uploads tracker} hears of each upload created, of
 * its bytes, of its file stored and of its end, and lists the uploads of an owner: a field offers
 * those to go on with in a later session, on a page of their own or in a step of a wizard, wherever
 * they started.
 * <p>
 * The server keeps no more than it is allowed to:
 * <ul>
 * <li>a file larger than the field allows, or larger than {@link #setMaxFileSize(Bytes)}, is
 * refused as the browser creates its upload, before a byte is sent;</li>
 * <li>an owner, a session by default, has at most {@link #setMaxUploadsPerOwner(int)} uploads
 * running at once, their files at most {@link #setMaxBytesPerOwner(Bytes)} together;</li>
 * <li>an owner stores at most {@link #setMaxStoredFilesPerOwner(int)} files, of at most
 * {@link #setMaxStoredBytesPerOwner(Bytes)} together, in {@link #setStoredLimitPeriod(Duration)},
 * its unfinished uploads included;</li>
 * <li>all owners together store at most {@link #setMaxTotalStoredBytes(Bytes)} in the same period,
 * the bytes received of their unfinished uploads included, and at most
 * {@link #setMaxTotalStoredFiles(int)} files when that is set;</li>
 * <li>the bytes received of the uploads of all owners together are at most
 * {@link #setMaxTotalBytes(Bytes)}, and leave at least {@link #setMinFreeSpace(Bytes)} free on the
 * disk: they are counted as they arrive, so that uploads created and never sent take no room from
 * the others;</li>
 * <li>a request carries at most {@link #setMaxChunkSize(Bytes)}, which has to be less than a proxy
 * in front of the server lets through;</li>
 * <li>an upload the browser sent nothing to for {@link #setExpiry(Duration)} is deleted, one that
 * belongs to an owner other than its session for {@link #setOwnerExpiry(Duration)}, one that
 * received no bytes yet for {@link #setEmptyExpiry(Duration)}, one whose file went to the file
 * manager for {@link #setStoredExpiry(Duration)}, and so are the uploads a session owns when it
 * ends, and all of them when the application stops; the requests look for those at most every
 * {@link #setExpiryCheckInterval(Duration)};</li>
 * <li>the header {@code Upload-Metadata} has at most {@link #setMaxMetadataLength(int)}
 * characters and {@link #setMaxMetadataPairs(int)} pairs.</li>
 * </ul>
 * <p>
 * The reference does not delete the files that went to the file manager: the application has to
 * remove those it does not use, the files of a form that was never submitted for example.
 * <p>
 * Wicket's filter answers {@code OPTIONS} itself, so the server does not announce its version and
 * extensions that way; tus clients do not need to ask. A proxy refusing {@code PATCH} or
 * {@code DELETE} is passed by a {@code POST} naming the method in {@code X-HTTP-Method-Override},
 * which the field sends when it is
 * {@link ResumableUploadToResourceField#setOverridingMethod(boolean) overriding the method}.
 * <p>
 * The protocol, the uploads and their limits are those of the module {@code wicket-tus}, which
 * needs no Wicket: the reference adapts its {@link TusHandler} and {@link UploadRegistry} to the
 * application, its sessions and its {@link IUploadsFileManager}. Its settings are those of the
 * registry, which its setters pass them to and its getters, final, read them from: a limit taken
 * from the configuration of the application is set as the application starts. The registry, and
 * so the uploads, live in memory for as long as the application: a copy of the reference made by
 * serializing it has none.
 * <p>
 * It belongs to the experimental module {@code wicket-resumable-upload}, whose API may still change.
 *
 * @see ResumableUploadToResourceField
 * @since 12.0.0
 */
public class ResumableUploadResourceReference extends ResourceReference
{
	private static final long serialVersionUID = 1L;

	private static final Logger LOG = LoggerFactory.getLogger(
		ResumableUploadResourceReference.class);

	/** The name the reference is registered under. */
	public static final String NAME = "resumable-uploads";

	/**
	 * The header of the answer that completes an upload, and of a {@code HEAD} after it: the name
	 * the file manager stored the file under.
	 */
	public static final String FILE_NAME_HEADER = TusHandler.FILE_NAME_HEADER;

	/** The header of a refusal: the resource key of its error. */
	public static final String ERROR_HEADER = TusHandler.ERROR_HEADER;

	/** The size of a file at most, by default. */
	public static final Bytes DEFAULT_MAX_FILE_SIZE = Bytes.bytes(
		UploadRegistry.DEFAULT_MAX_FILE_SIZE);

	/** The size of a request at most, by default. */
	public static final Bytes DEFAULT_MAX_CHUNK_SIZE = Bytes.bytes(
		UploadRegistry.DEFAULT_MAX_CHUNK_SIZE);

	/** How long an upload is kept without news of the browser, by default. */
	public static final Duration DEFAULT_EXPIRY = UploadRegistry.DEFAULT_EXPIRY;

	/**
	 * How long an upload that received no bytes yet is kept without news of the browser, by
	 * default.
	 */
	public static final Duration DEFAULT_EMPTY_EXPIRY = UploadRegistry.DEFAULT_EMPTY_EXPIRY;

	/** The number of uploads an owner has running at once at most, by default. */
	public static final int DEFAULT_MAX_UPLOADS_PER_OWNER =
		UploadRegistry.DEFAULT_MAX_UPLOADS_PER_OWNER;

	/** The number of files an owner stores in a period of time at most, by default. */
	public static final int DEFAULT_MAX_STORED_FILES_PER_OWNER =
		UploadRegistry.DEFAULT_MAX_STORED_FILES_PER_OWNER;

	/** The size of the files an owner stores in a period of time together at most, by default. */
	public static final Bytes DEFAULT_MAX_STORED_BYTES_PER_OWNER = Bytes.bytes(
		UploadRegistry.DEFAULT_MAX_STORED_BYTES_PER_OWNER);

	/** The period of time the limits of the files stored hold for, by default. */
	public static final Duration DEFAULT_STORED_LIMIT_PERIOD =
		UploadRegistry.DEFAULT_STORED_LIMIT_PERIOD;

	/** The space left free on the disk, by default. */
	public static final Bytes DEFAULT_MIN_FREE_SPACE = Bytes.bytes(
		UploadRegistry.DEFAULT_MIN_FREE_SPACE);

	/** How often, at most, the requests look for uploads that expired, by default. */
	public static final Duration DEFAULT_EXPIRY_CHECK_INTERVAL =
		UploadRegistry.DEFAULT_EXPIRY_CHECK_INTERVAL;

	/** How long a request waits for another one writing the same upload, by default. */
	public static final Duration DEFAULT_LOCK_TIMEOUT = UploadRegistry.DEFAULT_LOCK_TIMEOUT;

	/** The length of the header {@code Upload-Metadata} at most, by default. */
	public static final int DEFAULT_MAX_METADATA_LENGTH =
		UploadRegistry.DEFAULT_MAX_METADATA_LENGTH;

	/** The number of pairs in the header {@code Upload-Metadata} at most, by default. */
	public static final int DEFAULT_MAX_METADATA_PAIRS = UploadRegistry.DEFAULT_MAX_METADATA_PAIRS;

	private final IUploadsFileManager fileManager;

	private final File folder;

	private final boolean ownFolder;

	private final transient Registry registry;

	private final AtomicBoolean listening = new AtomicBoolean();

	/**
	 * Creates the reference, keeping the bytes of unfinished uploads in a new folder in the
	 * temporary folder of the JVM, which is deleted when the application stops.
	 *
	 * @param fileManager
	 *            where the files go once they are whole, a {@link FolderUploadsFileManager} for
	 *            example
	 */
	public ResumableUploadResourceReference(IUploadsFileManager fileManager)
	{
		this(fileManager, newTemporaryFolder(), true);
	}

	/**
	 * Creates the reference.
	 *
	 * @param fileManager
	 *            where the files go once they are whole, a {@link FolderUploadsFileManager} for
	 *            example
	 * @param folder
	 *            the folder of the bytes of unfinished uploads, which holds nothing else: the
	 *            files the uploads of an earlier run left there are deleted
	 */
	public ResumableUploadResourceReference(IUploadsFileManager fileManager, File folder)
	{
		this(fileManager, folder, false);
	}

	private ResumableUploadResourceReference(IUploadsFileManager fileManager, File folder,
		boolean ownFolder)
	{
		super(ResumableUploadResourceReference.class, NAME);
		this.fileManager = Args.notNull(fileManager, "fileManager");
		this.folder = Args.notNull(folder, "folder");
		this.ownFolder = ownFolder;
		registry = new Registry();
	}

	private static File newTemporaryFolder()
	{
		try
		{
			return Files.createTempDirectory("wicket-resumable-uploads").toFile();
		}
		catch (IOException e)
		{
			throw new IllegalStateException("Could not create a folder for resumable uploads", e);
		}
	}

	/**
	 * @return the reference mounted in the application of the current thread
	 * @throws IllegalStateException
	 *             when the application mounted none
	 */
	public static ResumableUploadResourceReference getInstance()
	{
		ResourceReference reference = Application.get()
			.getResourceReferenceRegistry()
			.getResourceReference(ResumableUploadResourceReference.class, NAME, null, null, null,
				false, false);
		if (reference instanceof ResumableUploadResourceReference resumable)
		{
			return resumable;
		}
		throw new IllegalStateException("No " + ResumableUploadResourceReference.class.getName() +
			" is mounted: mount one in the init() of the application");
	}

	@Override
	public IResource getResource()
	{
		return new ResumableUploadResource(this);
	}

	/**
	 * @return the protocol over the uploads of the reference
	 */
	TusHandler getHandler()
	{
		return new TusHandler(registry);
	}

	/**
	 * Creates the query that a client other than {@link ResumableUploadToResourceField}, any tus
	 * client, adds to the URL of each of its requests: the id its files are stored under and the
	 * size of each file at most, signed with the {@link #setGrantSigner(IUploadGrantSigner) signer
	 * of the grants} for the {@link #getCurrentOwner() current owner}, so the client cannot change
	 * them, nor hand them to another owner, and valid for {@link #getGrantExpiry()}. Once a file is
	 * whole, the answer tells the name it was stored under in the header {@value #FILE_NAME_HEADER},
	 * which the client hands back to the application, for it to find the file with
	 * {@code getFileManager().getFile(uploadFieldId, name)}. Create the query in a request of the
	 * owner, as for a page.
	 * <p>
	 * The id has to be unique in the application and must not come from the browser. The name the
	 * client hands back does: the application has to check that the id is one it gave the
	 * client's session.
	 *
	 * @param uploadFieldId
	 *            the id the files are stored under
	 * @param fileMaxSize
	 *            the size of each file at most; {@link #getMaxFileSize()} holds too
	 * @return the query, without its {@code ?}
	 */
	public String newQuery(String uploadFieldId, Bytes fileMaxSize)
	{
		return newQuery(uploadFieldId, null, fileMaxSize);
	}

	/**
	 * Creates the query of {@link #newQuery(String, Bytes)}, for the uploads of a context, see
	 * {@link ResumableUploadToResourceField#setUploadContext(String)}.
	 *
	 * @param uploadFieldId
	 *            the id the files are stored under
	 * @param context
	 *            the part of the application the uploads belong to, {@code null} for none
	 * @param fileMaxSize
	 *            the size of each file at most; {@link #getMaxFileSize()} holds too
	 * @return the query, without its {@code ?}
	 */
	public String newQuery(String uploadFieldId, String context, Bytes fileMaxSize)
	{
		Args.notEmpty(uploadFieldId, "uploadFieldId");
		Args.notNull(fileMaxSize, "fileMaxSize");
		return registry.newQuery(uploadFieldId, context, fileMaxSize.bytes(), getCurrentOwner());
	}

	/**
	 * @return where the files go once they are whole
	 */
	public IUploadsFileManager getFileManager()
	{
		return fileManager;
	}

	/**
	 * @return the folder of the bytes of unfinished uploads
	 */
	public File getFolder()
	{
		return folder;
	}

	/**
	 * @return the size of a file at most
	 */
	public final Bytes getMaxFileSize()
	{
		return Bytes.bytes(registry.getMaxFileSize());
	}

	/**
	 * Sets the size of a file at most, for all fields: the limits of a field can only be lower.
	 *
	 * @param maxFileSize
	 *            the size, {@link #DEFAULT_MAX_FILE_SIZE} by default
	 * @return {@code this}
	 */
	public ResumableUploadResourceReference setMaxFileSize(Bytes maxFileSize)
	{
		registry.setMaxFileSize(bytesOf(maxFileSize, "maxFileSize"));
		return this;
	}

	/**
	 * @return the number of bytes a request carries at most
	 */
	public final Bytes getMaxChunkSize()
	{
		return Bytes.bytes(registry.getMaxChunkSize());
	}

	/**
	 * @param maxChunkSize
	 *            the number of bytes a request carries at most, {@link #DEFAULT_MAX_CHUNK_SIZE} by
	 *            default
	 * @return {@code this}
	 */
	public ResumableUploadResourceReference setMaxChunkSize(Bytes maxChunkSize)
	{
		registry.setMaxChunkSize(bytesOf(maxChunkSize, "maxChunkSize"));
		return this;
	}

	/**
	 * @return the number of uploads an owner, a session by default, has running at once at most
	 */
	public final int getMaxUploadsPerOwner()
	{
		return registry.getMaxUploadsPerOwner();
	}

	/**
	 * Sets the number of unfinished uploads an owner, a session by default, has at once at most.
	 * The reference remembers as many uploads of the owner whose file went to the file manager, for
	 * a browser asking how they ended, and forgets the oldest of them beyond.
	 *
	 * @param maxUploadsPerOwner
	 *            the number, {@link #DEFAULT_MAX_UPLOADS_PER_OWNER} by default
	 * @return {@code this}
	 */
	public ResumableUploadResourceReference setMaxUploadsPerOwner(int maxUploadsPerOwner)
	{
		registry.setMaxUploadsPerOwner(maxUploadsPerOwner);
		return this;
	}

	/**
	 * @return the size of the unfinished uploads of an owner, a session by default, together at
	 *         most
	 */
	public final Bytes getMaxBytesPerOwner()
	{
		return Bytes.bytes(registry.getMaxBytesPerOwner());
	}

	/**
	 * @param maxBytesPerOwner
	 *            the size of the unfinished uploads of an owner, a session by default, together
	 *            at most; four times
	 *            {@link #getMaxFileSize()} by default, which {@code null} restores
	 * @return {@code this}
	 */
	public ResumableUploadResourceReference setMaxBytesPerOwner(Bytes maxBytesPerOwner)
	{
		registry.setMaxBytesPerOwner(maxBytesPerOwner != null ? maxBytesPerOwner.bytes() : null);
		return this;
	}

	/**
	 * @return the number of files an owner, a session by default, stores in
	 *         {@link #getStoredLimitPeriod()} at most
	 */
	public final int getMaxStoredFilesPerOwner()
	{
		return registry.getMaxStoredFilesPerOwner();
	}

	/**
	 * Sets the number of files an owner, a session by default, stores in
	 * {@link #setStoredLimitPeriod(Duration)} at most, empty ones included. A file counts once it
	 * went to the file manager, whatever becomes of it afterwards. The unfinished uploads of the
	 * owner count too, so that uploads running at once do not exceed the limit together.
	 * {@link Integer#MAX_VALUE} sets no limit.
	 *
	 * @param maxStoredFilesPerOwner
	 *            the number, {@link #DEFAULT_MAX_STORED_FILES_PER_OWNER} by default
	 * @return {@code this}
	 */
	public ResumableUploadResourceReference setMaxStoredFilesPerOwner(int maxStoredFilesPerOwner)
	{
		registry.setMaxStoredFilesPerOwner(maxStoredFilesPerOwner);
		return this;
	}

	/**
	 * @return the size of the files an owner, a session by default, stores in
	 *         {@link #getStoredLimitPeriod()} together at most
	 */
	public final Bytes getMaxStoredBytesPerOwner()
	{
		return Bytes.bytes(registry.getMaxStoredBytesPerOwner());
	}

	/**
	 * Sets the size of the files an owner, a session by default, stores in
	 * {@link #setStoredLimitPeriod(Duration)} together at most, counted as for
	 * {@link #setMaxStoredFilesPerOwner(int)}. {@link Bytes#MAX} sets no limit.
	 *
	 * @param maxStoredBytesPerOwner
	 *            the size; {@link #DEFAULT_MAX_STORED_BYTES_PER_OWNER} by default, or
	 *            four times {@link #getMaxBytesPerOwner()} when that is more, which {@code null}
	 *            restores
	 * @return {@code this}
	 */
	public ResumableUploadResourceReference setMaxStoredBytesPerOwner(Bytes maxStoredBytesPerOwner)
	{
		registry.setMaxStoredBytesPerOwner(
			maxStoredBytesPerOwner != null ? maxStoredBytesPerOwner.bytes() : null);
		return this;
	}

	/**
	 * @return the number of files all owners together store in {@link #getStoredLimitPeriod()} at
	 *         most
	 */
	public final int getMaxTotalStoredFiles()
	{
		return registry.getMaxTotalStoredFiles();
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
	public ResumableUploadResourceReference setMaxTotalStoredFiles(int maxTotalStoredFiles)
	{
		registry.setMaxTotalStoredFiles(maxTotalStoredFiles);
		return this;
	}

	/**
	 * @return the size of the files all owners together store in {@link #getStoredLimitPeriod()} at
	 *         most
	 */
	public final Bytes getMaxTotalStoredBytes()
	{
		return Bytes.bytes(registry.getMaxTotalStoredBytes());
	}

	/**
	 * Sets the size of the files all owners together store in
	 * {@link #setStoredLimitPeriod(Duration)} at most, so that a client starting one session after
	 * the other, each an owner with limits of its own by default, is held to a limit too. A file
	 * still counts after its session ended, and the bytes received of the unfinished uploads count
	 * as they arrive. A chunk that does not fit is refused. The upload keeps what arrived, and the
	 * user can resume it when there is room again, unless it {@link #setExpiry(Duration) expired}
	 * by then. {@link Bytes#MAX} sets no limit.
	 *
	 * @param maxTotalStoredBytes
	 *            the size; ten times {@link #DEFAULT_MAX_STORED_BYTES_PER_OWNER} by default, or
	 *            ten times {@link #getMaxStoredBytesPerOwner()} when that is more, which
	 *            {@code null} restores
	 * @return {@code this}
	 */
	public ResumableUploadResourceReference setMaxTotalStoredBytes(Bytes maxTotalStoredBytes)
	{
		registry.setMaxTotalStoredBytes(
			maxTotalStoredBytes != null ? maxTotalStoredBytes.bytes() : null);
		return this;
	}

	/**
	 * @return the period of time the limits of the files stored hold for
	 */
	public final Duration getStoredLimitPeriod()
	{
		return registry.getStoredLimitPeriod();
	}

	/**
	 * Sets the period of time the limits of the files stored hold for, those of an owner,
	 * {@link #setMaxStoredFilesPerOwner(int)} and {@link #setMaxStoredBytesPerOwner(Bytes)}, and
	 * those of all owners together, {@link #setMaxTotalStoredFiles(int)} and
	 * {@link #setMaxTotalStoredBytes(Bytes)}: a file stops counting once it was stored that long
	 * ago, and for its owner also once the session that owns it ends. The text telling the user of
	 * the limits of an owner names the period in minutes, rounded up.
	 *
	 * @param storedLimitPeriod
	 *            the period, {@link #DEFAULT_STORED_LIMIT_PERIOD} by default
	 * @return {@code this}
	 */
	public ResumableUploadResourceReference setStoredLimitPeriod(Duration storedLimitPeriod)
	{
		registry.setStoredLimitPeriod(storedLimitPeriod);
		return this;
	}

	/**
	 * @return the bytes received of the unfinished uploads of all owners together at most
	 */
	public final Bytes getMaxTotalBytes()
	{
		return Bytes.bytes(registry.getMaxTotalBytes());
	}

	/**
	 * Sets the bytes received of the unfinished uploads of all owners together at most, so that
	 * many sessions together cannot take all the disk, short of {@link #getMinFreeSpace()}, from the
	 * uploads of the others. The bytes are counted as they arrive, not as an upload is created: an
	 * upload created and never sent takes no room. A file is refused at once when it would not fit
	 * now, and a chunk that does not fit is refused: the upload keeps what arrived, and the user
	 * resumes it later. {@link Bytes#MAX} sets no limit, but the bytes count against
	 * {@link #setMaxTotalStoredBytes(Bytes)} too.
	 *
	 * @param maxTotalBytes
	 *            the size; ten times {@link #getMaxBytesPerOwner()} by default, which
	 *            {@code null} restores
	 * @return {@code this}
	 */
	public ResumableUploadResourceReference setMaxTotalBytes(Bytes maxTotalBytes)
	{
		registry.setMaxTotalBytes(maxTotalBytes != null ? maxTotalBytes.bytes() : null);
		return this;
	}

	/**
	 * @return the space the uploads leave free on the disk of the folder, checked as each chunk
	 *         arrives
	 */
	public final Bytes getMinFreeSpace()
	{
		return Bytes.bytes(registry.getMinFreeSpace());
	}

	/**
	 * @param minFreeSpace
	 *            the space the uploads leave free on the disk of the folder,
	 *            {@link #DEFAULT_MIN_FREE_SPACE} by default
	 * @return {@code this}
	 */
	public ResumableUploadResourceReference setMinFreeSpace(Bytes minFreeSpace)
	{
		registry.setMinFreeSpace(bytesOf(minFreeSpace, "minFreeSpace"));
		return this;
	}

	/**
	 * @return how long an upload is kept without news of the browser
	 */
	public final Duration getExpiry()
	{
		return registry.getExpiry();
	}

	/**
	 * @param expiry
	 *            how long an upload is kept without news of the browser, {@link #DEFAULT_EXPIRY} by
	 *            default; the browser is told when its upload expires
	 * @return {@code this}
	 */
	public ResumableUploadResourceReference setExpiry(Duration expiry)
	{
		registry.setExpiry(expiry);
		return this;
	}

	/**
	 * @return how long an upload that belongs to an owner other than its session is kept without
	 *         news of the browser
	 */
	public final Duration getOwnerExpiry()
	{
		return registry.getOwnerExpiry();
	}

	/**
	 * Sets how long an upload that belongs to an owner other than its session, the signed-in user
	 * for example, see {@link #getCurrentOwner()}, is kept without news of the browser. Such an
	 * upload outlives its session, and the user may come back to it much later than to an upload of
	 * the session: a day rather than half an hour, for example.
	 *
	 * @param ownerExpiry
	 *            the expiry, {@code null} by default for {@link #getExpiry()}
	 * @return {@code this}
	 */
	public ResumableUploadResourceReference setOwnerExpiry(Duration ownerExpiry)
	{
		registry.setOwnerExpiry(ownerExpiry);
		return this;
	}

	/**
	 * @return how long an upload that received no bytes yet is kept without news of the browser
	 */
	public final Duration getEmptyExpiry()
	{
		return registry.getEmptyExpiry();
	}

	/**
	 * Sets how long an upload that received no bytes yet is kept without news of the browser, when
	 * that is shorter than its {@link #setExpiry(Duration) expiry}, so that uploads created and
	 * never sent do not count against the limits of their owner for long.
	 *
	 * @param emptyExpiry
	 *            the expiry, {@link #DEFAULT_EMPTY_EXPIRY} by default
	 * @return {@code this}
	 */
	public ResumableUploadResourceReference setEmptyExpiry(Duration emptyExpiry)
	{
		registry.setEmptyExpiry(emptyExpiry);
		return this;
	}

	/**
	 * @return how long an upload whose file went to the file manager is kept without news of the
	 *         browser, {@code null} for as long as an unfinished upload of its owner
	 */
	public final Duration getStoredExpiry()
	{
		return registry.getStoredExpiry();
	}

	/**
	 * Sets how long an upload whose file went to the file manager is kept without news of the
	 * browser, when that is shorter than its {@link #setExpiry(Duration) expiry}. It is kept only
	 * for a browser that lost the answer completing it and asks how it ended: one that comes back
	 * later is told there is no such upload, and sends the whole file again. Such an upload holds no
	 * bytes and counts against no limit of the unfinished uploads, and an owner keeps at most
	 * {@link #setMaxUploadsPerOwner(int) as many as it may run at once}, the oldest forgotten first,
	 * so by default it is kept as long as an unfinished upload of its owner, and a browser back
	 * after a connection lost for long still learns that its file was stored. How long its file
	 * counts against the limits of the files stored is up to
	 * {@link #setStoredLimitPeriod(Duration)}.
	 *
	 * @param storedExpiry
	 *            the expiry, {@code null} by default for that of an unfinished upload
	 * @return {@code this}
	 */
	public ResumableUploadResourceReference setStoredExpiry(Duration storedExpiry)
	{
		registry.setStoredExpiry(storedExpiry);
		return this;
	}

	/**
	 * @return what signs the grants of the fields and checks those the browser sends
	 */
	public final IUploadGrantSigner getGrantSigner()
	{
		return registry.getGrantSigner();
	}

	/**
	 * Sets what signs the grants of the fields, the id of a field and the limits of its uploads,
	 * and checks those the browser sends with each request. By default it is a
	 * {@link CryptFactoryGrantSigner}, the crypt of the application, whose key is one of the HTTP
	 * session unless the application configured another: a page can go on with its uploads as long
	 * as its session lives. An application whose uploads outlive the
	 * session, see {@link #getCurrentOwner()}, may sign with a key of its own, an
	 * {@link HmacGrantSigner}, so that a page rendered in an earlier session goes on with the
	 * uploads of its owner without being loaded again.
	 * <p>
	 * The uploads themselves are kept in memory and their bytes are deleted when the application
	 * stops: a key that outlives a restart does not let an upload outlive it.
	 *
	 * @param grantSigner
	 *            the signer
	 * @return {@code this}
	 */
	public ResumableUploadResourceReference setGrantSigner(IUploadGrantSigner grantSigner)
	{
		registry.setGrantSigner(grantSigner);
		return this;
	}

	/**
	 * @return how long after a page rendered the grant of its field lets the browser start uploads,
	 *         {@code null} when the grants do not expire
	 */
	public final Duration getGrantExpiry()
	{
		return registry.getGrantExpiry();
	}

	/**
	 * Sets how long after a page rendered the grant of its field lets the browser start uploads,
	 * and ask about those the server no longer has. An upload started goes on for as long as the
	 * server keeps it, see {@link #setExpiry(Duration)}, however long ago its page rendered: a
	 * long upload does not end with the grant. Once the grant has expired, the page has to be
	 * loaded again for new uploads. The expiry is sent along with the grant and signed with it.
	 * <p>
	 * By default a grant whose signer's key ends with the session, see
	 * {@link IUploadGrantSigner#isBoundToSession()}, does not expire: it holds as long as the
	 * session that rendered it. Any other expires after {@link #getOwnerExpiry()}, so that a page
	 * of an earlier session does not start uploads for its owner for ever.
	 *
	 * @param grantExpiry
	 *            the expiry, {@code null} by default
	 * @return {@code this}
	 */
	public ResumableUploadResourceReference setGrantExpiry(Duration grantExpiry)
	{
		registry.setGrantExpiry(grantExpiry);
		return this;
	}

	/**
	 * @return what keeps track of the uploads, and lists those of an owner
	 */
	public final IUploadsTracker getUploadsTracker()
	{
		return registry.getUploadsTracker();
	}

	/**
	 * Sets what keeps track of the uploads, one for the whole application: it hears of each upload
	 * created, of the bytes of each request, of each file stored and of each upload the server no
	 * longer has, each with its context, and lists the uploads of an owner in a context, for a field
	 * to offer to go on with them, see {@link ResumableUploadToResourceField#getRecalledUploads()}.
	 * By default it keeps nothing and lists the unfinished uploads the reference holds,
	 * {@link #getUploads(String, String)}. One that keeps them, in a database for example, lets an
	 * application list them beyond the uploads, and the files they stored, for the user to choose
	 * one in a later session. Its {@link IUploadsTracker#destroy()} is called once the application
	 * stops.
	 *
	 * @param uploadsTracker
	 *            the tracker
	 * @return {@code this}
	 */
	public ResumableUploadResourceReference setUploadsTracker(IUploadsTracker uploadsTracker)
	{
		registry.setUploadsTracker(uploadsTracker);
		if (Application.exists())
		{
			// destroyed with the application, whether an upload came or not
			listen();
		}
		return this;
	}

	/**
	 * Lists the uploads the reference holds, as the tracker by default does. An application that
	 * lists them otherwise sets a tracker of its own, see
	 * {@link #setUploadsTracker(IUploadsTracker)}.
	 *
	 * @param context
	 *            a context, see {@link ResumableUploadToResourceField#setUploadContext(String)},
	 *            {@code null} for every context
	 * @param owner
	 *            an owner, see {@link #getCurrentOwner()}
	 * @return the unfinished uploads of the owner in the context the reference holds, the oldest
	 *         first: it keeps one whose file went to the file manager only for a browser asking how
	 *         it ended, see {@link #setStoredExpiry(Duration)}, and is no record of the files stored
	 */
	public final List<TrackedUpload> getUploads(String context, String owner)
	{
		return registry.getUploads(context, owner);
	}

	/**
	 * Deletes an upload the reference holds, and its bytes, unless a request writes them: the user
	 * discarded it, or the application took the file it stored, which stays with the file manager.
	 * The tracker hears of it, {@link IUploadsTracker#onDeleted(String, TrackedUpload)}. The
	 * tracker by default deletes an upload so; an application that deletes them otherwise sets a
	 * tracker of its own, see {@link #setUploadsTracker(IUploadsTracker)}.
	 *
	 * @param owner
	 *            the owner of the upload
	 * @param uploadId
	 *            the id of the upload
	 * @return whether the reference deleted it: not when it holds no such upload of the owner, or
	 *         a request keeps writing it
	 */
	public final boolean deleteUpload(String owner, String uploadId)
	{
		return registry.deleteUpload(owner, uploadId);
	}

	/**
	 * @return how often, at most, the requests look for uploads that expired
	 */
	public final Duration getExpiryCheckInterval()
	{
		return registry.getExpiryCheckInterval();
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
	public ResumableUploadResourceReference setExpiryCheckInterval(Duration expiryCheckInterval)
	{
		registry.setExpiryCheckInterval(expiryCheckInterval);
		return this;
	}

	/**
	 * @return how long a request waits for another one writing the same upload
	 */
	public final Duration getLockTimeout()
	{
		return registry.getLockTimeout();
	}

	/**
	 * Sets how long a request waits for another one writing the same upload, a chunk sent again
	 * while the first one still arrives for example, before it is answered {@code 423 Locked}, which
	 * the browser tries again after a while.
	 *
	 * @param lockTimeout
	 *            the timeout, {@link #DEFAULT_LOCK_TIMEOUT} by default
	 * @return {@code this}
	 */
	public ResumableUploadResourceReference setLockTimeout(Duration lockTimeout)
	{
		registry.setLockTimeout(lockTimeout);
		return this;
	}

	/**
	 * @return the length of the header {@code Upload-Metadata} at most
	 */
	public final int getMaxMetadataLength()
	{
		return registry.getMaxMetadataLength();
	}

	/**
	 * Sets the length of the header {@code Upload-Metadata} at most, in characters: the name and
	 * the type of the file, and what else a client of its own tells, in base64. A longer one is
	 * refused with {@code 400 Bad Request}.
	 *
	 * @param maxMetadataLength
	 *            the length, {@link #DEFAULT_MAX_METADATA_LENGTH} by default
	 * @return {@code this}
	 */
	public ResumableUploadResourceReference setMaxMetadataLength(int maxMetadataLength)
	{
		registry.setMaxMetadataLength(maxMetadataLength);
		return this;
	}

	/**
	 * @return the number of pairs in the header {@code Upload-Metadata} at most
	 */
	public final int getMaxMetadataPairs()
	{
		return registry.getMaxMetadataPairs();
	}

	/**
	 * Sets the number of pairs in the header {@code Upload-Metadata} at most: the field sends four,
	 * another tus client may send more. The server keeps the pairs in memory as long as their
	 * upload, and many short ones take far more room there than the header. A header with more
	 * pairs is refused with {@code 400 Bad Request}.
	 *
	 * @param maxMetadataPairs
	 *            the number, {@link #DEFAULT_MAX_METADATA_PAIRS} by default
	 * @return {@code this}
	 */
	public ResumableUploadResourceReference setMaxMetadataPairs(int maxMetadataPairs)
	{
		registry.setMaxMetadataPairs(maxMetadataPairs);
		return this;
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

	ResumableUploadResourceReference setClock(Clock clock)
	{
		registry.setClock(clock);
		return this;
	}

	Instant now()
	{
		return registry.now();
	}

	/**
	 * Names who the uploads of the current request belong to. Only the requests of the same owner
	 * find an upload, and the limits per owner count its uploads together.
	 * <p>
	 * By default the owner is the HTTP session: an upload ends with its session, and a request
	 * without a session creates none. An application whose users sign in may return the id of the
	 * signed-in user instead, and the session's id, {@code super.getCurrentOwner()}, for the users
	 * who did not. An upload of a user then outlives the session that created it: after the session
	 * expired, during a long upload or a connection broken for long, the user signs in again and
	 * the field, as long as it is {@link ResumableUploadToResourceField#setRemembering(boolean)
	 * remembering}, offers to go on with it once the user chooses the file again. It is deleted
	 * once the browser sent it nothing for {@link #setOwnerExpiry(Duration)}, which such an
	 * application may want to set to longer than {@link #setExpiry(Duration)}.
	 * <p>
	 * An upload that outlives its session is worth going on with only where its file still has a
	 * purpose: the field offers it in the same place of a later page, see
	 * {@link ResumableUploadToResourceField#getRememberedAs()}, which by default does not tell
	 * apart the records a page edits. Where the work of the page ends with the session, the unsaved
	 * steps of an Ajax wizard for example, the session is the right owner: its uploads end with it.
	 * <p>
	 * The owner must not come from the browser.
	 * <p>
	 * The grant of a field is made for the owner of the request that renders its page, and the
	 * server refuses it to any other: once the owner of the page changes, as the user signs in for
	 * example, the field has to be rendered again to upload.
	 *
	 * @return the owner, {@code null} when the current request may not upload
	 */
	protected String getCurrentOwner()
	{
		return currentSessionId();
	}

	/**
	 * @return the id of the HTTP session of the current request, {@code null} without one
	 */
	static String currentSessionId()
	{
		if (!Application.exists() || RequestCycle.get() == null)
		{
			return null;
		}
		Session session = Session.get();
		return session.isTemporary() ? null : session.getId();
	}

	/**
	 * @return the grant of a field, which expires after {@link #getGrantExpiry()}
	 */
	UploadGrant newGrant(String uploadFieldId, String context, Bytes fileMaxSize)
	{
		return registry.newGrant(uploadFieldId, context, fileMaxSize.bytes());
	}

	/**
	 * @return the upload of a name if it belongs to the owner, {@code null} otherwise
	 */
	ResumableUpload find(String id, String owner)
	{
		return registry.find(id, owner);
	}

	/**
	 * @return the bytes held by the uploads not stored, and reserved for the chunks arriving
	 */
	long heldBytes()
	{
		return registry.getHeldBytes();
	}

	/**
	 * @return the number of uploads known, finished or not, of all owners
	 */
	int size()
	{
		return registry.size();
	}

	/**
	 * Deletes the uploads that expired, and those that ended while a request wrote them.
	 */
	void deleteExpired()
	{
		registry.deleteExpired();
	}

	/**
	 * Deletes the uploads the sessions that end own, and all of them when the application stops.
	 */
	void listen()
	{
		if (!listening.compareAndSet(false, true))
		{
			return;
		}
		Application application = Application.get();
		application.getSessionStore().registerUnboundListener(registry::endSession);
		application.getApplicationListeners().add(new IApplicationListener()
		{
			@Override
			public void onBeforeDestroyed(Application stopping)
			{
				registry.destroy();
				if (ownFolder && !folder.delete())
				{
					LOG.debug("Could not delete the folder of resumable uploads {}", folder);
				}
			}
		});
	}

	/**
	 * @return the number of bytes of a setting that must not be {@code null}
	 */
	private static long bytesOf(Bytes bytes, String name)
	{
		return Objects.requireNonNull(bytes, name).bytes();
	}

	/**
	 * The uploads of the reference, stored with its file manager and read through its
	 * {@link ResumableUploadResourceReference#wrapBody(InputStream, ResumableUpload)}.
	 */
	private final class Registry extends UploadRegistry
	{
		Registry()
		{
			super(folder.toPath(), new Receiver(fileManager), new CryptFactoryGrantSigner());
		}

		@Override
		protected InputStream wrapBody(InputStream body, ResumableUpload upload)
		{
			return ResumableUploadResourceReference.this.wrapBody(body, upload);
		}
	}

	/**
	 * Hands a whole file to the file manager, as the {@link FileUpload} of a field.
	 */
	private record Receiver(IUploadsFileManager fileManager) implements IUploadReceiver
	{
		@Override
		public String receive(ResumableUpload upload, String uploadFieldId)
		{
			return fileManager.store(new FileUpload(new ReceivedFileItem(upload)), uploadFieldId);
		}
	}
}
