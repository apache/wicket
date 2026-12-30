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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.File;
import java.io.IOException;
import java.io.Serializable;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;

import jakarta.servlet.http.HttpSessionBindingListener;

import org.apache.wicket.mock.MockPageContext;
import org.apache.wicket.page.IManageablePage;
import org.apache.wicket.util.lang.Bytes;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Test vor {@link AbstractPersistentPageStore}.
 */
class AbstractPersistentPageStoreTest
{

	/**
	 * WICKET-6990
	 */
	@Test
	void rebindingAttributeDoesNotRemoveAllPages()
	{
		var store = new AbstractPersistentPageStore("fooBar")
		{
			
			@Override
			public boolean supportsVersioning()
			{
				return false;
			}
			
			@Override
			protected void removePersistedPage(String sessionIdentifier, IManageablePage page)
			{
			}
			
			@Override
			protected void removeAllPersistedPages(String sessionIdentifier)
			{
				fail("unexpected removal of all pages while rebinding attribute");
			}
			
			@Override
			protected IManageablePage getPersistedPage(String sessionIdentifier, int id)
			{
				return null;
			}
			
			@Override
			protected void addPersistedPage(String sessionIdentifier, IManageablePage page)
			{
				
			}
		};
		
		var context = new MockPageContext() {
			@Override
			public <T extends Serializable> T getSessionAttribute(String key,
				Supplier<T> defaultValue)
			{
				T attribute = super.getSessionAttribute(key, defaultValue);
				
				// simulate container unbinding when attribute is set again
				((HttpSessionBindingListener)attribute).valueUnbound(null);
				
				return attribute;
			}
		};
		assertTrue(store.canBeAsynchronous(context));
		
		store.destroy();
		
	}

	static List<Function<File, IPersistentPageStore>> stores()
	{
		return List.of(folder -> new DiskPageStore("ended", folder, Bytes.megabytes(1)),
			folder -> new FilePageStore("ended", folder, Bytes.megabytes(1)),
			folder -> new InMemoryPageStore("ended", 10));
	}

	/**
	 * {@link AsynchronousPageStore} saves a page after the request, with the session attribute it
	 * got in the request. The session may have ended by then.
	 */
	@ParameterizedTest
	@MethodSource("stores")
	void pageSavedAfterTheSessionEndedIsNotStored(Function<File, IPersistentPageStore> stores,
		@TempDir File folder) throws IOException
	{
		IPersistentPageStore store = stores.apply(folder);
		SessionContext context = new SessionContext();
		try
		{
			store.addPage(context, page(1));
			context.sessionAttribute.valueUnbound(null);

			store.addPage(context, page(2));

			assertEquals(Set.of(), store.getSessionIdentifiers());
			assertEquals(List.of(), files(folder));
		}
		finally
		{
			store.destroy();
		}
	}

	/**
	 * The end of the session waits for the page that is being saved and removes it as well.
	 */
	@Test
	void pageBeingSavedWhenTheSessionEndsIsRemoved(@TempDir File folder) throws Exception
	{
		Semaphore saving = new Semaphore(0);
		Semaphore proceed = new Semaphore(0);
		Semaphore saved = new Semaphore(0);
		IPersistentPageStore store = new DiskPageStore("ended", folder, Bytes.megabytes(1))
		{
			@Override
			protected void addPersistedPage(String sessionIdentifier, IManageablePage page)
			{
				saving.release();
				proceed.acquireUninterruptibly();
				super.addPersistedPage(sessionIdentifier, page);
				saved.release();
			}
		};
		IPageStore asynchronous = new AsynchronousPageStore(store, 10);
		SessionContext context = new SessionContext();
		try
		{
			asynchronous.addPage(context, page(1));
			assertTrue(saving.tryAcquire(30, TimeUnit.SECONDS), "page was never saved");
			Thread end = new Thread(() -> context.sessionAttribute.valueUnbound(null));
			end.start();
			awaitBlockedOrDone(end);
			proceed.release();
			end.join();
			assertTrue(saved.tryAcquire(30, TimeUnit.SECONDS), "page was never saved");
		}
		finally
		{
			asynchronous.destroy();
		}

		assertEquals(Set.of(), store.getSessionIdentifiers());
		assertEquals(List.of(), files(folder).stream()
			.filter(file -> !file.endsWith("DiskPageStoreIndex"))
			.toList());
	}

	/**
	 * A request that still runs when the session ends may set the attribute again. The container can
	 * bind it once more then, although it never unbinds it from that session again.
	 */
	@Test
	void settingTheAttributeAgainDoesNotContinueTheSession(@TempDir File folder) throws IOException
	{
		IPersistentPageStore store = new DiskPageStore("ended", folder, Bytes.megabytes(1));
		SessionContext context = new SessionContext()
		{
			@Override
			public <T extends Serializable> T getSessionAttribute(String key,
				Supplier<T> defaultValue)
			{
				T attribute = super.getSessionAttribute(key, defaultValue);
				((HttpSessionBindingListener)attribute).valueBound(null);
				return attribute;
			}
		};
		try
		{
			store.addPage(context, page(1));
			context.sessionAttribute.valueUnbound(null);

			store.addPage(context, page(2));

			assertEquals(Set.of(), store.getSessionIdentifiers());
			assertEquals(List.of(), files(folder));
		}
		finally
		{
			store.destroy();
		}
	}

	/**
	 * To protect against session fixation, the attributes of a session may be moved to a new one:
	 * they are unbound from the session that ends and bound to the new session.
	 */
	@ParameterizedTest
	@MethodSource("stores")
	void pageIsStoredAfterTheAttributeWasMovedToAnotherSession(
		Function<File, IPersistentPageStore> stores, @TempDir File folder)
	{
		IPersistentPageStore store = stores.apply(folder);
		SessionContext context = new SessionContext();
		try
		{
			store.addPage(context, page(1));
			context.sessionAttribute.valueUnbound(null);
			context.sessionAttribute.valueBound(null);

			store.addPage(context, page(2));

			assertNotNull(store.getPage(context, 2));
		}
		finally
		{
			store.destroy();
		}
	}

	private static SerializedPage page(int id)
	{
		return new SerializedPage(id, "type", new byte[10]);
	}

	private static List<String> files(File folder) throws IOException
	{
		try (Stream<Path> paths = Files.walk(folder.toPath()))
		{
			return paths.filter(Files::isRegularFile).map(Path::toString).toList();
		}
	}

	private static void awaitBlockedOrDone(Thread thread) throws InterruptedException
	{
		while (thread.isAlive() && thread.getState() != Thread.State.BLOCKED)
		{
			Thread.sleep(1);
		}
	}

	/**
	 * Keeps the attribute a persistent store puts into the session, as the context of a page that
	 * is saved asynchronously does.
	 */
	private static class SessionContext extends MockPageContext
	{
		private HttpSessionBindingListener sessionAttribute;

		@Override
		public <T extends Serializable> T getSessionAttribute(String key, Supplier<T> defaultValue)
		{
			T attribute = super.getSessionAttribute(key, defaultValue);
			sessionAttribute = (HttpSessionBindingListener)attribute;
			return attribute;
		}
	}

}
