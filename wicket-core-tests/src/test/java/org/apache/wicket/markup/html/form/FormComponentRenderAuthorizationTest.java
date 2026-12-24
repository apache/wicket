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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.apache.wicket.Component;
import org.apache.wicket.MarkupContainer;
import org.apache.wicket.authorization.Action;
import org.apache.wicket.authorization.IAuthorizationStrategy;
import org.apache.wicket.markup.IMarkupResourceStreamProvider;
import org.apache.wicket.markup.html.WebPage;
import org.apache.wicket.model.Model;
import org.apache.wicket.util.resource.IResourceStream;
import org.apache.wicket.util.resource.StringResourceStream;
import org.apache.wicket.util.tester.FormTester;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.Test;

/**
 * A form component whose render authorization changes after the page was rendered must not accept
 * the submitted value, even though the stored page still has the render decision from the earlier
 * render.
 */
class FormComponentRenderAuthorizationTest extends WicketTestCase
{
	private void denyRender(final String componentId)
	{
		tester.getApplication()
			.getSecuritySettings()
			.setAuthorizationStrategy(new IAuthorizationStrategy.AllowAllAuthorizationStrategy()
			{
				@Override
				public boolean isActionAuthorized(Component component, Action action)
				{
					return !(Component.RENDER.equals(action) && componentId.equals(component.getId()));
				}
			});
	}

	@Test
	void renderDeniedFieldAfterPageWasRenderedIsNotUpdated()
	{
		tester.startPage(TestPage.class);
		tester.assertRenderedPage(TestPage.class);

		denyRender("restricted");

		FormTester formTester = tester.newFormTester("form");
		formTester.setValue("allowed", "a");
		formTester.setValue("restricted", "r");
		formTester.submit("submit");

		TestPage page = (TestPage)tester.getLastRenderedPage();
		assertTrue(page.formSubmitted);
		assertEquals("a", page.allowed.getModelObject());
		assertEquals("initial", page.restricted.getModelObject());
	}

	/** */
	public static class TestPage extends WebPage implements IMarkupResourceStreamProvider
	{
		private static final long serialVersionUID = 1L;

		Form<Void> form;
		TextField<String> allowed;
		TextField<String> restricted;
		boolean formSubmitted;

		public TestPage()
		{
			add(form = new Form<Void>("form")
			{
				private static final long serialVersionUID = 1L;

				@Override
				protected void onSubmit()
				{
					formSubmitted = true;
				}
			});
			form.add(allowed = new TextField<>("allowed", Model.of("")));
			form.add(restricted = new TextField<>("restricted", Model.of("initial")));
			form.add(new Button("submit"));
		}

		@Override
		public IResourceStream getMarkupResourceStream(MarkupContainer container,
			Class<?> containerClass)
		{
			return new StringResourceStream("<html><body>" //
				+ "<form wicket:id=\"form\">" //
				+ "<input type=\"text\" wicket:id=\"allowed\"/>" //
				+ "<input type=\"text\" wicket:id=\"restricted\"/>" //
				+ "<button wicket:id=\"submit\"></button>" //
				+ "</form></body></html>");
		}
	}
}
