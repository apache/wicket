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

import static org.apache.wicket.protocol.http.FetchMetadataResourceIsolationPolicy.CORS;
import static org.apache.wicket.protocol.http.FetchMetadataResourceIsolationPolicy.CROSS_SITE;
import static org.apache.wicket.protocol.http.FetchMetadataResourceIsolationPolicy.DEST_DOCUMENT;
import static org.apache.wicket.protocol.http.FetchMetadataResourceIsolationPolicy.DEST_EMBED;
import static org.apache.wicket.protocol.http.FetchMetadataResourceIsolationPolicy.DEST_IMAGE;
import static org.apache.wicket.protocol.http.FetchMetadataResourceIsolationPolicy.DEST_OBJECT;
import static org.apache.wicket.protocol.http.FetchMetadataResourceIsolationPolicy.DEST_SCRIPT;
import static org.apache.wicket.protocol.http.FetchMetadataResourceIsolationPolicy.MODE_NAVIGATE;
import static org.apache.wicket.protocol.http.FetchMetadataResourceIsolationPolicy.MODE_NO_CORS;
import static org.apache.wicket.protocol.http.FetchMetadataResourceIsolationPolicy.SAME_ORIGIN;
import static org.apache.wicket.protocol.http.FetchMetadataResourceIsolationPolicy.SAME_SITE;
import static org.apache.wicket.protocol.http.FetchMetadataResourceIsolationPolicy.SEC_FETCH_DEST_HEADER;
import static org.apache.wicket.protocol.http.FetchMetadataResourceIsolationPolicy.SEC_FETCH_MODE_HEADER;
import static org.apache.wicket.protocol.http.FetchMetadataResourceIsolationPolicy.SEC_FETCH_SITE_HEADER;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.wicket.MarkupContainer;
import org.apache.wicket.core.request.handler.IPageClassRequestHandler;
import org.apache.wicket.markup.IMarkupResourceStreamProvider;
import org.apache.wicket.markup.html.WebPage;
import org.apache.wicket.markup.html.link.Link;
import org.apache.wicket.mock.MockApplication;
import org.apache.wicket.protocol.http.ResourceIsolationRequestCycleListener.CsrfAction;
import org.apache.wicket.protocol.http.mock.MockHttpServletRequest;
import org.apache.wicket.request.IRequestHandler;
import org.apache.wicket.request.Request;
import org.apache.wicket.request.Url;
import org.apache.wicket.request.component.IRequestablePage;
import org.apache.wicket.request.http.WebRequest;
import org.apache.wicket.request.mapper.AbstractMapper;
import org.apache.wicket.request.mapper.parameter.PageParameters;
import org.apache.wicket.request.resource.IResource;
import org.apache.wicket.request.resource.ResourceReference;
import org.apache.wicket.util.resource.IResourceStream;
import org.apache.wicket.util.resource.StringResourceStream;
import org.apache.wicket.util.tester.WicketTester;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * Which requests of another origin {@link ResourceIsolationRequestCycleListener} lets render a
 * page.
 */
class ResourceIsolationRenderTest
{
	private static final String EMPTY = "empty";

	private static int created;

	private static int rendered;

	private static int clicked;

	private WicketTester tester;

	@AfterEach
	void destroy()
	{
		tester.destroy();
	}

	@Test
	void anotherOriginCannotLoadAPageAsASubresource()
	{
		start(config -> {
		});

		for (String site : new String[] { CROSS_SITE, SAME_SITE })
		{
			assertRefused(site, MODE_NO_CORS, DEST_SCRIPT);
			assertRefused(site, MODE_NO_CORS, DEST_IMAGE);
			assertRefused(site, MODE_NO_CORS, EMPTY);
			assertRefused(site, CORS, EMPTY);
		}
	}

	@Test
	void anotherOriginCannotLoadAPageInAnObjectOrEmbed()
	{
		start(config -> {
		});

		assertRefused(CROSS_SITE, MODE_NAVIGATE, DEST_OBJECT);
		assertRefused(CROSS_SITE, MODE_NAVIGATE, DEST_EMBED);
	}

	@Test
	void anotherOriginCanNavigateToAPage()
	{
		start(config -> {
		});

		assertRendered(CROSS_SITE, MODE_NAVIGATE, DEST_DOCUMENT);
		assertRendered(CROSS_SITE, MODE_NAVIGATE, "iframe");
		assertRendered(SAME_SITE, MODE_NAVIGATE, DEST_DOCUMENT);
	}

	/** A payment or identity provider sends the user back this way. */
	@Test
	void aFormOfAnotherOriginCanPostToAPage()
	{
		start(config -> {
		});

		tester.getRequest().setMethod("POST");

		assertRendered(CROSS_SITE, MODE_NAVIGATE, DEST_DOCUMENT);
	}

	@Test
	void theApplicationItselfCanLoadAPageInAnyWay()
	{
		start(config -> {
		});

		assertRendered(SAME_ORIGIN, CORS, EMPTY);
		assertRendered(SAME_ORIGIN, MODE_NAVIGATE, DEST_OBJECT);
	}

	@Test
	void aTrustedSiblingOriginCanLoadAPageInAnyWay()
	{
		start(config -> config
			.setPolicies(new FetchMetadataResourceIsolationPolicy().setSameSiteAllowed(true)));

		assertRendered(SAME_SITE, CORS, EMPTY);
		assertRefused(CROSS_SITE, CORS, EMPTY);
	}

	/**
	 * Crawlers, monitoring and other clients that are no browser send no Fetch Metadata. An unknown
	 * outcome aborts a listener invocation by default, but never a render.
	 */
	@Test
	void aRequestWithoutFetchMetadataIsRendered()
	{
		start(config -> {
		});
		tester.setFetchMetadataEnabled(false);

		tester.executeUrl("page");

		assertEquals(HttpServletResponse.SC_OK, tester.getLastResponse().getStatus());
		assertEquals(1, created);
	}

	@Test
	void aStoredPageIsNotRenderedForAnotherOrigin()
	{
		start(config -> {
		});
		tester.startPage(TestPage.class);
		int pageId = tester.getLastRenderedPage().getPageId();
		rendered = 0;

		request(CROSS_SITE, CORS, EMPTY, "wicket/page?" + pageId);

		assertEquals(HttpServletResponse.SC_FORBIDDEN, tester.getLastResponse().getStatus());
		assertEquals(0, rendered);
	}

	@Test
	void theCheckOfRendersCanBeTurnedOffOnItsOwn()
	{
		start(config -> config.setRenderChecked(false));

		assertRendered(CROSS_SITE, MODE_NO_CORS, DEST_SCRIPT);
		assertListenerRefused();
	}

	@Test
	void anExemptedPathIsRendered()
	{
		start(config -> config.addExemptedPaths("/page"));

		assertRendered(CROSS_SITE, CORS, EMPTY);
	}

	@Test
	void onlyTheActionAllowRendersADisallowedPage()
	{
		start(config -> config.setDisallowedOutcomeAction(CsrfAction.SUPPRESS));
		assertRefused(CROSS_SITE, CORS, EMPTY);
		tester.destroy();

		start(config -> config.setDisallowedOutcomeAction(CsrfAction.ALLOW));
		assertRendered(CROSS_SITE, CORS, EMPTY);
	}

	@Test
	void aPolicyCanOpenOnePageToOtherOriginsWithoutOpeningItsListeners()
	{
		List<Integer> createdWhenAsked = new ArrayList<>();
		start(config -> config.setPolicies(new IResourceIsolationPolicy()
		{
			@Override
			public ResourceIsolationOutcome isRequestAllowed(HttpServletRequest request,
				IRequestablePage targetPage)
			{
				return ResourceIsolationOutcome.UNKNOWN;
			}

			@Override
			public ResourceIsolationOutcome isRenderAllowed(HttpServletRequest request,
				IPageClassRequestHandler target)
			{
				Class<?> pageClass = target.getPageClass();
				createdWhenAsked.add(created);
				return TestPage.class.equals(pageClass) ? ResourceIsolationOutcome.ALLOWED
					: ResourceIsolationOutcome.UNKNOWN;
			}
		}, new FetchMetadataResourceIsolationPolicy()));

		assertRendered(CROSS_SITE, CORS, EMPTY);
		int createdBefore = createdWhenAsked.get(0);
		assertEquals(0, createdBefore, "the policy is asked before the page is created");
		assertListenerRefused();
	}

	/** A policy from before the check of renders applies the rules for a listener invocation. */
	@Test
	void aPolicyThatOnlyKnowsListenerInvocationsDoesNotDecideOnRenders()
	{
		start(config -> config.setPolicies(
			(request, page) -> IResourceIsolationPolicy.ResourceIsolationOutcome.DISALLOWED));

		assertRendered(CROSS_SITE, MODE_NAVIGATE, DEST_DOCUMENT);
	}

	/** The error page of a missing image that another site shows, for instance. */
	@Test
	void anErrorPageIsRenderedForAnyRequest()
	{
		start(config -> {
		});
		MockHttpServletRequest request = new MockHttpServletRequest(tester.getApplication(),
			tester.getHttpSession(), tester.getServletContext())
		{
			@Override
			public DispatcherType getDispatcherType()
			{
				return DispatcherType.ERROR;
			}
		};
		request.setURL("page");
		request.addHeader(SEC_FETCH_SITE_HEADER, CROSS_SITE);
		request.addHeader(SEC_FETCH_MODE_HEADER, MODE_NO_CORS);
		request.addHeader(SEC_FETCH_DEST_HEADER, DEST_IMAGE);

		tester.processRequest(request);

		assertEquals(1, created);
	}

	/** The status tells that the application failed, not that the request was refused. */
	@Test
	void theErrorPageOfAFailedResourceIsRendered()
	{
		start(config -> {
		});
		tester.setExposeExceptions(false);

		request(CROSS_SITE, MODE_NO_CORS, DEST_IMAGE, "broken");

		assertEquals(HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
			tester.getLastResponse().getStatus());
	}

	@Test
	void theErrorPageOfAUrlThatCannotBeMappedIsRendered()
	{
		start(config -> {
		});
		tester.setExposeExceptions(false);

		request(CROSS_SITE, MODE_NO_CORS, DEST_IMAGE, "unmappable");

		assertEquals(HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
			tester.getLastResponse().getStatus());
	}

	@Test
	void anAcceptedOriginGetsThePageAfterAListener()
	{
		start(ResourceIsolationRenderTest::acceptPartner);
		tester.startPage(TestPage.class);
		tester.setFollowRedirects(false);

		requestOf("https://partner.example",
			tester.getLastRenderedPage().get("link")
				.urlForListener(new PageParameters()).toString());
		assertEquals(1, clicked);
		assertEquals(HttpServletResponse.SC_FOUND, tester.getLastResponse().getStatus());

		requestOf("https://partner.example", tester.getLastResponse().getRedirectLocation());
		assertEquals(HttpServletResponse.SC_OK, tester.getLastResponse().getStatus());
	}

	@Test
	void onlyAnAcceptedOriginCanLoadAPageInAnyWay()
	{
		start(ResourceIsolationRenderTest::acceptPartner);

		requestOf("https://partner.example", "page");
		assertEquals(HttpServletResponse.SC_OK, tester.getLastResponse().getStatus());

		requestOf("https://other.example", "page");
		assertEquals(HttpServletResponse.SC_FORBIDDEN, tester.getLastResponse().getStatus());
	}

	private static void acceptPartner(ResourceIsolationConfiguration config)
	{
		config.setPolicies(
			new OriginResourceIsolationPolicy().addAcceptedOrigin("partner.example"),
			new FetchMetadataResourceIsolationPolicy());
	}

	private void requestOf(String origin, String url)
	{
		tester.addRequestHeader(WebRequest.HEADER_ORIGIN, origin);
		request(CROSS_SITE, CORS, EMPTY, url);
	}

	private void assertRefused(String site, String mode, String dest)
	{
		created = 0;
		request(site, mode, dest, "page");

		String load = site + " " + mode + " " + dest;
		assertEquals(HttpServletResponse.SC_FORBIDDEN, tester.getLastResponse().getStatus(), load);
		assertEquals(0, created, load + " created a page");
	}

	private void assertRendered(String site, String mode, String dest)
	{
		created = 0;
		request(site, mode, dest, "page");

		String load = site + " " + mode + " " + dest;
		assertEquals(HttpServletResponse.SC_OK, tester.getLastResponse().getStatus(), load);
		assertEquals(1, created, load);
	}

	private void assertListenerRefused()
	{
		tester.startPage(TestPage.class);
		tester.addRequestHeader(SEC_FETCH_SITE_HEADER, CROSS_SITE);
		tester.clickLink("link");

		assertEquals(HttpServletResponse.SC_FORBIDDEN, tester.getLastResponse().getStatus());
		assertEquals(0, clicked);
	}

	private void request(String site, String mode, String dest, String url)
	{
		tester.addRequestHeader(SEC_FETCH_SITE_HEADER, site);
		tester.addRequestHeader(SEC_FETCH_MODE_HEADER, mode);
		tester.addRequestHeader(SEC_FETCH_DEST_HEADER, dest);
		tester.executeUrl(url);
	}

	private void start(Consumer<ResourceIsolationConfiguration> configuration)
	{
		created = 0;
		rendered = 0;
		clicked = 0;
		tester = new WicketTester(new MockApplication()
		{
			@Override
			protected void init()
			{
				super.init();
				mountPage("/page", TestPage.class);
				mountResource("/broken", new ResourceReference("broken")
				{
					private static final long serialVersionUID = 1L;

					@Override
					public IResource getResource()
					{
						return attributes -> {
							throw new IllegalStateException("broken");
						};
					}
				});
				mount(new UnmappableMapper());
				configuration.accept(getSecuritySettings().getResourceIsolationConfiguration());
			}
		});
	}

	private static class UnmappableMapper extends AbstractMapper
	{
		@Override
		public IRequestHandler mapRequest(Request request)
		{
			if (urlStartsWith(request.getUrl(), "unmappable"))
			{
				throw new IllegalStateException("unmappable");
			}
			return null;
		}

		@Override
		public int getCompatibilityScore(Request request)
		{
			return Integer.MAX_VALUE;
		}

		@Override
		public Url mapHandler(IRequestHandler requestHandler)
		{
			return null;
		}
	}

	/** Counts how often it is created, rendered and clicked. */
	public static class TestPage extends WebPage implements IMarkupResourceStreamProvider
	{
		private static final long serialVersionUID = 1L;

		public TestPage()
		{
			created++;
			add(new Link<Void>("link")
			{
				private static final long serialVersionUID = 1L;

				@Override
				public void onClick()
				{
					clicked++;
				}
			});
		}

		@Override
		protected void onBeforeRender()
		{
			super.onBeforeRender();
			rendered++;
		}

		@Override
		public IResourceStream getMarkupResourceStream(MarkupContainer container,
			Class<?> containerClass)
		{
			return new StringResourceStream(
				"<!DOCTYPE html><html><body><a wicket:id=\"link\">link</a></body></html>");
		}
	}
}
