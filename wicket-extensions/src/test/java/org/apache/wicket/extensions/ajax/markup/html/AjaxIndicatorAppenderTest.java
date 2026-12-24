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
package org.apache.wicket.extensions.ajax.markup.html;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.apache.wicket.markup.html.WebMarkupContainer;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.Test;

/**
 * Tests for {@link AjaxIndicatorAppender}.
 */
class AjaxIndicatorAppenderTest extends WicketTestCase
{
	private static final String MARKUP = "<img src=x onerror=alert(1)>";

	private static final String ESCAPED = "&lt;img src=x onerror=alert(1)&gt;";

	private static class TestIndicator extends AjaxIndicatorAppender
	{
		private static final long serialVersionUID = 1L;

		@Override
		protected String getSpanClass()
		{
			return MARKUP;
		}

		@Override
		protected CharSequence getIndicatorUrl()
		{
			return MARKUP;
		}

		@Override
		public String getMarkupId()
		{
			return MARKUP;
		}
	}

	@Test
	void indicatorMarkupIsEscaped()
	{
		WebMarkupContainer component = new WebMarkupContainer("target");
		component.add(new TestIndicator());

		tester.startComponentInPage(component);

		String response = tester.getLastResponseAsString();
		assertFalse(response.contains(MARKUP), response);
		assertTrue(response.contains("class=\"" + ESCAPED + "\""), response);
		assertTrue(response.contains("id=\"" + ESCAPED + "\""), response);
		assertTrue(response.contains("src=\"" + ESCAPED + "\""), response);
	}
}
