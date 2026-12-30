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

import java.util.HashMap;
import java.util.Map;

import org.apache.wicket.MarkupContainer;
import org.apache.wicket.markup.IMarkupCacheKeyProvider;
import org.apache.wicket.markup.IMarkupResourceStreamProvider;
import org.apache.wicket.markup.html.WebPage;
import org.apache.wicket.markup.html.basic.Label;
import org.apache.wicket.model.Model;
import org.apache.wicket.util.WicketTestTag;
import org.apache.wicket.util.resource.IResourceStream;
import org.apache.wicket.util.resource.StringResourceStream;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Tests which parts of a {@literal <wicket:message>} are escaped: the text of the bundle, the
 * {@code ${name}} values taken from the model or from the surrounding component, and the output of
 * child components.
 */
@Tag(WicketTestTag.RAW_MARKUP_SINK)
class WicketMessageResolverModelValueTest extends WicketTestCase
{
	private static final String PAYLOAD = "<img src=x onerror=\"alert('1')\">&";

	private static final String ESCAPED = "&lt;img src=x " +
		"onerror=&quot;alert(&#039;1&#039;)&quot;&gt;&amp;";

	/** The spellings that all ask for the default. */
	private static final String[] ESCAPING = { "", "escape=\"\"", "escape=\"true\"" };

	private static final String NOT_ESCAPING = "escape=\"false\"";

	private static final String CHILDREN = "<wicket:container wicket:id=\"escapingChild\"/>" +
		"<wicket:container wicket:id=\"markupChild\"/>";

	public static class MessagePage extends WebPage
		implements
			IMarkupResourceStreamProvider,
			IMarkupCacheKeyProvider
	{
		private final String message;

		MessagePage(String key, String attribute, String body)
		{
			message = "<wicket:message key=\"" + key + "\" " + attribute + ">" + body +
				"</wicket:message>";

			HashMap<String, String> values = new HashMap<>();
			values.put("fromModel", PAYLOAD);
			values.put("it's & more", PAYLOAD);
			setDefaultModel(new Model<>(values));

			add(new Label("escapingChild", PAYLOAD));
			add(new Label("markupChild", "<i>child</i>").setEscapeModelStrings(false));
		}

		public String getFromComponent()
		{
			return PAYLOAD;
		}

		public Map<String, String> getNothing()
		{
			return Map.of();
		}

		@Override
		public IResourceStream getMarkupResourceStream(MarkupContainer container,
			Class<?> containerClass)
		{
			return new StringResourceStream(
				"<html><body><p id=\"message\">" + message + "</p></body></html>");
		}

		@Override
		public String getCacheKey(MarkupContainer container, Class<?> containerClass)
		{
			return null;
		}
	}

	@BeforeEach
	void stripWicketTags()
	{
		tester.getApplication().getMarkupSettings().setStripWicketTags(true);
		tester.getApplication().getDebugSettings().setComponentUseCheck(false);
	}

	@Test
	void bundleTextIsEscaped()
	{
		assertEscaped("&lt;b&gt;it&#039;s&lt;/b&gt; &amp; more", "text");
		assertNotEscaped("<b>it's</b> & more", "text");
	}

	@Test
	void valueFromTheModelIsEscaped()
	{
		assertEscaped("&lt;b&gt;" + ESCAPED + "&lt;/b&gt;", "model");
		assertNotEscaped("<b>" + PAYLOAD + "</b>", "model");
	}

	@Test
	void valueFromTheComponentIsEscaped()
	{
		assertEscaped("&lt;b&gt;" + ESCAPED + "&lt;/b&gt;", "component");
		assertNotEscaped("<b>" + PAYLOAD + "</b>", "component");
	}

	@Test
	void childComponentsKeepTheirOwnEscaping()
	{
		assertEscaped("&lt;b&gt;" + ESCAPED + " <i>child</i>&lt;/b&gt;", "children", CHILDREN);
		assertNotEscaped("<b>" + ESCAPED + " <i>child</i></b>", "children", CHILDREN);
	}

	@Test
	void variableNameIsNotEscapedBeforeItIsLookedUp()
	{
		assertEscaped("&lt;b&gt;" + ESCAPED + "&lt;/b&gt;", "quotedName");
		assertNotEscaped("<b>" + PAYLOAD + "</b>", "quotedName");
	}

	@Test
	void escapedDollarSignIsNotAVariable()
	{
		assertEscaped("&lt;b&gt;${fromModel}&lt;/b&gt;", "literal");
		assertNotEscaped("<b>${fromModel}</b>", "literal");
	}

	@Test
	void nameOfAnUnknownVariableIsEscaped()
	{
		tester.getApplication().getResourceSettings().setThrowExceptionOnMissingResource(false);

		assertEscaped("&lt;b&gt;### VARIABLE NOT FOUND: nothing[&lt;i&gt;] ###&lt;/b&gt;",
			"notFound");
	}

	@Test
	void bodyOfAMissingMessageIsMarkup()
	{
		tester.getApplication().getResourceSettings().setThrowExceptionOnMissingResource(false);

		assertEscaped("<i>default</i>", "noSuchKey", "<i>default</i>");
	}

	private void assertEscaped(String expected, String key)
	{
		assertEscaped(expected, key, "");
	}

	private void assertEscaped(String expected, String key, String body)
	{
		for (String attribute : ESCAPING)
		{
			assertMessage(expected, key, attribute, body);
		}
	}

	private void assertNotEscaped(String expected, String key)
	{
		assertNotEscaped(expected, key, "");
	}

	private void assertNotEscaped(String expected, String key, String body)
	{
		assertMessage(expected, key, NOT_ESCAPING, body);
	}

	private void assertMessage(String expected, String key, String attribute, String body)
	{
		tester.startPage(new MessagePage(key, attribute, body));

		assertEquals(expected, tester.getTagById("message").getValue(), "with [" + attribute + "]");
	}
}
