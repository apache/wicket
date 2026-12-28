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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.stream.Collectors;

import org.apache.wicket.Component;
import org.apache.wicket.extensions.markup.html.form.palette.component.AbstractOptions;
import org.apache.wicket.markup.html.WebPage;
import org.apache.wicket.markup.html.form.Form;
import org.apache.wicket.markup.html.form.IChoiceRenderer;
import org.apache.wicket.model.IModel;
import org.apache.wicket.model.util.ListModel;
import org.apache.wicket.util.WicketTestTag;
import org.apache.wicket.util.tester.FormTester;
import org.apache.wicket.util.tester.TagTester;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * {@link AbstractOptions} escapes the value attribute of an option regardless of
 * {@code escapeModelStrings}, which applies to the display value only.
 */
class PaletteOptionIdEscapingTest extends WicketTestCase
{
	private static final String SELECTED_ID = "x\" data-foo=\"1";

	private static final String CHOICE_ID = "y\" data-bar=\"2";

	public static class OptionIdPage extends WebPage
	{
		final IModel<List<String>> selected = new ListModel<>(
			new ArrayList<>(Arrays.asList(SELECTED_ID)));

		OptionIdPage()
		{
			Form<Object> form = new Form<>("form");
			add(form);

			IChoiceRenderer<String> renderer = new IChoiceRenderer<String>()
			{
				@Override
				public Object getDisplayValue(String s)
				{
					return "<b>display</b>";
				}

				@Override
				public String getIdValue(String s, int index)
				{
					return s;
				}
			};

			IModel<List<String>> all = new ListModel<>(
				new ArrayList<>(Arrays.asList(SELECTED_ID, CHOICE_ID)));

			form.add(new Palette<String>("palette", selected, all, renderer, 10, true)
			{
				@Override
				protected Component newChoicesComponent()
				{
					return super.newChoicesComponent().setEscapeModelStrings(false);
				}

				@Override
				protected Component newSelectionComponent()
				{
					return super.newSelectionComponent().setEscapeModelStrings(false);
				}

				@Override
				protected boolean localizeDisplayValues()
				{
					return false;
				}
			});
		}
	}

	@Test
	@Tag(WicketTestTag.RAW_MARKUP_SINK)
	void optionIdIsEscapedWhenModelStringsAreNotEscaped()
	{
		tester.startPage(new OptionIdPage());

		String response = tester.getLastResponseAsString();
		assertTrue(response.contains("<option value=\"x&quot; data-foo=&quot;1\""),
			"the id of a selected option should be escaped");
		assertTrue(response.contains("<option value=\"y&quot; data-bar=&quot;2\""),
			"the id of an available option should be escaped");
		assertFalse(response.contains("data-foo=\"1\""),
			"the id of a selected option should not be able to add another attribute");
		assertFalse(response.contains("data-bar=\"2\""),
			"the id of an available option should not be able to add another attribute");
	}

	@Test
	@Tag(WicketTestTag.RAW_MARKUP_SINK)
	void displayValueFollowsEscapeModelStrings()
	{
		tester.startPage(new OptionIdPage());

		assertTrue(tester.getLastResponseAsString().contains("><b>display</b></option>"),
			"the display value should not be escaped when escapeModelStrings is false");
	}

	@Test
	void escapedIdRoundTripsOnSubmit()
	{
		OptionIdPage page = tester.startPage(new OptionIdPage());

		String recorderValue = TagTester
			.createTags(tester.getLastResponseAsString(),
				tag -> "option".equalsIgnoreCase(tag.getName()), false)
			.stream()
			.map(option -> option.getAttribute("value"))
			.collect(Collectors.joining(","));

		FormTester formTester = tester.newFormTester("form");
		formTester.setValue("palette:recorder", recorderValue);
		formTester.submit();

		assertEquals(new HashSet<>(Arrays.asList(SELECTED_ID, CHOICE_ID)),
			new HashSet<>(page.selected.getObject()));
	}
}
