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
package org.apache.wicket.pageStore;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.EnumSet;
import java.util.Set;

/**
 * File-system helpers shared by disk-backed page stores for owner-private creation and
 * symbolic-link checks.
 */
final class PageStoreFiles
{
	private static final FileAttribute<?>[] NO_ATTRIBUTES = new FileAttribute<?>[0];

	private static final FileAttribute<?>[] OWNER_FILE_ATTRIBUTES = new FileAttribute<?>[] {
		PosixFilePermissions.asFileAttribute(
			EnumSet.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE)) };

	private static final FileAttribute<?>[] OWNER_DIR_ATTRIBUTES = new FileAttribute<?>[] {
		PosixFilePermissions.asFileAttribute(EnumSet.of(PosixFilePermission.OWNER_READ,
			PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE)) };

	private static final Set<OpenOption> READ_OPTIONS = Set.of(StandardOpenOption.READ);

	private static final Set<OpenOption> READ_OPTIONS_POSIX = Set.of(StandardOpenOption.READ,
		LinkOption.NOFOLLOW_LINKS);

	private static final Set<OpenOption> WRITE_CREATE_RW = Set.of(StandardOpenOption.CREATE,
		StandardOpenOption.READ, StandardOpenOption.WRITE);

	private static final Set<OpenOption> WRITE_CREATE_RW_POSIX = Set.of(StandardOpenOption.CREATE,
		StandardOpenOption.READ, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);

	private static final Set<OpenOption> WRITE_CREATE_TRUNCATE = Set.of(StandardOpenOption.CREATE,
		StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);

	private static final Set<OpenOption> WRITE_CREATE_TRUNCATE_POSIX = Set.of(
		StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE,
		LinkOption.NOFOLLOW_LINKS);

	private static final Set<OpenOption> WRITE_CREATE_NEW = Set.of(StandardOpenOption.CREATE_NEW,
		StandardOpenOption.WRITE);

	private static final Set<OpenOption> WRITE_CREATE_NEW_POSIX = Set.of(
		StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);

	private PageStoreFiles()
	{
	}

	static boolean isPosix(Path path)
	{
		return path.getFileSystem().supportedFileAttributeViews().contains("posix");
	}

	/**
	 * Ensure {@code dir} exists as a real directory (not a symbolic link), creating it with
	 * owner-only permissions on POSIX file systems when it does not yet exist.
	 *
	 * @param dir
	 *            directory path
	 * @return {@code true} if {@code dir} exists and is a non-symlink directory
	 */
	static boolean ensurePrivateDirectory(Path dir)
	{
		Path normalized = dir.toAbsolutePath().normalize();
		if (Files.isDirectory(normalized, LinkOption.NOFOLLOW_LINKS))
		{
			return true;
		}
		try
		{
			FileAttribute<?>[] attrs = isPosix(normalized) ? OWNER_DIR_ATTRIBUTES : NO_ATTRIBUTES;
			Path parent = normalized.getParent();
			if (parent != null && !Files.exists(parent))
			{
				Files.createDirectories(parent, attrs);
			}
			try
			{
				Files.createDirectory(normalized, attrs);
			}
			catch (FileAlreadyExistsException ignored)
			{
				// verify below that the existing entry is a real directory
			}
			return Files.isDirectory(normalized, LinkOption.NOFOLLOW_LINKS);
		}
		catch (IOException e)
		{
			return false;
		}
	}

	/**
	 * Check that {@code target} stays within {@code base} and that neither {@code base} nor any
	 * path component beneath it down to {@code target} is a symbolic link.
	 *
	 * @param base
	 *            store root directory
	 * @param target
	 *            path within {@code base}
	 * @return {@code true} if no symbolic link is present at or below {@code base}
	 */
	static boolean hasNoSymbolicLinks(Path base, Path target)
	{
		Path normalizedBase = base.toAbsolutePath().normalize();
		Path normalizedTarget = target.toAbsolutePath().normalize();
		if (!normalizedTarget.startsWith(normalizedBase))
		{
			return false;
		}
		if (Files.isSymbolicLink(normalizedBase))
		{
			return false;
		}
		if (normalizedTarget.equals(normalizedBase))
		{
			return true;
		}

		Path current = normalizedBase;
		for (Path part : normalizedBase.relativize(normalizedTarget))
		{
			current = current.resolve(part);
			if (Files.isSymbolicLink(current))
			{
				return false;
			}
		}
		return true;
	}

	static FileChannel openReadChannel(Path path) throws IOException
	{
		BasicFileAttributes attributes = Files.readAttributes(path, BasicFileAttributes.class,
			LinkOption.NOFOLLOW_LINKS);
		if (!attributes.isRegularFile())
		{
			throw new IOException("Refusing to read non-regular file: " + path);
		}

		return FileChannel.open(path, isPosix(path) ? READ_OPTIONS_POSIX : READ_OPTIONS);
	}

	static FileChannel openNewWriteChannel(Path path) throws IOException
	{
		if (Files.isSymbolicLink(path))
		{
			throw new IOException("Refusing to write to symbolic link: " + path);
		}
		boolean posix = isPosix(path);
		return FileChannel.open(path, posix ? WRITE_CREATE_NEW_POSIX : WRITE_CREATE_NEW,
			posix ? OWNER_FILE_ATTRIBUTES : NO_ATTRIBUTES);
	}

	static FileChannel openTruncateWriteChannel(Path path) throws IOException
	{
		rejectNonRegularExisting(path);
		boolean posix = isPosix(path);
		return FileChannel.open(path, posix ? WRITE_CREATE_TRUNCATE_POSIX : WRITE_CREATE_TRUNCATE,
			posix ? OWNER_FILE_ATTRIBUTES : NO_ATTRIBUTES);
	}

	static FileChannel openReadWriteChannel(Path path) throws IOException
	{
		rejectNonRegularExisting(path);
		boolean posix = isPosix(path);
		return FileChannel.open(path, posix ? WRITE_CREATE_RW_POSIX : WRITE_CREATE_RW,
			posix ? OWNER_FILE_ATTRIBUTES : NO_ATTRIBUTES);
	}

	private static void rejectNonRegularExisting(Path path) throws IOException
	{
		try
		{
			BasicFileAttributes attributes = Files.readAttributes(path, BasicFileAttributes.class,
				LinkOption.NOFOLLOW_LINKS);
			if (!attributes.isRegularFile())
			{
				throw new IOException(
					"Refusing to write to non-regular file or symbolic link: " + path);
			}
		}
		catch (NoSuchFileException ignored)
		{
			// File does not exist yet and will be created by FileChannel.open.
		}
	}

	static void writeFully(FileChannel channel, ByteBuffer buffer) throws IOException
	{
		while (buffer.hasRemaining())
		{
			int written = channel.write(buffer);
			if (written <= 0)
			{
				throw new IOException("Unable to write bytes to page store channel.");
			}
		}
	}

	static void writeFully(FileChannel channel, ByteBuffer buffer, long position) throws IOException
	{
		long offset = position;
		while (buffer.hasRemaining())
		{
			int written = channel.write(buffer, offset);
			if (written <= 0)
			{
				throw new IOException("Unable to write bytes to page store channel.");
			}
			offset += written;
		}
	}
}
