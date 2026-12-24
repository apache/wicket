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
package org.apache.wicket.ajax;

import static org.junit.jupiter.api.Assertions.assertFalse;

import org.apache.wicket.Component;
import org.apache.wicket.MarkupContainer;
import org.apache.wicket.ajax.markup.html.AjaxLink;
import org.apache.wicket.authorization.Action;
import org.apache.wicket.authorization.IAuthorizationStrategy;
import org.apache.wicket.markup.IMarkupResourceStreamProvider;
import org.apache.wicket.markup.html.WebMarkupContainer;
import org.apache.wicket.markup.html.WebPage;
import org.apache.wicket.markup.html.basic.Label;
import org.apache.wicket.util.resource.IResourceStream;
import org.apache.wicket.util.resource.StringResourceStream;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.Test;

/**
 * Tests that a partial page update honors the current render authorization of the ancestors of an
 * updated component.
 */
class AjaxParentRenderAuthorizationTest extends WicketTestCase
{
	private static final String SECRET = "secret-must-not-be-updated";

	private static class DenyParentRenderStrategy extends IAuthorizationStrategy.AllowAllAuthorizationStrategy
	{
		@Override
		public boolean isActionAuthorized(Component component, Action action)
		{
			return !(action == Component.RENDER && "parent".equals(component.getId()));
		}
	}

	public static class TestPage extends WebPage implements IMarkupResourceStreamProvider
	{
		private static final long serialVersionUID = 1L;

		public TestPage()
		{
			Label secret = new Label("secret", SECRET);
			secret.setOutputMarkupId(true);

			WebMarkupContainer parent = new WebMarkupContainer("parent");
			parent.add(secret);
			add(parent);

			add(new AjaxLink<Void>("update")
			{
				private static final long serialVersionUID = 1L;

				@Override
				public void onClick(AjaxRequestTarget target)
				{
					target.add(secret);
				}
			});
		}

		@Override
		public IResourceStream getMarkupResourceStream(MarkupContainer container,
			Class<?> containerClass)
		{
			return new StringResourceStream(
				"<html><body><div wicket:id=\"parent\"><span wicket:id=\"secret\">secret</span></div>" +
					"<a wicket:id=\"update\" href=\"#\">update</a></body></html>");
		}
	}

	@Test
	void componentUnderDeniedParentIsNotUpdated()
	{
		tester.getApplication().getSecuritySettings()
			.setAuthorizationStrategy(new DenyParentRenderStrategy());

		tester.startPage(TestPage.class);
		assertFalse(tester.getLastResponseAsString().contains(SECRET),
			"a page render must not render a component below a denied parent");

		tester.executeAjaxEvent("update", "click");

		assertFalse(tester.getLastResponseAsString().contains(SECRET),
			"a partial update must not render a component below a denied parent");
	}
}
