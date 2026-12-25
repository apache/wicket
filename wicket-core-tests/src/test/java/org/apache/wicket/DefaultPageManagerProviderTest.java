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
package org.apache.wicket;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.RandomAccessFile;
import java.io.Serializable;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import org.apache.wicket.core.util.lang.PropertyResolver;
import org.apache.wicket.mock.MockPageContext;
import org.apache.wicket.page.IPageManager;
import org.apache.wicket.pageStore.AsynchronousPageStore;
import org.apache.wicket.pageStore.CachingPageStore;
import org.apache.wicket.pageStore.CryptingPageStore;
import org.apache.wicket.pageStore.DiskPageStore;
import org.apache.wicket.pageStore.IPageStore;
import org.apache.wicket.pageStore.InSessionPageStore;
import org.apache.wicket.pageStore.RequestPageStore;
import org.apache.wicket.pageStore.SerializingPageStore;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Test for {@link DefaultPageManagerProvider}.
 */
class DefaultPageManagerProviderTest extends WicketTestCase
{

	/**
	 * Test default chain of stores.
	 */
	@Test
	void chain()
	{
		IPageManager manager = new DefaultPageManagerProvider(tester.getApplication()).get();

		RequestPageStore request = (RequestPageStore)manager.getPageStore();
		CachingPageStore caching = (CachingPageStore)request.getDelegate();
		InSessionPageStore session = (InSessionPageStore)caching.getCache();
		assertNull(PropertyResolver.getValue("serializer", session));
		SerializingPageStore serializing = (SerializingPageStore)caching.getDelegate();
		AsynchronousPageStore asynchronous = (AsynchronousPageStore)serializing.getDelegate();
		CryptingPageStore crypting = assertInstanceOf(CryptingPageStore.class,
			asynchronous.getDelegate());
		DiskPageStore disk = (DiskPageStore)crypting.getDelegate();
		
		assertNotNull(disk);
	}

	@Test
	void encryptionCanBeTurnedOff()
	{
		tester.getApplication().getStoreSettings().setEncrypted(false);
		DefaultPageManagerProvider provider = new DefaultPageManagerProvider(
			tester.getApplication());
		IPageStore persistent = provider.newPersistentStore();

		assertSame(persistent, provider.newCryptingStore(persistent));

		persistent.destroy();
	}

	@Test
	void modelValuesAreNotReadableInTheStoredFile(@TempDir File folder) throws IOException
	{
		IPageStore store = newStore(folder);
		MockPageContext context = new MockPageContext();
		store.addPage(context, new TextPage(1, "a value from a model"));

		assertEquals("a value from a model", ((TextPage)store.getPage(context, 1)).text);
		assertFalse(Files.readString(dataFile(folder), StandardCharsets.ISO_8859_1)
			.contains("a value from a model"));

		store.destroy();
	}

	@Test
	void changedFileIsNotDeserialized(@TempDir File folder) throws IOException
	{
		IPageStore store = newStore(folder);
		MockPageContext context = new MockPageContext();
		store.addPage(context, new TextPage(1, "x".repeat(1000)));

		ByteArrayOutputStream planted = new ByteArrayOutputStream();
		new ObjectOutputStream(planted).writeObject(new Planted());
		try (RandomAccessFile file = new RandomAccessFile(dataFile(folder).toFile(), "rw"))
		{
			file.write(planted.toByteArray());
		}

		Planted.deserialized = false;
		assertNull(store.getPage(context, 1));
		assertFalse(Planted.deserialized);

		store.destroy();
	}

	/** The part of the default chain between the serializer and the disk. */
	private IPageStore newStore(File folder)
	{
		tester.getApplication().getStoreSettings().setFileStoreFolder(folder);
		DefaultPageManagerProvider provider = new DefaultPageManagerProvider(
			tester.getApplication());
		return provider
			.newSerializingStore(provider.newCryptingStore(provider.newPersistentStore()));
	}

	private static Path dataFile(File folder) throws IOException
	{
		try (Stream<Path> files = Files.walk(folder.toPath()))
		{
			return files.filter(file -> file.endsWith("data")).findFirst().orElseThrow();
		}
	}

	private static class TextPage extends MockPage
	{
		private static final long serialVersionUID = 1L;

		private final String text;

		private TextPage(int id, String text)
		{
			super(id);
			this.text = text;
		}
	}

	private static class Planted implements Serializable
	{
		private static final long serialVersionUID = 1L;

		private static boolean deserialized;

		private void readObject(ObjectInputStream in) throws IOException, ClassNotFoundException
		{
			in.defaultReadObject();
			deserialized = true;
		}
	}
}
