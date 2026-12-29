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

import org.apache.wicket.MockPage;
import org.apache.wicket.mock.MockPageContext;
import org.apache.wicket.page.IManageablePage;
import org.apache.wicket.util.lang.Bytes;
import org.junit.jupiter.api.Test;

/**
 * Tests for {@link InMemoryPageStore}
 */
public class InMemoryPageStoreTest extends AbstractPageStoreTest
{
	@Override
	protected IPageStore createPageStore(int maxEntries)
	{
		return new InMemoryPageStore("test", maxEntries);
	}

	@Test
	void totalSizeOverTwoGigabytes()
	{
		InMemoryPageStore store = new InMemoryPageStore("test", 10)
		{
			@Override
			protected long getSize(IManageablePage page)
			{
				return Integer.MAX_VALUE;
			}
		};
		store.addPage(new MockPageContext("session1"), new MockPage(1));
		store.addPage(new MockPageContext("session2"), new MockPage(1));

		assertEquals(Bytes.bytes(2L * Integer.MAX_VALUE), store.getTotalSize());

		store.destroy();
	}
}
