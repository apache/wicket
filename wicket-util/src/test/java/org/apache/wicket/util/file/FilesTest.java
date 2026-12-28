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
package org.apache.wicket.util.file;

import org.apache.commons.io.FileDeleteStrategy;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.URI;
import java.net.URL;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystemException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static java.lang.System.currentTimeMillis;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link Files}
 */
public class FilesTest
{
	/**
	 * Tests for {@link Files#remove(java.io.File)}
	 * 
	 * @throws IOException
	 */
	@Test
	public void remove() throws IOException
	{
		assertFalse(Files.remove(null), "'null' files are not deleted.");

		assertFalse(
			Files.remove(new File(
				"/somethingThatDoesntExistsOnMostMachines-111111111111111111111111111111")),
			"Non existing files are not deleted.");

		java.io.File file = getFile();
		file.createNewFile();
		assertTrue(file.isFile(), "The just created file should exist!");

		boolean removed = Files.remove(file);
		assertFalse(file.exists(), "The just removed file should not exist!");
		assertTrue(removed, "Files.remove(file) should remove the file");

		// try to remove non-existing file
		removed = Files.remove(file);
		assertFalse(file.exists(), "The just removed file should not exist!");
		assertFalse(removed, "Files.remove(file) should not remove the file");

		// try to remove a folder
		java.io.File folder = getFolder();
		Files.mkdirs(folder);
		assertTrue(folder.isDirectory());
		assertFalse(Files.remove(folder), "Should not be able to delete a folder, even empty one.");
		assertTrue(Files.removeFolder(folder), "Should not be able to delete a folder.");
	}

	/**
	 * Tests for {@link Files#cleanupFilename(String)}
	 */
	@Test
	public void cleanupFilenameReplacesUnsupportedCharacters()
	{
		assertEquals("report.2026.pdf", Files.cleanupFilename("report.2026.pdf"));
		assertEquals(".htaccess", Files.cleanupFilename(".htaccess"));
		assertEquals("a..b", Files.cleanupFilename("a..b"));
		assertEquals("a..", Files.cleanupFilename("a.."));
		assertEquals("a ", Files.cleanupFilename("a "));
		assertEquals("caf\u00e9.txt", Files.cleanupFilename("caf\u00e9.txt"));
		assertEquals("\u00a0", Files.cleanupFilename("\u00a0"));
		assertEquals("a_b_c_d_e", Files.cleanupFilename("a/b\\c:d,e"));
		assertEquals("", Files.cleanupFilename(""));
	}

	/**
	 * Tests for {@link Files#cleanupFilename(String)}
	 */
	@Test
	public void cleanupFilenameReplacesControlCharacters()
	{
		assertEquals("a_b_c_d_e_f_g", Files.cleanupFilename("a\0b\rc\nd\te\u007ff\u0085g"));
	}

	/**
	 * Tests for {@link Files#cleanupFilename(String)}
	 * 
	 * @throws IOException
	 */
	@Test
	public void cleanupFilenameKeepsDotNamesInsideTheFolder(@TempDir Path tempDir)
		throws IOException
	{
		java.io.File folder = tempDir.toFile().getCanonicalFile();

		for (String name : new String[] { ".", "..", "...", ".. ", " " })
		{
			String cleaned = Files.cleanupFilename(name);

			assertEquals("_".repeat(name.length()), cleaned);
			assertEquals(folder, new java.io.File(folder, cleaned).getCanonicalFile()
				.getParentFile(), "'" + name + "' should name a file in the folder");
		}
	}

	/**
	 * @return a reference to a file, without creating it !
	 * @throws IOException
	 */
	private java.io.File getFile() throws IOException
	{
		return new java.io.File(System.getProperty("java.io.tmpdir"), "wicket-7.x-test-file");
	}

	/**
	 * @return a reference to a folder, without creating it !
	 */
	private java.io.File getFolder()
	{
		File folder = new File(System.getProperty("java.io.tmpdir"), "wicket-7.x-test-folder");
		return folder;
	}

	/**
	 * WICKET-6236 - honoring the javadoc by putting a wait only after the 10th failed attempt to
	 * delete a file
	 */
	@Test
	public void dontWaitTooMuchIfCantDelete()
	{
		java.io.File f = new java.io.File("dummy/path")
		{
			@Override
			public boolean isFile()
			{
				return true;
			}

			@Override
			public boolean delete()
			{
				return false;
			}
		};
		long start = currentTimeMillis();
		Files.remove(f);
		long end = currentTimeMillis();
		assertTrue((end - start) < 5000L);
	}

	/**
	 * Tests for {@link Files#removeFolder(java.io.File)}
	 *
	 * @throws Exception
	 */
	@Test
	public void removeFolder() throws Exception
	{
		assertFalse(Files.removeFolder(null), "'null' folders are not deleted.");

		assertFalse(
			Files.removeFolder(new File(
				"/somethingThatDoesntExistsOnMostMachines-111111111111111111111111111111")),
			"Non existing folders are not deleted.");

		java.io.File folder = new File(System.getProperty("java.io.tmpdir"), "wicket-test-folder");
		Files.mkdirs(folder);
		assertTrue(folder.isDirectory());
		File file = new File(folder, "child");
		file.createNewFile();
		assertTrue(file.exists());

		assertTrue(Files.removeFolder(folder), "Should be able to delete a folder.");
	}

	/**
	 * Tests for {@link Files#removeAsync(java.io.File, IFileCleaner)}
	 *
	 * @throws Exception
	 */
	@Test
	@Disabled // the test is unreliable on the CI server
	public void removeAsync() throws Exception
	{

		IFileCleaner fileCleaner = new FileCleaner();

		assertFalse(Files.removeAsync(null, fileCleaner), "'null' files are not deleted.");

		File nonExistingFile = new File(
			"/somethingThatDoesntExistsOnMostMachines-111111111111111111111111111111");
		assertTrue(Files.removeFolderAsync(nonExistingFile, fileCleaner),
			"Even non existing file are scheduled for deletion.");
		assertFalse(nonExistingFile.exists());

		java.io.File file = getFile();
		file.createNewFile();
		assertTrue(file.exists(), "The just created file should exist!");
		assertTrue(file.isFile());

		assertTrue(Files.removeAsync(file, fileCleaner), "The file is scheduled for deletion.");

		// remove the reference to the file to be deleted
		// this way the FileCleaningTracker's ReferenceQueue will mark it as eligible for GC
		file = null;

		// give chance to the file cleaner to run and delete the folder
		System.gc();
		boolean exists = true;
		for (int i = 0; i < 10; i++)
		{
			Thread.sleep(5);
			java.io.File newFileReference = getFile();
			if (!newFileReference.exists())
			{
				exists = false;
				break;
			}
		}
		assertFalse(exists, "The file no longer exists");
	}

	/**
	 * Tests for {@link Files#removeFolderAsync(java.io.File, IFileCleaner)}
	 *
	 * @throws Exception
	 */
	@Test
	@Disabled // the test is unreliable on the CI server
	public void removeFolderAsync() throws Exception
	{
		assertFalse(Files.removeFolderAsync(null, null), "'null' folders are not deleted.");

		IFileCleaner fileCleaner = new FileCleaner();

		File nonExistingFolder = new File(
			"/somethingThatDoesntExistsOnMostMachines-111111111111111111111111111111");
		assertTrue(Files.removeFolderAsync(nonExistingFolder, fileCleaner),
			"Even non existing folders are scheduled for deletion.");
		assertFalse(nonExistingFolder.exists());

		java.io.File folder = getFolder();
		Files.mkdirs(folder);
		assertTrue(folder.isDirectory());
		File file = new File(folder, "child");
		file.createNewFile();
		assertTrue(file.exists());

		assertTrue(Files.removeFolderAsync(folder, fileCleaner),
			"The folder is scheduled for deletion.");

		// remove the reference to the folder to be deleted
		// this way the FileCleaningTracker's ReferenceQueue will mark it as eligible for GC
		folder = null;

		// give chance to the file cleaner to run and delete the folder
		System.gc();
		Thread.sleep(5);
		java.io.File newFolderReference = getFolder();
		assertFalse(newFolderReference.exists(), "The folder still exists");
	}

	/**
	 * WICKET-4509
	 *
	 * @throws Exception
	 */
	@Test
	public void fileWithWhitespace() throws Exception
	{
		URL url = URI.create("file:/file%20with%20whitespace").toURL();

		assertEquals(java.io.File.separator + "file with whitespace",
			Files.getLocalFileFromUrl(url).getPath());
	}

	@Test
	public void isSymbolicLinkHandlesNullAndInvalidPaths(@TempDir Path tempDir) throws Exception
	{
		assertFalse(Files.isSymbolicLink(null));
		assertFalse(Files.isSymbolicLink(new java.io.File("bad\0path")));

		Path regularFile = java.nio.file.Files.writeString(tempDir.resolve("regular.txt"), "data");
		assertFalse(Files.isSymbolicLink(regularFile.toFile()));
		assertFalse(Files.isSymbolicLink(tempDir.resolve("missing").toFile()));
	}

	@Test
	public void removeFolderDoesNotFollowSymlinks(@TempDir Path tempDir) throws Exception
	{
		SymlinkFixture fixture = createSymlinkFixture(tempDir);

		assertTrue(Files.removeFolder(fixture.targetDir.toFile()),
			"Target folder containing symlinks should be removed");
		assertSymlinkTargetsIntact(fixture);
	}

	@Test
	public void removeFolderOnTopLevelDirectorySymlinkDeletesOnlyLink(@TempDir Path tempDir)
		throws Exception
	{
		Path outsideDir = java.nio.file.Files.createDirectory(tempDir.resolve("outside"));
		Path outsideFile = java.nio.file.Files.writeString(outsideDir.resolve("keep.txt"), "keep");
		Path dirLink = createSymbolicLink(tempDir.resolve("dir-link"), outsideDir);
		Path fileLink = createSymbolicLink(tempDir.resolve("file-link"), outsideFile);
		Path brokenLink = createSymbolicLink(tempDir.resolve("broken-link"),
			tempDir.resolve("missing-target"));

		assertTrue(Files.removeFolder(dirLink.toFile()),
			"Top-level directory symlink should be removed");
		assertFalse(java.nio.file.Files.exists(dirLink, LinkOption.NOFOLLOW_LINKS));
		assertTrue(java.nio.file.Files.exists(outsideFile),
			"External symlink target contents must not be deleted");

		assertTrue(Files.removeFolder(fileLink.toFile()),
			"Top-level file symlink should be removed");
		assertFalse(java.nio.file.Files.exists(fileLink, LinkOption.NOFOLLOW_LINKS));
		assertTrue(java.nio.file.Files.exists(outsideFile),
			"External file target must not be deleted");

		assertTrue(Files.removeFolder(brokenLink.toFile()),
			"Top-level broken symlink should be removed");
		assertFalse(java.nio.file.Files.exists(brokenLink, LinkOption.NOFOLLOW_LINKS));
	}

	@Test
	public void removeHandlesBrokenAndDirectorySymlinksWithoutFollowing(@TempDir Path tempDir)
		throws Exception
	{
		Path outsideDir = java.nio.file.Files.createDirectory(tempDir.resolve("outside"));
		Path outsideFile = java.nio.file.Files.writeString(outsideDir.resolve("keep.txt"), "keep");
		Path dirLink = createSymbolicLink(tempDir.resolve("dir-link"), outsideDir);
		Path fileLink = createSymbolicLink(tempDir.resolve("file-link"), outsideFile);
		Path brokenLink = createSymbolicLink(tempDir.resolve("broken-link"),
			tempDir.resolve("does-not-exist"));

		assertTrue(Files.remove(brokenLink.toFile()), "Broken symlink should be deleted");
		assertFalse(java.nio.file.Files.exists(brokenLink, LinkOption.NOFOLLOW_LINKS));

		assertTrue(Files.remove(fileLink.toFile()), "File symlink should be unlinked");
		assertFalse(java.nio.file.Files.exists(fileLink, LinkOption.NOFOLLOW_LINKS));
		assertTrue(java.nio.file.Files.exists(outsideFile),
			"External file target must not be deleted");

		assertTrue(Files.remove(dirLink.toFile()), "Directory symlink should be unlinked");
		assertFalse(java.nio.file.Files.exists(dirLink, LinkOption.NOFOLLOW_LINKS));
		assertTrue(java.nio.file.Files.exists(outsideFile),
			"External symlink target contents must not be deleted");
	}

	@Test
	public void folderRemoveDoesNotFollowSymlinks(@TempDir Path tempDir) throws Exception
	{
		SymlinkFixture fixture = createSymlinkFixture(tempDir);

		assertTrue(new Folder(fixture.targetDir.toFile()).remove(),
			"Folder.remove() should remove target folder without following symlinks");
		assertSymlinkTargetsIntact(fixture);

		Path topLink = createSymbolicLink(tempDir.resolve("top-dir-link"), fixture.outsideDir);
		assertTrue(new Folder(topLink.toFile()).remove(),
			"Folder.remove() on top-level directory symlink should remove only the link");
		assertFalse(java.nio.file.Files.exists(topLink, LinkOption.NOFOLLOW_LINKS));
		assertTrue(java.nio.file.Files.exists(fixture.outsideDirFile),
			"External symlink target contents must remain intact");

		assertFalse(new Folder(tempDir.resolve("missing").toFile()).remove(),
			"Removing non-existent folder should return false");
	}

	@Test
	public void folderDeleteStrategyDeleteQuietlyDoesNotFollowSymlinks(@TempDir Path tempDir)
		throws Exception
	{
		SymlinkFixture fixture = createSymlinkFixture(tempDir);
		FolderDeleteStrategy strategy = new FolderDeleteStrategy();

		assertFalse(strategy.deleteQuietly(null), "Null folder should return false");
		assertTrue(strategy.deleteQuietly(tempDir.resolve("non-existent").toFile()),
			"Non-existent folder should return true");

		Path regularFile = java.nio.file.Files.writeString(tempDir.resolve("plain.txt"), "keep");
		assertFalse(strategy.deleteQuietly(regularFile.toFile()),
			"Regular file should not be deleted by FolderDeleteStrategy");
		assertTrue(java.nio.file.Files.exists(regularFile),
			"Regular file must remain intact");

		assertTrue(strategy.deleteQuietly(fixture.targetDir.toFile()),
			"FolderDeleteStrategy.deleteQuietly() should remove folder without following links");
		assertSymlinkTargetsIntact(fixture);

		Path topDirLink = createSymbolicLink(tempDir.resolve("top-dir-link"), fixture.outsideDir);
		assertTrue(strategy.deleteQuietly(topDirLink.toFile()),
			"deleteQuietly() on top-level directory symlink should remove only the link");
		assertFalse(java.nio.file.Files.exists(topDirLink, LinkOption.NOFOLLOW_LINKS));
		assertTrue(java.nio.file.Files.exists(fixture.outsideDirFile),
			"External symlink target contents must remain intact");

		Path topFileLink = createSymbolicLink(tempDir.resolve("top-file-link"),
			fixture.outsideFile);
		assertTrue(strategy.deleteQuietly(topFileLink.toFile()),
			"deleteQuietly() on top-level file symlink should remove only the link");
		assertFalse(java.nio.file.Files.exists(topFileLink, LinkOption.NOFOLLOW_LINKS));
		assertTrue(java.nio.file.Files.exists(fixture.outsideFile),
			"External file target must remain intact");

		Path topBrokenLink = createSymbolicLink(tempDir.resolve("top-broken-link"),
			tempDir.resolve("missing-quiet-target"));
		assertTrue(strategy.deleteQuietly(topBrokenLink.toFile()),
			"deleteQuietly() on top-level broken symlink should remove the link");
		assertFalse(java.nio.file.Files.exists(topBrokenLink, LinkOption.NOFOLLOW_LINKS));
	}

	@Test
	public void folderDeleteStrategyDeleteDoesNotFollowSymlinks(@TempDir Path tempDir)
		throws Exception
	{
		SymlinkFixture fixture = createSymlinkFixture(tempDir);
		FolderDeleteStrategy strategy = new FolderDeleteStrategy();

		strategy.delete(null);
		strategy.delete(tempDir.resolve("non-existent").toFile());

		Path regularFile = java.nio.file.Files.writeString(tempDir.resolve("plain.txt"), "keep");
		strategy.delete(regularFile.toFile());
		assertTrue(java.nio.file.Files.exists(regularFile),
			"Regular file must not be deleted by FolderDeleteStrategy.delete()");

		strategy.delete(fixture.targetDir.toFile());
		assertSymlinkTargetsIntact(fixture);

		Path topDirLink = createSymbolicLink(tempDir.resolve("top-dir-link"), fixture.outsideDir);
		strategy.delete(topDirLink.toFile());
		assertFalse(java.nio.file.Files.exists(topDirLink, LinkOption.NOFOLLOW_LINKS));
		assertTrue(java.nio.file.Files.exists(fixture.outsideDirFile),
			"External symlink target contents must remain intact");

		Path topFileLink = createSymbolicLink(tempDir.resolve("top-file-link"),
			fixture.outsideFile);
		strategy.delete(topFileLink.toFile());
		assertFalse(java.nio.file.Files.exists(topFileLink, LinkOption.NOFOLLOW_LINKS));
		assertTrue(java.nio.file.Files.exists(fixture.outsideFile),
			"External file target must remain intact");

		Path topBrokenLink = createSymbolicLink(tempDir.resolve("top-broken-link"),
			tempDir.resolve("missing-delete-target"));
		strategy.delete(topBrokenLink.toFile());
		assertFalse(java.nio.file.Files.exists(topBrokenLink, LinkOption.NOFOLLOW_LINKS));
	}

	@Test
	public void removeAsyncTracksSymlinksWithoutFollowing(@TempDir Path tempDir) throws Exception
	{
		RecordingFileCleaner cleaner = new RecordingFileCleaner();

		assertFalse(Files.removeAsync(null, cleaner));

		Path realDir = java.nio.file.Files.createDirectory(tempDir.resolve("real-dir"));
		Path realDirChild = java.nio.file.Files.writeString(realDir.resolve("child.txt"), "keep");
		assertFalse(Files.removeAsync(realDir.toFile(), cleaner),
			"Real directory should not be scheduled by removeAsync()");
		assertTrue(cleaner.entries.isEmpty());

		Path regularFile = java.nio.file.Files.writeString(tempDir.resolve("regular.txt"), "data");
		assertTrue(Files.removeAsync(regularFile.toFile(), cleaner));
		assertEquals(regularFile.toFile(), cleaner.lastEntry().file());
		assertNull(cleaner.lastEntry().deleteStrategy(),
			"Regular files should continue using the default tracker strategy");

		Path outsideDir = java.nio.file.Files.createDirectory(tempDir.resolve("outside-dir"));
		Path outsideDirFile = java.nio.file.Files.writeString(outsideDir.resolve("keep.txt"),
			"keep");
		Path outsideFile = java.nio.file.Files.writeString(tempDir.resolve("outside.txt"), "keep");

		Path dirLink = createSymbolicLink(tempDir.resolve("dir-link"), outsideDir);
		assertTrue(Files.removeAsync(dirLink.toFile(), cleaner));
		FileDeleteStrategy strategy = cleaner.lastEntry().deleteStrategy();
		assertNotNull(strategy);
		assertTrue(strategy.deleteQuietly(dirLink.toFile()));
		assertFalse(java.nio.file.Files.exists(dirLink, LinkOption.NOFOLLOW_LINKS));
		assertTrue(java.nio.file.Files.exists(outsideDirFile),
			"External directory contents must remain intact");

		Path fileLink = createSymbolicLink(tempDir.resolve("file-link"), outsideFile);
		assertTrue(Files.removeAsync(fileLink.toFile(), cleaner));
		assertTrue(cleaner.lastEntry().deleteStrategy().deleteQuietly(fileLink.toFile()));
		assertFalse(java.nio.file.Files.exists(fileLink, LinkOption.NOFOLLOW_LINKS));
		assertTrue(java.nio.file.Files.exists(outsideFile),
			"External file target must remain intact");

		Path brokenQuiet = createSymbolicLink(tempDir.resolve("broken-quiet"),
			tempDir.resolve("missing-quiet"));
		assertTrue(Files.removeAsync(brokenQuiet.toFile(), cleaner));
		assertTrue(cleaner.lastEntry().deleteStrategy().deleteQuietly(brokenQuiet.toFile()),
			"Broken symlink should be unlinked by async deleteQuietly()");
		assertFalse(java.nio.file.Files.exists(brokenQuiet, LinkOption.NOFOLLOW_LINKS));

		Path brokenDelete = createSymbolicLink(tempDir.resolve("broken-delete"),
			tempDir.resolve("missing-delete"));
		assertTrue(Files.removeAsync(brokenDelete.toFile(), cleaner));
		cleaner.lastEntry().deleteStrategy().delete(brokenDelete.toFile());
		assertFalse(java.nio.file.Files.exists(brokenDelete, LinkOption.NOFOLLOW_LINKS));

		assertFalse(strategy.deleteQuietly(null));
		strategy.delete(null);
		assertTrue(strategy.deleteQuietly(tempDir.resolve("already-gone").toFile()));
		strategy.delete(tempDir.resolve("already-gone").toFile());
		assertFalse(strategy.deleteQuietly(realDir.toFile()),
			"Symlink delete strategy must not delete or recurse if path becomes a directory");
		strategy.delete(realDir.toFile());
		assertTrue(java.nio.file.Files.exists(realDirChild),
			"Directory replacing a symlink path must remain intact");
	}

	@Test
	public void removeFolderAsyncTracksFoldersAndSymlinksWithoutFollowing(@TempDir Path tempDir)
		throws Exception
	{
		RecordingFileCleaner cleaner = new RecordingFileCleaner();

		assertFalse(Files.removeFolderAsync(null, cleaner));

		Path regularFile = java.nio.file.Files.writeString(tempDir.resolve("plain.txt"), "keep");
		assertFalse(Files.removeFolderAsync(regularFile.toFile(), cleaner),
			"Regular file should not be scheduled by removeFolderAsync()");
		assertTrue(cleaner.entries.isEmpty());

		SymlinkFixture fixture = createSymlinkFixture(tempDir);
		assertTrue(Files.removeFolderAsync(fixture.targetDir.toFile(), cleaner));
		FileDeleteStrategy strategy = cleaner.lastEntry().deleteStrategy();
		assertInstanceOf(FolderDeleteStrategy.class, strategy);
		assertTrue(strategy.deleteQuietly(fixture.targetDir.toFile()));
		assertSymlinkTargetsIntact(fixture);

		Path dirLink = createSymbolicLink(tempDir.resolve("async-dir-link"), fixture.outsideDir);
		assertTrue(Files.removeFolderAsync(dirLink.toFile(), cleaner));
		assertTrue(cleaner.lastEntry().deleteStrategy().deleteQuietly(dirLink.toFile()));
		assertFalse(java.nio.file.Files.exists(dirLink, LinkOption.NOFOLLOW_LINKS));
		assertTrue(java.nio.file.Files.exists(fixture.outsideDirFile),
			"External directory target must remain intact");

		Path fileLink = createSymbolicLink(tempDir.resolve("async-file-link"),
			fixture.outsideFile);
		assertTrue(Files.removeFolderAsync(fileLink.toFile(), cleaner));
		assertTrue(cleaner.lastEntry().deleteStrategy().deleteQuietly(fileLink.toFile()));
		assertFalse(java.nio.file.Files.exists(fileLink, LinkOption.NOFOLLOW_LINKS));
		assertTrue(java.nio.file.Files.exists(fixture.outsideFile),
			"External file target must remain intact");

		Path brokenLink = createSymbolicLink(tempDir.resolve("async-broken-link"),
			tempDir.resolve("missing-async-target"));
		assertTrue(Files.removeFolderAsync(brokenLink.toFile(), cleaner));
		assertTrue(cleaner.lastEntry().deleteStrategy().deleteQuietly(brokenLink.toFile()));
		assertFalse(java.nio.file.Files.exists(brokenLink, LinkOption.NOFOLLOW_LINKS));
	}

	private static Path createSymbolicLink(Path link, Path target) throws IOException
	{
		try
		{
			return java.nio.file.Files.createSymbolicLink(link, target);
		}
		catch (FileAlreadyExistsException e)
		{
			throw e;
		}
		catch (UnsupportedOperationException | FileSystemException e)
		{
			return Assumptions
				.abort("Symbolic links are not supported in this environment: " + e.getMessage());
		}
	}

	private static SymlinkFixture createSymlinkFixture(Path tempDir) throws IOException
	{
		Path outsideDir = java.nio.file.Files.createDirectory(tempDir.resolve("outside-dir"));
		Path outsideDirFile = java.nio.file.Files.writeString(outsideDir.resolve("secret.txt"),
			"keep");
		Path outsideFile = java.nio.file.Files.writeString(tempDir.resolve("outside-file.txt"),
			"keep");

		Path targetDir = java.nio.file.Files.createDirectory(tempDir.resolve("target"));
		java.nio.file.Files.writeString(targetDir.resolve("regular.txt"), "delete");
		Path nestedDir = java.nio.file.Files.createDirectory(targetDir.resolve("nested"));
		java.nio.file.Files.writeString(nestedDir.resolve("nested.txt"), "delete");
		createSymbolicLink(nestedDir.resolve("deep-dir-link"), outsideDir);
		createSymbolicLink(nestedDir.resolve("deep-file-link"), outsideFile);
		createSymbolicLink(nestedDir.resolve("deep-broken-link"),
			tempDir.resolve("missing-nested-target"));
		createSymbolicLink(nestedDir.resolve("loop-link"), targetDir);
		createSymbolicLink(targetDir.resolve("dir-link"), outsideDir);
		createSymbolicLink(targetDir.resolve("file-link"), outsideFile);
		createSymbolicLink(targetDir.resolve("broken-link"), tempDir.resolve("missing-target"));

		return new SymlinkFixture(targetDir, outsideDir, outsideDirFile, outsideFile);
	}

	private static void assertSymlinkTargetsIntact(SymlinkFixture fixture)
	{
		assertFalse(java.nio.file.Files.exists(fixture.targetDir, LinkOption.NOFOLLOW_LINKS),
			"Target directory should be removed");
		assertTrue(java.nio.file.Files.exists(fixture.outsideDir),
			"External directory pointed to by symlink must not be deleted");
		assertTrue(java.nio.file.Files.exists(fixture.outsideDirFile),
			"Files inside external symlinked directory must not be deleted");
		assertTrue(java.nio.file.Files.exists(fixture.outsideFile),
			"External file pointed to by symlink must not be deleted");
	}

	private record SymlinkFixture(Path targetDir, Path outsideDir, Path outsideDirFile,
		Path outsideFile)
	{
	}

	private record TrackedEntry(java.io.File file, Object marker,
		FileDeleteStrategy deleteStrategy)
	{
	}

	private static final class RecordingFileCleaner implements IFileCleaner
	{
		private final List<TrackedEntry> entries = new ArrayList<>();

		@Override
		public void track(java.io.File file, Object marker)
		{
			entries.add(new TrackedEntry(file, marker, null));
		}

		@Override
		public void track(java.io.File file, Object marker, FileDeleteStrategy deleteStrategy)
		{
			entries.add(new TrackedEntry(file, marker, deleteStrategy));
		}

		@Override
		public void track(Path file, Object marker)
		{
			entries.add(new TrackedEntry(file.toFile(), marker, null));
		}

		@Override
		public void track(Path file, Object marker, FileDeleteStrategy deleteStrategy)
		{
			entries.add(new TrackedEntry(file.toFile(), marker, deleteStrategy));
		}

		@Override
		public void destroy()
		{
		}

		TrackedEntry lastEntry()
		{
			return entries.get(entries.size() - 1);
		}
	}

}
