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
package org.apache.wicket.pageStore.disk;

import java.io.File;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileVisitResult;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;

import org.apache.wicket.WicketRuntimeException;
import org.apache.wicket.util.file.Files;
import org.apache.wicket.util.lang.Args;

/**
 * Keep files in a nested filed structure to minimize amount of directory entries (inodes) in a single directory. 
 * 
 * @author svenmeier
 */
public class NestedFolders
{
	private static final FileAttribute<?>[] NO_ATTRIBUTES = new FileAttribute<?>[0];

	private static final FileAttribute<?>[] OWNER_DIR_ATTRIBUTES = new FileAttribute<?>[] {
		PosixFilePermissions.asFileAttribute(EnumSet.of(PosixFilePermission.OWNER_READ,
			PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE)) };

	private final File base;

	private final Path basePath;

	private final boolean posix;
	
	/**
	 * Create folders in the given base folder.
	 * 
	 * @param base base has to be a folder
	 */
	public NestedFolders(File base)
	{
		this.base = Args.notNull(base, "base");
		this.basePath = base.toPath().toAbsolutePath().normalize();
		this.posix = basePath.getFileSystem().supportedFileAttributeViews().contains("posix");
	}
	
	public File getBase()
	{
		return base;
	}
	
	/**
	 * Get a nested folder for the given name.
	 * 
	 * @param name
	 *            name of folder, must not be empty or resolve outside its bucket
	 * @param create
	 *            whether to create the folder if it does not exist
	 * @return the nested folder
	 * @throws IllegalArgumentException
	 *             if {@code name} is empty or resolves outside its bucket
	 */
	public File get(String name, final boolean create)
	{
		Args.notEmpty(name, "name");

		name = name.replace('*', '_');
		name = name.replace('/', '_');
		name = name.replace('\\', '_');
		name = name.replace(':', '_');
		name = name.replace('\0', '_');

		long hash = Math.abs((long)name.hashCode());
		String low = String.valueOf(hash % 9973);
		String high = String.valueOf((hash / 9973) % 9973);

		Path lowPath = basePath.resolve(low);
		Path bucketPath = lowPath.resolve(high);
		Path folderPath = bucketPath.resolve(name).normalize();
		if (!bucketPath.equals(folderPath.getParent()))
		{
			throw new IllegalArgumentException("Invalid folder name: " + name);
		}

		StringBuilder path = new StringBuilder(name.length() + 12);
		path.append(low);
		path.append(File.separator);
		path.append(high);
		path.append(File.separator);
		path.append(name);

		File folder = new File(base, path.toString());
		if (create)
		{
			createPrivateFolders(lowPath, bucketPath, folderPath);
		}
		return folder;
	}

	/**
	 * Remove a nested folder without following symbolic links.
	 * 
	 * @param name name of folder
	 */
	public void remove(String name)
	{
		File folder = get(name, false);
		Path folderPath = folder.toPath().toAbsolutePath().normalize();
		Path highPath = folderPath.getParent();
		Path lowPath = highPath != null ? highPath.getParent() : null;
		if (isRealDirectory(basePath) && isRealDirectory(lowPath) && isRealDirectory(highPath) &&
			isRealDirectory(folderPath))
		{
			deleteTreeNoFollow(folderPath);
			if (deleteEmptyDirectory(highPath))
			{
				deleteEmptyDirectory(lowPath);
			}
		}
	}

	/**
	 * Get all files inside.
	 * 
	 * @return files
	 */
	public Set<File> getAll()
	{
		Set<File> files = new HashSet<>();
		
		if (isRealDirectory(basePath))
		{
			for (File low : Files.list(base))
			{
				if (!isRealDirectory(low.toPath()))
				{
					continue;
				}
				for (File high : Files.list(low))
				{
					if (!isRealDirectory(high.toPath()))
					{
						continue;
					}
					for (File folder : Files.list(high))
					{
						if (isRealDirectory(folder.toPath()))
						{
							files.add(folder);
						}
					}
				}
			}
		}
		
		return files;
	}

	private void createPrivateFolders(Path lowPath, Path highPath, Path folderPath)
	{
		FileAttribute<?>[] attrs = posix ? OWNER_DIR_ATTRIBUTES : NO_ATTRIBUTES;
		IOException lastException = null;
		for (int attempt = 0; attempt < 3; attempt++)
		{
			try
			{
				if (!isRealDirectory(basePath))
				{
					Path parent = basePath.getParent();
					if (parent != null && !java.nio.file.Files.exists(parent))
					{
						java.nio.file.Files.createDirectories(parent, attrs);
					}
					ensureDirectory(basePath, attrs);
				}
				ensureDirectory(lowPath, attrs);
				ensureDirectory(highPath, attrs);
				ensureDirectory(folderPath, attrs);
				return;
			}
			catch (NoSuchFileException e)
			{
				// a concurrent remove() may have deleted an empty bucket between steps
				lastException = e;
			}
			catch (IOException e)
			{
				throw new WicketRuntimeException("Cannot create folder " + folderPath, e);
			}
		}
		throw new WicketRuntimeException("Cannot create folder " + folderPath, lastException);
	}

	private static void ensureDirectory(Path dir, FileAttribute<?>[] attrs) throws IOException
	{
		if (isRealDirectory(dir))
		{
			return;
		}
		try
		{
			java.nio.file.Files.createDirectory(dir, attrs);
		}
		catch (FileAlreadyExistsException ignored)
		{
			// verify below without following symbolic links
		}
		BasicFileAttributes existing = java.nio.file.Files.readAttributes(dir,
			BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
		if (!existing.isDirectory())
		{
			throw new IOException("Expected a directory without symbolic links: " + dir);
		}
	}

	private static void deleteTreeNoFollow(Path root)
	{
		try
		{
			java.nio.file.Files.walkFileTree(root, new SimpleFileVisitor<Path>()
			{
				@Override
				public FileVisitResult visitFile(Path file, BasicFileAttributes attrs)
				{
					if (!attrs.isSymbolicLink())
					{
						try
						{
							java.nio.file.Files.deleteIfExists(file);
						}
						catch (IOException ignored)
						{
							// continue removing remaining files
						}
					}
					return FileVisitResult.CONTINUE;
				}

				@Override
				public FileVisitResult visitFileFailed(Path file, IOException exc)
				{
					return FileVisitResult.CONTINUE;
				}

				@Override
				public FileVisitResult postVisitDirectory(Path dir, IOException exc)
				{
					try
					{
						java.nio.file.Files.deleteIfExists(dir);
					}
					catch (IOException ignored)
					{
						// e.g. a skipped symbolic link or concurrent write remains
					}
					return FileVisitResult.CONTINUE;
				}
			});
		}
		catch (IOException ignored)
		{
			// best-effort cleanup, matching previous Files#removeFolder behavior
		}
	}

	private static boolean deleteEmptyDirectory(Path dir)
	{
		if (!isRealDirectory(dir))
		{
			return false;
		}
		try
		{
			return java.nio.file.Files.deleteIfExists(dir);
		}
		catch (IOException ignored)
		{
			return false;
		}
	}

	private static boolean isRealDirectory(Path path)
	{
		return path != null && java.nio.file.Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS);
	}
}
