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
package org.apache.wicket.markup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;

import org.apache.wicket.MarkupContainer;
import org.apache.wicket.markup.head.MetaDataHeaderItem;
import org.apache.wicket.markup.html.WebPage;
import org.apache.wicket.markup.html.form.Button;
import org.apache.wicket.markup.html.form.DropDownChoice;
import org.apache.wicket.markup.html.form.Form;
import org.apache.wicket.markup.html.form.TextField;
import org.apache.wicket.model.Model;
import org.apache.wicket.util.resource.IResourceStream;
import org.apache.wicket.util.resource.StringResourceStream;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.Test;

/**
 * Characterizes the output contexts of the sinks fixed in the August 2026 security release.
 */
class RenderContextConformanceTest extends WicketTestCase
{
	private static final String INERT_MARKUP = "<b class=\"m\">A&B \"q\" 's'</b>";

	private static final String ESCAPED_INERT_MARKUP = "&lt;b class=&quot;m&quot;&gt;"
		+ "A&amp;B &quot;q&quot; &#039;s&#039;&lt;/b&gt;";

	private static final String ATTRIBUTE_PAYLOAD = "x\" zzinert=\"x";

	private static final String ESCAPED_ATTRIBUTE_PAYLOAD = "x&quot; zzinert=&quot;x";

	@Test
	void buttonBodyIsElementText()
	{
		tester.startPage(new ButtonPage(true));

		assertEquals(ESCAPED_INERT_MARKUP, tester.getTagByWicketId("button").getValue());
		assertFalse(tester.getLastResponseAsString().contains(INERT_MARKUP));
	}

	@Test
	void buttonBodyMarkupIsExplicitlyTrustedWhenEscapingIsDisabled()
	{
		tester.startPage(new ButtonPage(false));

		assertEquals(INERT_MARKUP, tester.getTagByWicketId("button").getValue());
	}

	@Test
	void automaticLabelModelIsElementTextAndTagBodyIsMarkup()
	{
		tester.startPage(new LabelPage());

		String response = tester.getLastResponseAsString();
		assertTrue(response.contains(ESCAPED_INERT_MARKUP), response);
		assertFalse(response.contains(INERT_MARKUP), response);
		assertTrue(response.contains("<em>emphasis</em></label>"), response);
	}

	@Test
	void defaultOptionAndChoiceBodiesAreElementText()
	{
		tester.startPage(new ChoicePage(true));

		String response = tester.getLastResponseAsString();
		assertTrue(response.contains("value=\"\">" + ESCAPED_INERT_MARKUP + "</option>"),
			response);
		assertTrue(response.contains("value=\"1\">" + ESCAPED_INERT_MARKUP + "</option>"),
			response);
		assertFalse(response.contains("value=\"\">" + INERT_MARKUP + "</option>"), response);
		assertFalse(response.contains("value=\"1\">" + INERT_MARKUP + "</option>"), response);
	}

	@Test
	void optionBodyMarkupIsExplicitlyTrustedWhenEscapingIsDisabled()
	{
		tester.startPage(new ChoicePage(false));

		String response = tester.getLastResponseAsString();
		assertTrue(response.contains("value=\"\">" + INERT_MARKUP + "</option>"), response);
		assertTrue(response.contains("value=\"1\">" + INERT_MARKUP + "</option>"), response);
	}

	@Test
	void metadataAttributeValuesAndNamesAreAttributeText()
	{
		assertEquals(
			"<meta name=\"description\" content=\"" + ESCAPED_ATTRIBUTE_PAYLOAD + "\" />\n",
			MetaDataHeaderItem.forMetaTag("description", ATTRIBUTE_PAYLOAD).generateString());

		MetaDataHeaderItem item = new MetaDataHeaderItem(MetaDataHeaderItem.META_TAG);
		item.addTagAttribute("data\"name", "value");

		assertEquals("<meta data&quot;name=\"value\" />\n", item.generateString());
	}

	private static class ButtonPage extends WebPage implements IMarkupResourceStreamProvider
	{
		private static final long serialVersionUID = 1L;

		ButtonPage(boolean escapeModelStrings)
		{
			Form<Void> form = new Form<>("form");
			add(form);

			Button button = new Button("button", Model.of(INERT_MARKUP));
			button.setEscapeModelStrings(escapeModelStrings);
			form.add(button);
		}

		@Override
		public IResourceStream getMarkupResourceStream(MarkupContainer container,
			Class<?> containerClass)
		{
			return new StringResourceStream("<html><body><form wicket:id=\"form\">"
				+ "<button wicket:id=\"button\"></button></form></body></html>");
		}
	}

	private static class LabelPage extends WebPage implements IMarkupResourceStreamProvider
	{
		private static final long serialVersionUID = 1L;

		LabelPage()
		{
			Form<Void> form = new Form<>("form");
			add(form);

			TextField<String> modelField = new TextField<>("modelField", Model.of(""));
			modelField.setLabel(Model.of(INERT_MARKUP));
			form.add(modelField);
			form.add(new TextField<>("bodyField", Model.of("")));
		}

		@Override
		public IResourceStream getMarkupResourceStream(MarkupContainer container,
			Class<?> containerClass)
		{
			return new StringResourceStream("<html><body><form wicket:id=\"form\">"
				+ "<label wicket:for=\"modelField\"><wicket:label/></label>"
				+ "<input type=\"text\" wicket:id=\"modelField\"/>"
				+ "<label wicket:for=\"bodyField\"><wicket:label><em>emphasis</em></wicket:label></label>"
				+ "<input type=\"text\" wicket:id=\"bodyField\"/>"
				+ "</form></body></html>");
		}
	}

	private static class ChoicePage extends WebPage implements IMarkupResourceStreamProvider
	{
		private static final long serialVersionUID = 1L;

		ChoicePage(boolean escapeModelStrings)
		{
			Form<Void> form = new Form<>("form");
			add(form);

			DropDownChoice<String> choice = new DropDownChoice<String>("choice",
				Model.of((String)null), Arrays.asList("A", INERT_MARKUP))
			{
				private static final long serialVersionUID = 1L;

				@Override
				protected String getNullValidDisplayValue()
				{
					return INERT_MARKUP;
				}
			};
			choice.setNullValid(true);
			choice.setEscapeModelStrings(escapeModelStrings);
			form.add(choice);
		}

		@Override
		public IResourceStream getMarkupResourceStream(MarkupContainer container,
			Class<?> containerClass)
		{
			return new StringResourceStream("<html><body><form wicket:id=\"form\">"
				+ "<select wicket:id=\"choice\"></select></form></body></html>");
		}
	}
}
