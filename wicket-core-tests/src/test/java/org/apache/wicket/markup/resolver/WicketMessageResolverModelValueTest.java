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
package org.apache.wicket.markup.resolver;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.apache.wicket.markup.html.WebPage;
import org.apache.wicket.markup.html.basic.Label;
import org.apache.wicket.model.Model;
import org.apache.wicket.util.WicketTestTag;
import org.apache.wicket.util.tester.WicketTestCase;
import org.apache.wicket.util.value.ValueMap;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Tests how {@literal <wicket:message>} writes a {@code ${name}} value that no child component
 * renders, and that is taken from the model or from a property of the surrounding component.
 */
@Tag(WicketTestTag.RAW_MARKUP_SINK)
class WicketMessageResolverModelValueTest extends WicketTestCase
{
	private static final String PAYLOAD = "<img src=x onerror=\"alert('1')\">&";

	private static final String ESCAPED = "&lt;img src=x onerror=&quot;alert(&#039;1&#039;)&quot;&gt;&amp;";

	public static class MessagePage extends WebPage
	{
		public MessagePage()
		{
			ValueMap values = new ValueMap();
			values.put("fromModel", PAYLOAD);
			setDefaultModel(new Model<>(values));

			add(new Label("escapingChild", PAYLOAD));
			add(new Label("markupChild", "<i>child</i>").setEscapeModelStrings(false));
		}

		public String getFromComponent()
		{
			return PAYLOAD;
		}
	}

	@Test
	void valueFromTheModelIsEscaped()
	{
		assertMessage("<b>" + ESCAPED + "</b>", "model");
	}

	@Test
	void valueFromTheComponentIsEscaped()
	{
		assertMessage("<b>" + ESCAPED + "</b>", "component");
	}

	@Test
	void blankEscapeAttributeKeepsTheDefault()
	{
		assertMessage("<b>" + ESCAPED + "</b>", "blank");
	}

	@Test
	void escapeFalseWritesTheValueAsMarkup()
	{
		assertMessage("<b>" + PAYLOAD + "</b>", "escapeFalse");
	}

	@Test
	void escapeTrueEscapesTheValueOnce()
	{
		assertMessage("&lt;b&gt;" + ESCAPED + "&lt;/b&gt;", "escapeTrue");
	}

	@Test
	void childComponentsKeepTheirOwnEscaping()
	{
		assertMessage("<b>" + ESCAPED + " <i>child</i></b>", "children");
	}

	private void assertMessage(String expected, String id)
	{
		tester.getApplication().getMarkupSettings().setStripWicketTags(true);
		tester.startPage(MessagePage.class);

		assertEquals(expected, tester.getTagById(id).getValue());
	}
}
