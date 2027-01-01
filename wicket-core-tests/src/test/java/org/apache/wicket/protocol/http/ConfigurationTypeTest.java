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
package org.apache.wicket.protocol.http;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.apache.wicket.Application;
import org.apache.wicket.MarkupContainer;
import org.apache.wicket.Page;
import org.apache.wicket.RuntimeConfigurationType;
import org.apache.wicket.markup.IMarkupResourceStreamProvider;
import org.apache.wicket.markup.html.WebPage;
import org.apache.wicket.markup.html.pages.InternalErrorPage;
import org.apache.wicket.protocol.http.mock.MockServletContext;
import org.apache.wicket.util.resource.IResourceStream;
import org.apache.wicket.util.resource.StringResourceStream;
import org.apache.wicket.util.tester.WicketTester;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * Tests the configuration type of an application that does not override
 * {@link Application#getConfigurationType()}
 */
class ConfigurationTypeTest
{
	private WicketTester tester;

	@AfterEach
	void destroy()
	{
		tester.destroy();
	}

	@Test
	void deploymentWithoutConfiguration()
	{
		startApplication(null);

		assertEquals(RuntimeConfigurationType.DEPLOYMENT,
			tester.getApplication().getConfigurationType());
		assertFalse(tester.getApplication().getDebugSettings().isDevelopmentUtilitiesEnabled());

		tester.startPage(FailingPage.class);
		tester.assertRenderedPage(InternalErrorPage.class);
		assertFalse(tester.getLastResponseAsString().contains(FailingPage.MESSAGE));
	}

	@Test
	void developmentWhenConfigured()
	{
		startApplication("development");

		assertEquals(RuntimeConfigurationType.DEVELOPMENT,
			tester.getApplication().getConfigurationType());

		tester.startPage(FailingPage.class);
		assertTrue(tester.getLastResponseAsString().contains(FailingPage.MESSAGE));
	}

	@Test
	void developmentInTests()
	{
		tester = new WicketTester(new TestApplication());

		assertEquals(RuntimeConfigurationType.DEVELOPMENT,
			tester.getApplication().getConfigurationType());
	}

	private void startApplication(String configuration)
	{
		TestApplication application = new TestApplication();
		MockServletContext context = new MockServletContext(application, null);
		context.addInitParameter(Application.CONFIGURATION, configuration);
		tester = new WicketTester(application, context);
		tester.setExposeExceptions(false);
	}

	private static class TestApplication extends WebApplication
	{
		@Override
		public Class<? extends Page> getHomePage()
		{
			return FailingPage.class;
		}
	}

	/**
	 * A page that can't be rendered
	 */
	public static class FailingPage extends WebPage implements IMarkupResourceStreamProvider
	{
		private static final long serialVersionUID = 1L;

		static final String MESSAGE = "only for the developer";

		@Override
		protected void onBeforeRender()
		{
			super.onBeforeRender();
			throw new IllegalStateException(MESSAGE);
		}

		@Override
		public IResourceStream getMarkupResourceStream(MarkupContainer container,
			Class<?> containerClass)
		{
			return new StringResourceStream("<html></html>");
		}
	}
}
