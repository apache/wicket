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
package org.apache.wicket.devutils;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.apache.wicket.devutils.inspector.InspectorPage;
import org.apache.wicket.devutils.inspector.LiveSessionsPage;
import org.apache.wicket.devutils.inspector.RequestsPage;
import org.apache.wicket.devutils.pagestore.PageStorePage;
import org.apache.wicket.util.tester.DummyHomePage;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The default Content Security Policy blocks {@code javascript:} URLs, so the development pages go
 * back with an event handler.
 */
class GoBackLinkTest extends WicketTestCase
{
	@BeforeEach
	void enableDevelopmentUtilities()
	{
		tester.getApplication().getDebugSettings().setDevelopmentUtilitiesEnabled(true);
	}

	@Test
	void inspectorPage()
	{
		DummyHomePage inspected = tester.startPage(DummyHomePage.class);
		tester.startPage(new InspectorPage(inspected.getPageReference()));
		assertGoesBackWithAnEventHandler();
	}

	@Test
	void liveSessionsPage()
	{
		tester.startPage(LiveSessionsPage.class);
		assertGoesBackWithAnEventHandler();
	}

	@Test
	void requestsPage()
	{
		tester.startPage(new RequestsPage(null));
		assertGoesBackWithAnEventHandler();
	}

	@Test
	void pageStorePage()
	{
		tester.startPage(PageStorePage.class);
		assertGoesBackWithAnEventHandler();
	}

	private void assertGoesBackWithAnEventHandler()
	{
		String markupId = tester.getComponentFromLastRenderedPage("goBack").getMarkupId();
		String response = tester.getLastResponseAsString();
		assertFalse(response.contains("javascript:"), response);
		assertTrue(response.contains("Wicket.Event.add('" + markupId + "', 'click'"), response);
	}
}
