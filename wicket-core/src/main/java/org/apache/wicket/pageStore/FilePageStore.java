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

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileChannel.MapMode;
import java.nio.charset.Charset;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.UserDefinedFileAttributeView;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.apache.wicket.WicketRuntimeException;
import org.apache.wicket.page.IManageablePage;
import org.apache.wicket.pageStore.disk.NestedFolders;
import org.apache.wicket.util.file.Files;
import org.apache.wicket.util.lang.Args;
import org.apache.wicket.util.lang.Bytes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A storage of pages in files.
 * <p>
 * All pages passed into this store are restricted to be {@link SerializedPage}s.
 * <p>
 * While {@link DiskPageStore} uses a single file per session, this implementation stores each page
 * in its own file. This improves on a {@link DiskPageStore disadvantage of DiskPageStore} surfacing
 * with alternating Ajax requests from different browser tabs.  
 */
public class FilePageStore extends AbstractPersistentPageStore implements IPersistentPageStore
{
	private static final String ATTRIBUTE_PAGE_TYPE = "user.wicket_page_type";

	private static final String FILE_SUFFIX = ".data";

	private static final Logger log = LoggerFactory.getLogger(FilePageStore.class);

	private final Bytes maxSizePerSession;

	private final NestedFolders folders;

	/**
	 * Create a store that supports {@link SerializedPage}s only.
	 * 
	 * @param applicationName
	 *            name of application
	 * @param fileStoreFolder
	 *            folder to store to
	 * @param maxSizePerSession
	 *            maximum size per session
	 * 
	 * @see SerializingPageStore
	 */
	public FilePageStore(String applicationName, File fileStoreFolder, Bytes maxSizePerSession)
	{
		super(applicationName);
		
		this.folders = new NestedFolders(new File(fileStoreFolder, applicationName + "-filestore"));
		this.maxSizePerSession = Args.notNull(maxSizePerSession, "maxSizePerSession");
	}

	/**
	 * Pages are always serialized, so versioning is supported.
	 */
	@Override
	public boolean supportsVersioning()
	{
		return true;
	}

	private File getPageFile(String sessionId, int id, boolean create)
	{
		File folder = folders.get(sessionId, create);

		return new File(folder, id + FILE_SUFFIX);
	}

	@Override
	protected IManageablePage getPersistedPage(String sessionIdentifier, int id)
	{
		File file = getPageFile(sessionIdentifier, id, false);
		Path path = file.toPath();
		if (!java.nio.file.Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) ||
			!PageStoreFiles.hasNoSymbolicLinks(folders.getBase().toPath(), path))
		{
			return null;
		}

		byte[] data;
		try
		{
			data = readFile(file);
		}
		catch (IOException ex)
		{
			log.warn("cannot read page data for session {} page {}", sessionIdentifier, id, ex);
			return null;
		}

		return new SerializedPage(id, "unknown", data);
	}

	/**
	 * Read a file.
	 * <p>
	 * Note: This implementation uses a {@link FileChannel} and refuses symbolic links.
	 * 
	 * @param file
	 *            file to read
	 * @throws IOException
	 */
	protected byte[] readFile(File file) throws IOException
	{
		byte[] data;

		try (FileChannel channel = PageStoreFiles.openReadChannel(file.toPath()))
		{
			long size = channel.size();
			if (size > Integer.MAX_VALUE)
			{
				throw new IOException("Page file is too large: " + size);
			}
			int length = (int)size;
			MappedByteBuffer buf = channel.map(MapMode.READ_ONLY, 0, length);
			data = new byte[length];
			buf.get(data);
		}

		return data;
	}

	@Override
	protected void removePersistedPage(String sessionIdentifier, IManageablePage page)
	{
		File file = getPageFile(sessionIdentifier, page.getPageId(), false);
		Path path = file.toPath();
		if (java.nio.file.Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) &&
			PageStoreFiles.hasNoSymbolicLinks(folders.getBase().toPath(), path))
		{
			if (!file.delete())
			{
				log.warn("cannot remove page data for session {} page {}", sessionIdentifier, page.getPageId());
			}
		}
	}

	@Override
	protected void removeAllPersistedPages(String sessionIdentifier)
	{
		folders.remove(sessionIdentifier);
	}

	@Override
	protected void addPersistedPage(String sessionIdentifier, IManageablePage page)
	{
		if (page instanceof SerializedPage == false)
		{
			throw new WicketRuntimeException("FilePageStore works with serialized pages only");
		}
		SerializedPage serializedPage = (SerializedPage)page;

		byte[] data = serializedPage.getData();

		try
		{
			File file = getPageFile(sessionIdentifier, serializedPage.getPageId(), true);
			Path path = file.toPath();
			if (java.nio.file.Files.isSymbolicLink(path))
			{
				throw new IOException("Refusing to write to symbolic link in page store.");
			}
			writeFile(file, data);
			setPageType(file, serializedPage.getPageType());
		}
		catch (IOException | WicketRuntimeException ex)
		{
			log.warn("cannot store page data for session {} page {}", sessionIdentifier,
				serializedPage.getPageId(), ex);
			return;
		}

		checkMaxSize(sessionIdentifier);
	}

	/**
	 * Write a file with given data.
	 * <p>
	 * Note: This implementation uses a {@link FileChannel} with
	 * {@link java.nio.file.StandardOpenOption#TRUNCATE_EXISTING}, creates new files private to
	 * their owner on POSIX file systems, and refuses symbolic links. This might fail on Windows
	 * systems with "The requested operation cannot be performed on a file with a user-mapped
	 * section open", so subclasses can omit this option to circumvent this error, although this
	 * prevents files from shrinking when pages become smaller. Alternatively a completely different
	 * implementation can be chosen.
	 * 
	 * @param file
	 *            file to write
	 * @param data
	 *            data to write
	 * @throws IOException
	 */
	protected void writeFile(File file, byte[] data) throws IOException
	{
		try (FileChannel channel = PageStoreFiles.openTruncateWriteChannel(file.toPath()))
		{
			PageStoreFiles.writeFully(channel, ByteBuffer.wrap(data));
		}
	}

	private void checkMaxSize(String sessionIdentifier)
	{
		long maxSize = maxSizePerSession.bytes();
		if (maxSize == Long.MAX_VALUE)
		{
			// the files of a session cannot add up to more than that
			return;
		}

		File folder = folders.get(sessionIdentifier, false);
		if (!java.nio.file.Files.isDirectory(folder.toPath(), LinkOption.NOFOLLOW_LINKS) ||
			!PageStoreFiles.hasNoSymbolicLinks(folders.getBase().toPath(), folder.toPath()))
		{
			return;
		}

		List<PageFile> files = listPageFiles(folder);

		long total = 0;
		for (PageFile candidate : files)
		{
			total += candidate.length();
		}
		if (total <= maxSize)
		{
			return;
		}

		files.sort(PageFile.NEWEST_FIRST);

		total = 0;
		for (PageFile candidate : files)
		{
			total += candidate.length();

			if (total > maxSize)
			{
				if (!Files.remove(candidate.file()))
				{
					log.warn("cannot remove page data for session {} page {}", sessionIdentifier, candidate.file().getName());
				}
			}
		}
	}

	/**
	 * Lists the files in a folder with their modification time and length, each read once.
	 * <p>
	 * Other requests of the same session may store pages while the files are sorted, so the
	 * sort must not read the modification times from disk: a time that changes during the sort
	 * breaks the contract of the comparator.
	 */
	private static List<PageFile> listPageFiles(File folder)
	{
		File[] files = Files.list(folder);
		List<PageFile> pageFiles = new ArrayList<>(files.length);
		for (File file : files)
		{
			try
			{
				BasicFileAttributes attributes = java.nio.file.Files.readAttributes(file.toPath(),
					BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
				if (attributes.isRegularFile())
				{
					pageFiles.add(
						new PageFile(file, attributes.lastModifiedTime().toMillis(), attributes.size()));
				}
			}
			catch (IOException ignored)
			{
				// file may have been removed concurrently
			}
		}
		return pageFiles;
	}

	private record PageFile(File file, long lastModified, long length)
	{
		static final Comparator<PageFile> NEWEST_FIRST = Comparator
			.comparingLong(PageFile::lastModified).reversed();
	}

	/**
	 * Sorts files by their modification time, newest first. It reads the times from disk on each
	 * comparison, so a sort can fail when one of them changes meanwhile.
	 *
	 * @deprecated no longer used by Wicket: read the time of each file once and sort by those values
	 */
	@Deprecated(since = "12.0.0", forRemoval = true)
	public static class LastModifiedComparator implements Comparator<File>
	{
		@Override
		public int compare(File f1, File f2)
		{
			return Long.compare(f2.lastModified(), f1.lastModified());
		}
	}

	@Override
	public Set<String> getSessionIdentifiers()
	{
		Set<String> sessionIdentifiers = new HashSet<>();

		for (File folder : folders.getAll())
		{
			sessionIdentifiers.add(folder.getName());
		}

		return sessionIdentifiers;
	}

	@Override
	public List<IPersistedPage> getPersistedPages(String sessionIdentifier)
	{
		List<IPersistedPage> pages = new ArrayList<>();

		File folder = folders.get(sessionIdentifier, false);
		if (java.nio.file.Files.isDirectory(folder.toPath(), LinkOption.NOFOLLOW_LINKS) &&
			PageStoreFiles.hasNoSymbolicLinks(folders.getBase().toPath(), folder.toPath()))
		{
			List<PageFile> files = listPageFiles(folder);
			files.sort(PageFile.NEWEST_FIRST);
			for (PageFile pageFile : files)
			{
				File file = pageFile.file();
				String name = file.getName();
				if (name.endsWith(FILE_SUFFIX))
				{
					int pageId;
					try
					{
						pageId = Integer.parseInt(name.substring(0, name.length() - FILE_SUFFIX.length()), 10);
					}
					catch (Exception ex)
					{
						log.debug("unexpected file {}", file.getAbsolutePath());
						continue;
					}

					String pageType = getPageType(file);

					pages.add(new PersistedPage(pageId, pageType, pageFile.length()));
				}
			}
		}

		return pages;
	}

	/**
	 * Get the type of page from the given file.
	 * <p>
	 * This is an optional operation that returns <code>null</code> in case of any error. 
	 * 
	 * @param file
	 * @return pageType
	 */
	protected String getPageType(File file)
	{
		String pageType = null;
		try
		{
			UserDefinedFileAttributeView view = getAttributeView(file);
			
			ByteBuffer buffer = ByteBuffer.allocate(view.size(ATTRIBUTE_PAGE_TYPE));
			view.read(ATTRIBUTE_PAGE_TYPE, buffer);
			buffer.flip();
			pageType = Charset.defaultCharset().decode(buffer).toString();
		}
		catch (Exception ex)
		{
			log.debug("cannot get pageType for {}", file);
		}

		return pageType;
	}

	private UserDefinedFileAttributeView getAttributeView(File file)
	{
		return java.nio.file.Files.getFileAttributeView(file.toPath(),
			UserDefinedFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
	}

	/**
	 * Set the type of page on the given file.
	 * <p>
	 * This is an optional operation that silently fails in case of an error.
	 * 
	 * @param file
	 * @param pageType
	 */
	protected void setPageType(File file, String pageType)
	{
		try
		{
			UserDefinedFileAttributeView view = getAttributeView(file);

			view.write(ATTRIBUTE_PAGE_TYPE, Charset.defaultCharset().encode(pageType));
		}
		catch (Exception ex)
		{
			log.debug("cannot set pageType for {}", file, ex);
		}
	}

	@Override
	public Bytes getTotalSize()
	{
		long total = 0;

		for (File folder : folders.getAll())
		{
			for (File file : Files.list(folder))
			{
				String name = file.getName();
				if (name.endsWith(FILE_SUFFIX))
				{
					long length = regularFileSize(file);
					if (length >= 0)
					{
						total += length;
					}
				}
			}
		}

		return Bytes.bytes(total);
	}

	private static long regularFileSize(File file)
	{
		try
		{
			BasicFileAttributes attributes = java.nio.file.Files.readAttributes(file.toPath(),
				BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
			return attributes.isRegularFile() ? attributes.size() : -1;
		}
		catch (IOException ignored)
		{
			return -1;
		}
	}
}
