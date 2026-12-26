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
package org.apache.wicket.session;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumSet;
import java.util.Set;

import jakarta.servlet.SessionTrackingMode;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;

import org.apache.wicket.MarkupContainer;
import org.apache.wicket.markup.IMarkupResourceStreamProvider;
import org.apache.wicket.markup.html.WebPage;
import org.apache.wicket.markup.html.link.Link;
import org.apache.wicket.mock.MockApplication;
import org.apache.wicket.protocol.http.WebApplication;
import org.apache.wicket.protocol.http.mock.MockServletContext;
import org.apache.wicket.protocol.http.servlet.ServletWebRequest;
import org.apache.wicket.protocol.http.servlet.ServletWebResponse;
import org.apache.wicket.util.resource.IResourceStream;
import org.apache.wicket.util.resource.StringResourceStream;
import org.apache.wicket.util.tester.WicketTestCase;
import org.apache.wicket.util.tester.WicketTester;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Tests the URLs for a client that has not sent the session cookie, and that a client that never
 * does gets the page.
 */
class SessionIdInUrlsTest extends WicketTestCase
{
	private static final String SESSION_ID = ";jsessionid=1";

	private final Set<SessionTrackingMode> trackingModes = EnumSet.of(SessionTrackingMode.COOKIE,
		SessionTrackingMode.URL);

	@Override
	protected WebApplication newApplication()
	{
		return new MockApplication();
	}

	@Override
	protected WicketTester newWicketTester(WebApplication app)
	{
		return new WicketTester(app, new MockServletContext(app, null)
		{
			@Override
			public Set<SessionTrackingMode> getEffectiveSessionTrackingModes()
			{
				return trackingModes;
			}
		});
	}

	@BeforeEach
	void before()
	{
		tester.getApplication().mountPage("stateful", StatefulPage.class);
	}

	/**
	 * Encodes a URL with a servlet container that adds the id of the session.
	 */
	private void assertUrls(String expected)
	{
		HttpServletResponse container = new HttpServletResponseWrapper(tester.getResponse())
		{
			@Override
			public String encodeURL(String url)
			{
				return url + SESSION_ID;
			}

			@Override
			public String encodeRedirectURL(String url)
			{
				return url + SESSION_ID;
			}
		};
		ServletWebResponse response = new ServletWebResponse(
			(ServletWebRequest)tester.getRequestCycle().getRequest(), container);

		assertEquals(expected, response.encodeURL("http://localhost/stateful"));
		assertEquals(expected, response.encodeRedirectURL("http://localhost/stateful"));
	}

	@Test
	void urlsHaveNoSessionId()
	{
		assertUrls("http://localhost/stateful");
	}

	@Test
	void urlsHaveTheSessionIdIfAllowed()
	{
		tester.getApplication().getSecuritySettings().setSessionIdInUrls(true);

		assertUrls("http://localhost/stateful" + SESSION_ID);
	}

	@Test
	void urlsHaveTheSessionIdIfThereIsNoCookieForIt()
	{
		trackingModes.remove(SessionTrackingMode.COOKIE);

		assertUrls("http://localhost/stateful" + SESSION_ID);
	}

	@Test
	void aClientWithoutTheSessionGetsThePageAtItsUrl()
	{
		tester.setFollowRedirects(false);
		tester.executeUrl("stateful");
		assertTrue(tester.getLastResponse().isRedirect());
		assertEquals("./stateful?0", tester.getLastResponse().getRedirectLocation());

		tester.getSession().invalidateNow();
		tester.executeUrl("stateful?0");

		assertFalse(tester.getLastResponse().isRedirect());
		tester.assertContains("stateful page");
	}

	public static class StatefulPage extends WebPage implements IMarkupResourceStreamProvider
	{
		private static final long serialVersionUID = 1L;

		public StatefulPage()
		{
			add(new Link<Void>("link")
			{
				private static final long serialVersionUID = 1L;

				@Override
				public void onClick()
				{
				}
			});
		}

		@Override
		public IResourceStream getMarkupResourceStream(MarkupContainer container,
			Class<?> containerClass)
		{
			return new StringResourceStream(
				"<html><body><a wicket:id=\"link\">stateful page</a></body></html>");
		}
	}
}
