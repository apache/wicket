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
package org.apache.wicket.page;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.apache.wicket.Component;
import org.apache.wicket.MarkupContainer;
import org.apache.wicket.ajax.IAjaxRegionMarkupIdProvider;
import org.apache.wicket.behavior.Behavior;
import org.apache.wicket.markup.IMarkupResourceStreamProvider;
import org.apache.wicket.markup.html.WebMarkupContainer;
import org.apache.wicket.markup.html.WebPage;
import org.apache.wicket.markup.html.basic.Label;
import org.apache.wicket.mock.MockWebResponse;
import org.apache.wicket.util.resource.IResourceStream;
import org.apache.wicket.util.resource.StringResourceStream;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.Test;

/**
 * Tests that the markup id of an Ajax region is escaped when written into HTML and XML responses.
 */
class AjaxRegionMarkupIdEscapingTest extends WicketTestCase
{
	private static final String REGION_ID = "region\"><img src=x onerror=alert(1)>";

	private static final String ESCAPED_REGION_ID =
		"region&quot;&gt;&lt;img src=x onerror=alert(1)&gt;";

	private static class RegionBehavior extends Behavior implements IAjaxRegionMarkupIdProvider
	{
		private static final long serialVersionUID = 1L;

		@Override
		public String getAjaxRegionMarkupId(Component component)
		{
			return REGION_ID;
		}
	}

	public static class TestPage extends WebPage implements IMarkupResourceStreamProvider
	{
		private static final long serialVersionUID = 1L;

		public TestPage()
		{
			WebMarkupContainer placeholder = new WebMarkupContainer("placeholder");
			placeholder.setVisible(false);
			placeholder.setOutputMarkupPlaceholderTag(true);
			placeholder.add(new RegionBehavior());
			add(placeholder);

			Label content = new Label("content", "content");
			content.setOutputMarkupId(true);
			content.add(new RegionBehavior());
			add(content);
		}

		@Override
		public IResourceStream getMarkupResourceStream(MarkupContainer container,
			Class<?> containerClass)
		{
			return new StringResourceStream(
				"<html><body><div wicket:id=\"placeholder\"></div>" +
					"<span wicket:id=\"content\"></span></body></html>");
		}
	}

	@Test
	void placeholderTagIdIsEscaped()
	{
		tester.startPage(TestPage.class);

		String response = tester.getLastResponseAsString();
		assertFalse(response.contains(REGION_ID), response);
		assertTrue(response.contains("id=\"" + ESCAPED_REGION_ID + "\""), response);
	}

	@Test
	void partialPageUpdateComponentIdIsEscaped()
	{
		TestPage page = tester.startPage(TestPage.class);
		Label content = (Label)page.get("content");

		XmlPartialPageUpdate update = new XmlPartialPageUpdate(page);
		update.add(content, content.getMarkupId());

		MockWebResponse response = new MockWebResponse();
		update.writeTo(response, "UTF-8");

		String xml = response.getTextResponse().toString();
		assertFalse(xml.contains(REGION_ID), xml);
		assertTrue(xml.contains("<component id=\"" + ESCAPED_REGION_ID + "\" >"), xml);
	}
}
