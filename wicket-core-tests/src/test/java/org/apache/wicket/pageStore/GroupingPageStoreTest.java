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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.Serializable;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import org.apache.wicket.MetaDataKey;
import org.apache.wicket.MockPage;
import org.apache.wicket.mock.MockPageContext;
import org.apache.wicket.mock.MockPageStore;
import org.apache.wicket.page.IManageablePage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * Test for {@link GroupingPageStore}.
 * 
 * @author svenmeier
 */
public class GroupingPageStoreTest
{

	private static MetaDataKey<Serializable> KEY = new MetaDataKey<Serializable>()
	{
	}; 
	
	private static Serializable VALUE = new Serializable()
	{
	};

	@Test
	void test()
	{
		String sessionId = "foo";
		
		IPageStore store = new MockPageStore() {
			
			public void addPage(IPageContext context, IManageablePage page) {

				context.getSessionAttribute("attribute", () -> "value");
				context.getSessionData(KEY, () -> VALUE);

				assertEquals(sessionId + "_" + group(page), context.getSessionId(true));
				
				super.addPage(context, page);
			}
			
			@Override
			public void removeAllPages(IPageContext context)
			{
				assertEquals(sessionId + "_group1", context.getSessionId(true));
				
				super.removeAllPages(context);
			}
		};
		
		IPageStore groupingStore = new GroupingPageStore(store, 2) {
			@Override
			protected String getGroup(IManageablePage page)
			{
				return group(page);
			}
		};
		
		MockPageContext context = new MockPageContext(sessionId) {
			@Override
			public <T extends Serializable> T getSessionData(MetaDataKey<T> key, Supplier<T> defaultValue)
			{
				assertFalse(defaultValue.get() == VALUE, "group session data not set directly in session");
				
				return super.getSessionData(key, defaultValue);
			}
			
			@Override
			public <T extends Serializable> T getSessionAttribute(String key, Supplier<T> value)
			{
				assertTrue(key.startsWith("attribute_group"), "group session attribute starts with group");
				
				return super.getSessionAttribute(key, value);
			}
		};
		
		groupingStore.addPage(context, new MockPage(0)); // group 0
		groupingStore.addPage(context, new MockPage(1)); // group 0
		groupingStore.addPage(context, new MockPage(10)); // group 1
		groupingStore.addPage(context, new MockPage(11)); // group 1
		groupingStore.addPage(context, new MockPage(2)); // group 0 
		groupingStore.addPage(context, new MockPage(21)); // group 2, expels oldest group 1
		
	}

	/**
	 * Another request of the same session may add a page to a new group while a page is looked up.
	 */
	@Test
	@Timeout(value = 30, unit = TimeUnit.SECONDS)
	void getPageWhileAnotherRequestAddsAGroup() throws Exception
	{
		MockPageContext context = new MockPageContext("foo");
		AtomicReference<Thread> otherRequest = new AtomicReference<>();

		IPageStore store = new MockPageStore()
		{
			@Override
			public IManageablePage getPage(IPageContext context, int id)
			{
				Thread thread = otherRequest.getAndSet(null);
				if (thread == null)
				{
					return super.getPage(context, id);
				}

				thread.start();
				awaitTerminatedOrBlocked(thread);
				return null;
			}
		};

		IPageStore groupingStore = new GroupingPageStore(store, 10)
		{
			@Override
			protected String getGroup(IManageablePage page)
			{
				return group(page);
			}
		};

		IManageablePage page = new MockPage(10);
		groupingStore.addPage(context, new MockPage(0));
		groupingStore.addPage(context, page);

		Thread thread = new Thread(() -> groupingStore.addPage(context, new MockPage(20)));
		otherRequest.set(thread);

		assertSame(page, groupingStore.getPage(context, 10));

		thread.join();
		assertEquals(20, groupingStore.getPage(context, 20).getPageId());
	}

	private static void awaitTerminatedOrBlocked(Thread thread)
	{
		while (thread.isAlive() && thread.getState() != Thread.State.BLOCKED)
		{
			Thread.onSpinWait();
		}
	}

	protected String group(IManageablePage page)
	{
		return "group" + page.getPageId() / 10;
	}
}
