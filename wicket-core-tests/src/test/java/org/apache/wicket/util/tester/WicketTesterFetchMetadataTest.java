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
package org.apache.wicket.util.tester;

import static org.apache.wicket.protocol.http.FetchMetadataResourceIsolationPolicy.SEC_FETCH_DEST_HEADER;
import static org.apache.wicket.protocol.http.FetchMetadataResourceIsolationPolicy.SEC_FETCH_MODE_HEADER;
import static org.apache.wicket.protocol.http.FetchMetadataResourceIsolationPolicy.SEC_FETCH_SITE_HEADER;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Collections;
import java.util.List;

import org.apache.wicket.MarkupContainer;
import org.apache.wicket.RestartResponseException;
import org.apache.wicket.ajax.AjaxRequestTarget;
import org.apache.wicket.ajax.markup.html.AjaxLink;
import org.apache.wicket.markup.IMarkupResourceStreamProvider;
import org.apache.wicket.markup.html.WebPage;
import org.apache.wicket.markup.html.link.Link;
import org.apache.wicket.protocol.http.mock.MockHttpServletRequest;
import org.apache.wicket.util.resource.IResourceStream;
import org.apache.wicket.util.resource.StringResourceStream;
import org.junit.jupiter.api.Test;

/**
 * The Fetch Metadata headers {@link BaseWicketTester} sends.
 */
class WicketTesterFetchMetadataTest extends WicketTestCase
{
	@Test
	void aStartedPageIsStartedByTheUser()
	{
		tester.startPage(LinksPage.class);

		assertFetchMetadata(tester.getLastRequest(), "none", "navigate", "document");
	}

	@Test
	void aLinkIsClickedOnTheSameOrigin()
	{
		tester.startPage(LinksPage.class);
		tester.setFollowRedirects(false);
		tester.clickLink("link");

		assertFetchMetadata(tester.getLastRequest(), "same-origin", "navigate", "document");
	}

	@Test
	void anAjaxRequestIsMadeFromTheSameOrigin()
	{
		tester.startPage(LinksPage.class);
		tester.clickLink("ajaxLink");

		assertFetchMetadata(tester.getLastRequest(), "same-origin", "cors", "empty");
	}

	@Test
	void aRedirectKeepsTheSiteOfTheRequestThatCausedIt()
	{
		tester.startPage(RedirectingPage.class);

		tester.assertRenderedPage(LinksPage.class);
		assertEquals("none", tester.getPreviousRequests().get(0).getHeader(SEC_FETCH_SITE_HEADER));
		assertFetchMetadata(tester.getLastRequest(), "none", "navigate", "document");
	}

	@Test
	void aHeaderTheTestSetIsKept()
	{
		tester.startPage(LinksPage.class);
		tester.setFollowRedirects(false);
		tester.addRequestHeader("Sec-Fetch-Site", "same-site");
		tester.clickLink("link");

		MockHttpServletRequest request = tester.getLastRequest();
		assertEquals(List.of("same-site"),
			Collections.list(request.getHeaders(SEC_FETCH_SITE_HEADER)));
		assertEquals("navigate", request.getHeader(SEC_FETCH_MODE_HEADER));
	}

	@Test
	void noFetchMetadataWhenDisabled()
	{
		tester.setFetchMetadataEnabled(false);
		tester.startPage(LinksPage.class);
		tester.clickLink("ajaxLink");

		MockHttpServletRequest request = tester.getLastRequest();
		assertNull(request.getHeader(SEC_FETCH_SITE_HEADER));
		assertNull(request.getHeader(SEC_FETCH_MODE_HEADER));
		assertNull(request.getHeader(SEC_FETCH_DEST_HEADER));
	}

	private static void assertFetchMetadata(MockHttpServletRequest request, String site,
		String mode, String dest)
	{
		assertEquals(site, request.getHeader(SEC_FETCH_SITE_HEADER));
		assertEquals(mode, request.getHeader(SEC_FETCH_MODE_HEADER));
		assertEquals(dest, request.getHeader(SEC_FETCH_DEST_HEADER));
	}

	public static class LinksPage extends WebPage implements IMarkupResourceStreamProvider
	{
		private static final long serialVersionUID = 1L;

		public LinksPage()
		{
			add(new Link<Void>("link")
			{
				private static final long serialVersionUID = 1L;

				@Override
				public void onClick()
				{
				}
			});
			add(new AjaxLink<Void>("ajaxLink")
			{
				private static final long serialVersionUID = 1L;

				@Override
				public void onClick(AjaxRequestTarget target)
				{
				}
			});
		}

		@Override
		public IResourceStream getMarkupResourceStream(MarkupContainer container,
			Class<?> containerClass)
		{
			return new StringResourceStream(
				"<html><body><a wicket:id='link'></a><a wicket:id='ajaxLink'></a></body></html>");
		}
	}

	public static class RedirectingPage extends WebPage
	{
		private static final long serialVersionUID = 1L;

		public RedirectingPage()
		{
			throw new RestartResponseException(LinksPage.class);
		}
	}
}
