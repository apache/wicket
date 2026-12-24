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
package org.apache.wicket.markup.html.form;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.apache.wicket.MarkupContainer;
import org.apache.wicket.markup.IMarkupResourceStreamProvider;
import org.apache.wicket.markup.html.WebPage;
import org.apache.wicket.util.resource.IResourceStream;
import org.apache.wicket.util.resource.StringResourceStream;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.Test;

/**
 * Tests that the id of the hidden fields container, which includes {@link Form#getInputNamePrefix()},
 * is escaped where it is written into HTML and JavaScript.
 */
class FormHiddenFieldsIdEscapingTest extends WicketTestCase
{
	private static final String PREFIX = "x\"><img src=x onerror=alert(1)>'";

	private static final String ESCAPED_FOR_JAVASCRIPT =
		"x\\\"><img src=x onerror=alert(1)>\\'";

	private static class PrefixForm extends Form<Void>
	{
		private static final long serialVersionUID = 1L;

		PrefixForm(String id)
		{
			super(id);
		}

		@Override
		protected String getInputNamePrefix()
		{
			return PREFIX;
		}
	}

	public static class TestPage extends WebPage implements IMarkupResourceStreamProvider
	{
		private static final long serialVersionUID = 1L;

		public TestPage()
		{
			PrefixForm form = new PrefixForm("form");
			form.add(new Button("submit"));
			add(form);
		}

		@Override
		public IResourceStream getMarkupResourceStream(MarkupContainer container,
			Class<?> containerClass)
		{
			return new StringResourceStream(
				"<html><body><form wicket:id=\"form\" method=\"get\">" +
					"<button wicket:id=\"submit\"></button></form></body></html>");
		}
	}

	@Test
	void hiddenFieldsIdIsEscapedInMarkupAndScripts()
	{
		tester.startPage(TestPage.class);
		String markup = tester.getLastResponseAsString();
		assertFalse(markup.contains(PREFIX), markup);
		assertTrue(markup.contains("id=\"x&quot;&gt;&lt;img src=x onerror=alert(1)&gt;&#039;"),
			markup);

		Form<Void> form = (Form<Void>)tester.getLastRenderedPage().get("form");
		Button submit = (Button)form.get("submit");

		String listenerScript = form.getJsForListenerUrl("/listener").toString();
		assertFalse(listenerScript.contains("document.getElementById('" + PREFIX), listenerScript);
		assertTrue(listenerScript.contains(ESCAPED_FOR_JAVASCRIPT), listenerScript);

		String submitterScript = form.getJsForSubmitter(submit, false).toString();
		assertFalse(submitterScript.contains("document.getElementById('" + PREFIX),
			submitterScript);
		assertTrue(submitterScript.contains(ESCAPED_FOR_JAVASCRIPT), submitterScript);
	}
}
