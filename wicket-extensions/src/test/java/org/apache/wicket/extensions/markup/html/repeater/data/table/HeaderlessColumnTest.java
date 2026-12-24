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
package org.apache.wicket.extensions.markup.html.repeater.data.table;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.apache.wicket.extensions.markup.html.repeater.data.grid.ICellPopulator;
import org.apache.wicket.markup.repeater.Item;
import org.apache.wicket.model.IModel;
import org.apache.wicket.model.Model;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.Test;

/**
 * Tests for {@link HeaderlessColumn}.
 */
class HeaderlessColumnTest extends WicketTestCase
{
	private static final String MARKUP = "<img src=x onerror=alert(1)>";

	private static final String ESCAPED = "&lt;img src=x onerror=alert(1)&gt;";

	private static abstract class TestColumn extends HeaderlessColumn<String, String>
	{
		private static final long serialVersionUID = 1L;

		@Override
		public void populateItem(Item<ICellPopulator<String>> cellItem, String componentId,
			IModel<String> rowModel)
		{
		}
	}

	@Test
	void defaultHeaderIsNonBreakingSpace()
	{
		TestColumn column = new TestColumn()
		{
			private static final long serialVersionUID = 1L;
		};

		tester.startComponentInPage(column.getHeader("header"));

		assertTrue(tester.getLastResponseAsString().contains("&nbsp;"),
			tester.getLastResponseAsString());
	}

	@Test
	void overriddenDisplayModelIsEscaped()
	{
		TestColumn column = new TestColumn()
		{
			private static final long serialVersionUID = 1L;

			@Override
			public IModel<String> getDisplayModel()
			{
				return Model.of(MARKUP);
			}
		};

		tester.startComponentInPage(column.getHeader("header"));

		String response = tester.getLastResponseAsString();
		assertFalse(response.contains(MARKUP), response);
		assertTrue(response.contains(ESCAPED), response);
	}
}
