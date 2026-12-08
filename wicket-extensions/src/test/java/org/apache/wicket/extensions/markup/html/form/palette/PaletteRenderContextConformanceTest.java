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
package org.apache.wicket.extensions.markup.html.form.palette;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import org.apache.wicket.MarkupContainer;
import org.apache.wicket.markup.IMarkupResourceStreamProvider;
import org.apache.wicket.markup.html.WebPage;
import org.apache.wicket.markup.html.form.Form;
import org.apache.wicket.markup.html.form.IChoiceRenderer;
import org.apache.wicket.model.IModel;
import org.apache.wicket.model.util.ListModel;
import org.apache.wicket.util.resource.IResourceStream;
import org.apache.wicket.util.resource.StringResourceStream;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.Test;

/**
 * Characterizes the text written into the option elements of a Palette.
 */
class PaletteRenderContextConformanceTest extends WicketTestCase
{
	private static final String INERT_MARKUP = "<b class=\"m\">A&B \"q\" 's'</b>";

	private static final String ESCAPED_INERT_MARKUP = "&lt;b class=&quot;m&quot;&gt;"
		+ "A&amp;B &quot;q&quot; &#039;s&#039;&lt;/b&gt;";

	private static final String ATTRIBUTE_PAYLOAD = "x\" zzinert=\"x";

	private static final String ESCAPED_ATTRIBUTE_PAYLOAD = "x&quot; zzinert=&quot;x";

	@Test
	void optionIdAndDisplayValueAreEscaped()
	{
		tester.startPage(new ConformancePage(null));

		String response = tester.getLastResponseAsString();
		assertTrue(response.contains("<option value=\"" + ESCAPED_INERT_MARKUP + "\">"
			+ ESCAPED_INERT_MARKUP + "</option>"), response);
		assertFalse(response.contains("<option value=\"" + INERT_MARKUP + "\">" + INERT_MARKUP
			+ "</option>"), response);
	}

	@Test
	void additionalAttributeValueIsEscaped()
	{
		tester.startPage(new ConformancePage(Collections.singletonMap("title", ATTRIBUTE_PAYLOAD)));

		String response = tester.getLastResponseAsString();
		assertTrue(response.contains("title=\"" + ESCAPED_ATTRIBUTE_PAYLOAD + "\""), response);
		assertFalse(response.contains("title=\"" + ATTRIBUTE_PAYLOAD + "\""), response);
	}

	@Test
	void additionalAttributeNameIsEscaped()
	{
		tester.startPage(new ConformancePage(Collections.singletonMap("a\"b", "v")));

		assertTrue(tester.getLastResponseAsString().contains("a&quot;b=\"v\""));
	}

	private static class ConformancePage extends WebPage implements IMarkupResourceStreamProvider
	{
		private static final long serialVersionUID = 1L;

		ConformancePage(final Map<String, String> additionalAttributes)
		{
			Form<Void> form = new Form<>("form");
			add(form);

			IChoiceRenderer<String> renderer = new IChoiceRenderer<String>()
			{
				@Override
				public Object getDisplayValue(String value)
				{
					return value;
				}

				@Override
				public String getIdValue(String value, int index)
				{
					return value;
				}
			};

			IModel<List<String>> selected = new ListModel<>(new ArrayList<String>());
			IModel<List<String>> all = new ListModel<>(new ArrayList<>(Arrays.asList(INERT_MARKUP,
				"B")));

			form.add(new Palette<String>("palette", selected, all, renderer, 10, true)
			{
				private static final long serialVersionUID = 1L;

				@Override
				protected Map<String, String> getAdditionalAttributesForChoices(Object choice)
				{
					return additionalAttributes;
				}

				@Override
				protected Map<String, String> getAdditionalAttributesForSelection(Object choice)
				{
					return additionalAttributes;
				}
			});
		}

		@Override
		public IResourceStream getMarkupResourceStream(MarkupContainer container,
			Class<?> containerClass)
		{
			return new StringResourceStream("<html><body><form wicket:id=\"form\">"
				+ "<div wicket:id=\"palette\"></div></form></body></html>");
		}
	}
}
