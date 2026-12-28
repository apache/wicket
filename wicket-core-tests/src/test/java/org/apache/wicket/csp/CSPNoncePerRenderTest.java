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
package org.apache.wicket.csp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Collections;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.apache.wicket.Component;
import org.apache.wicket.IPageManagerProvider;
import org.apache.wicket.MarkupContainer;
import org.apache.wicket.RestartResponseException;
import org.apache.wicket.ajax.AbstractDefaultAjaxBehavior;
import org.apache.wicket.ajax.AjaxEventBehavior;
import org.apache.wicket.ajax.AjaxRequestTarget;
import org.apache.wicket.ajax.markup.html.AjaxLink;
import org.apache.wicket.core.request.handler.PageProvider;
import org.apache.wicket.core.util.lang.WicketObjects;
import org.apache.wicket.core.util.string.ComponentRenderer;
import org.apache.wicket.markup.ComponentTag;
import org.apache.wicket.markup.IMarkupResourceStreamProvider;
import org.apache.wicket.markup.head.CssHeaderItem;
import org.apache.wicket.markup.head.IHeaderResponse;
import org.apache.wicket.markup.html.WebMarkupContainer;
import org.apache.wicket.markup.html.WebPage;
import org.apache.wicket.markup.html.link.Link;
import org.apache.wicket.mock.MockApplication;
import org.apache.wicket.mock.MockPageManager;
import org.apache.wicket.page.IManageablePage;
import org.apache.wicket.protocol.http.WebApplication;
import org.apache.wicket.request.Url;
import org.apache.wicket.request.cycle.RequestCycle;
import org.apache.wicket.settings.ExceptionSettings;
import org.apache.wicket.settings.RequestCycleSettings.RenderStrategy;
import org.apache.wicket.util.resource.IResourceStream;
import org.apache.wicket.util.resource.StringResourceStream;
import org.apache.wicket.util.tester.WicketTestCase;
import org.apache.wicket.util.tester.WicketTester;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests that every complete render of a page has a nonce of its own, and that an update of the page
 * has the nonce of the document it is added to.
 */
class CSPNoncePerRenderTest extends WicketTestCase
{
	private static final Pattern HEADER_NONCE = Pattern.compile("'nonce-([^']+)'");

	private static final Pattern ATTRIBUTE_NONCE = Pattern.compile("nonce=\"([^\"]+)\"");

	@Override
	protected WebApplication newApplication()
	{
		return new MockApplication()
		{
			@Override
			protected void init()
			{
				super.init();
				getPageCspSettings().blocking().strict();
				mountPage("/twice", RenderedTwicePage.class);
			}
		};
	}

	@Override
	protected WicketTester newWicketTester(WebApplication app)
	{
		return new WicketTester(app)
		{
			@Override
			protected IPageManagerProvider newTestPageManagerProvider()
			{
				return () -> new MockPageManager()
				{
					// a page is deserialized for each request, as from the page store on disk
					@Override
					public IManageablePage getPage(int id)
					{
						return WicketObjects.cloneObject(super.getPage(id));
					}
				};
			}
		};
	}

	/** The nonce of the last document, which its header and its elements have to agree on. */
	private String documentNonce()
	{
		Set<String> nonces = nonces(HEADER_NONCE,
			tester.getLastResponse().getHeader("Content-Security-Policy"));
		assertThat(nonces).hasSize(1);
		assertEquals(nonces, nonces(ATTRIBUTE_NONCE, tester.getLastResponseAsString()));
		return nonces.iterator().next();
	}

	private Set<String> updateNonces()
	{
		assertThat(tester.getLastResponseAsString()).startsWith("<?xml");
		Set<String> nonces = nonces(ATTRIBUTE_NONCE, tester.getLastResponseAsString());
		assertThat(nonces).isSubsetOf(Collections.singleton(nonceHeader()));
		return nonces;
	}

	private String nonceHeader()
	{
		return tester.getLastResponse().getHeader("Wicket-Ajax-Nonce");
	}

	private static Set<String> nonces(Pattern pattern, String text)
	{
		return pattern.matcher(text).results().map(r -> r.group(1)).collect(Collectors.toSet());
	}

	@ParameterizedTest
	@EnumSource(RenderStrategy.class)
	void everyRenderOfAPageHasItsOwnNonce(RenderStrategy strategy)
	{
		tester.getApplication().getRequestCycleSettings().setRenderStrategy(strategy);

		NoncePage page = tester.startPage(NoncePage.class);
		String first = documentNonce();

		tester.clickLink("link");
		assertEquals(page.getPageId(), tester.getLastRenderedPage().getPageId());
		String second = documentNonce();
		assertNotEquals(first, second);

		tester.startPage(page);
		assertThat(documentNonce()).isNotEqualTo(first).isNotEqualTo(second);
	}

	@Test
	void nonceReadInTheConstructorIsTheOneOfTheFirstRender()
	{
		NoncePage page = tester.startPage(NoncePage.class);

		assertEquals(page.nonceInConstructor, documentNonce());
	}

	/** The constructor runs while the page with the link is still the current one. */
	@ParameterizedTest
	@ValueSource(strings = { "newPage", "newPageAjax" })
	void nonceReadWhileRenderingIsTheOneOfTheDocument(String link)
	{
		tester.startPage(NoncePage.class);
		String first = documentNonce();

		tester.clickLink(link);
		assertThat(tester.getLastResponseAsString()).contains("<script");
		assertNotEquals(first, documentNonce());
	}

	@Test
	void nonceReadBeforeThePageIsRenderedByAnOverriddenMethodIsTheOneOfTheDocument()
	{
		RenderPageOverride page = tester.startPage(RenderPageOverride.class);
		assertEquals(page.nonceBeforeRender, documentNonce());

		tester.startPage(page);
		page = (RenderPageOverride)tester.getLastRenderedPage();
		assertEquals(page.nonceBeforeRender, documentNonce());
	}

	@Test
	void ajaxUpdateHasTheNonceOfTheDocument()
	{
		tester.startPage(NoncePage.class);
		tester.clickLink("link");
		String nonce = documentNonce();

		tester.clickLink("ajaxLink");
		assertEquals(Set.of(nonce), updateNonces());

		tester.clickLink("ajaxLink");
		assertEquals(Set.of(nonce), updateNonces());
	}

	/** Wicket's JavaScript replaces the nonce that the response names with the one of the document. */
	@Test
	void ajaxUpdateOfAStatelessPageNamesItsNonce()
	{
		StatelessNoncePage page = tester.startPage(StatelessNoncePage.class);
		String nonce = documentNonce();

		tester.executeBehavior(page.behavior);
		assertThat(updateNonces()).hasSize(1).doesNotContain(nonce);
	}

	/** The page is open in two tabs, and the update is added to the document of the first one. */
	@Test
	void ajaxUpdateOfAnOlderDocumentNamesTheNonceOfTheMostRecentRender()
	{
		NoncePage page = new NoncePage();
		UpdateWithoutRender behavior = new UpdateWithoutRender();
		page.add(behavior);
		tester.startPage(page);
		String firstTab = documentNonce();
		Url ajaxUrl = Url.parse(behavior.getCallbackUrl().toString());

		tester.startPage(page);
		String secondTab = documentNonce();

		tester.executeAjaxUrl(ajaxUrl);
		assertEquals(Set.of(secondTab), updateNonces());
		assertNotEquals(firstTab, nonceHeader());
	}

	@Test
	void ajaxUpdateNamesNoNonceWithoutOneInThePolicy()
	{
		tester.getApplication().getPageCspSettings().blocking().unsafeInline();
		tester.startPage(NoncePage.class);

		tester.clickLink("ajaxLink");
		assertThat(updateNonces()).isEmpty();
		assertNull(nonceHeader());
	}

	@Test
	void ajaxUpdateWithoutScriptsAndStylesNamesTheNonceToo()
	{
		NoncePage page = tester.startPage(NoncePage.class);
		String nonce = documentNonce();

		page.onAjax = OnAjax.UPDATE_PLAIN_COMPONENT;
		tester.clickLink("ajaxLink");
		assertThat(updateNonces()).isEmpty();
		assertEquals(nonce, nonceHeader());
	}

	@Test
	void pageRenderedToAStringDoesNotChangeTheNonceOfTheDocument()
	{
		NoncePage page = tester.startPage(NoncePage.class);
		String nonce = documentNonce();

		page.onAjax = OnAjax.RENDER_TO_STRING;
		tester.clickLink("ajaxLink");
		assertEquals(Set.of(nonce), updateNonces());
	}

	@Test
	void pageRenderedByAnAjaxRequestHasItsOwnNonce()
	{
		NoncePage page = tester.startPage(NoncePage.class);
		String nonce = documentNonce();

		page.onAjax = OnAjax.RENDER_PAGE;
		tester.clickLink("ajaxLink");

		assertEquals(page.getPageId(), tester.getLastRenderedPage().getPageId());
		assertNotEquals(nonce, documentNonce());
	}

	/** The page is open in two tabs, and the first one has the URL of the previous render. */
	@Test
	@SuppressWarnings("unchecked")
	void ajaxRequestOfAnOlderDocumentRendersThePage()
	{
		NoncePage page = tester.startPage(NoncePage.class);
		String firstTab = documentNonce();
		Url ajaxUrl = tester.urlFor((AjaxLink<Void>)page.get("ajaxLink"));

		tester.startPage(page);
		String secondTab = documentNonce();

		tester.setExposeExceptions(false);
		tester.executeAjaxUrl(ajaxUrl);
		assertEquals(page.getPageId(), tester.getLastRenderedPage().getPageId());
		assertThat(documentNonce()).isNotEqualTo(firstTab).isNotEqualTo(secondTab);
	}

	@Test
	@SuppressWarnings("unchecked")
	void ajaxUpdateWithoutARenderCountHasTheNonceOfTheMostRecentRender()
	{
		NoncePage page = tester.startPage(NoncePage.class);
		String ajaxUrl = tester.urlFor((AjaxLink<Void>)page.get("ajaxLink")).toString();
		tester.startPage(page);
		String nonce = documentNonce();

		tester.executeAjaxUrl(Url.parse(ajaxUrl.replaceFirst("-1\\.", "-.")));
		assertEquals(Set.of(nonce), updateNonces());
	}

	@Test
	void errorPageAndTheNextRenderHaveTheirOwnNonce()
	{
		tester.setExposeExceptions(false);
		tester.getApplication()
			.getExceptionSettings()
			.setUnexpectedExceptionDisplay(ExceptionSettings.SHOW_INTERNAL_ERROR_PAGE);
		tester.getApplication().getApplicationSettings().setInternalErrorPage(ErrorPage.class);
		NoncePage page = tester.startPage(NoncePage.class);
		String first = documentNonce();

		page.failInRender = true;
		tester.startPage(page);
		tester.assertRenderedPage(ErrorPage.class);
		String error = documentNonce();
		assertNotEquals(first, error);

		page.failInRender = false;
		tester.startPage(page);
		tester.assertRenderedPage(NoncePage.class);
		assertThat(documentNonce()).isNotEqualTo(first).isNotEqualTo(error);
	}

	@Test
	@SuppressWarnings("unchecked")
	void ajaxUpdateAfterAFailedAjaxRequestHasTheNonceOfTheDocument()
	{
		tester.setExposeExceptions(false);
		tester.getApplication()
			.getExceptionSettings()
			.setUnexpectedExceptionDisplay(ExceptionSettings.SHOW_INTERNAL_ERROR_PAGE);
		tester.getApplication().getApplicationSettings().setInternalErrorPage(ErrorPage.class);
		NoncePage page = tester.startPage(NoncePage.class);
		String nonce = documentNonce();
		Url ajaxUrl = tester.urlFor((AjaxLink<Void>)page.get("ajaxLink"));

		tester.clickLink("failingLink");
		tester.assertRenderedPage(ErrorPage.class);
		assertNotEquals(nonce, documentNonce());

		tester.executeAjaxUrl(ajaxUrl);
		assertEquals(Set.of(nonce), updateNonces());
	}

	/** The page gets a longer URL while it is rendered, so that it is rendered again. */
	@Test
	void pageRenderedTwiceInARequestAgreesOnItsNonce()
	{
		tester.startPage(NoncePage.class);
		tester.clickLink("twice");

		RenderedTwicePage page = (RenderedTwicePage)tester.getLastRenderedPage();
		assertEquals(2, page.getRenderCount());
		documentNonce();
	}

	@ParameterizedTest
	@EnumSource(RenderStrategy.class)
	void pageThatReplacesAnotherOneAgreesOnItsNonce(RenderStrategy strategy)
	{
		tester.getApplication().getRequestCycleSettings().setRenderStrategy(strategy);

		tester.startPage(RestartInConstructorPage.class);
		tester.assertRenderedPage(NoncePage.class);
		String first = documentNonce();

		for (Phase phase : Phase.values())
		{
			tester.startPage(new RestartingPage(phase));
			tester.assertRenderedPage(NoncePage.class);
			assertNotEquals(first, documentNonce());
		}
	}

	private enum Phase
	{
		INITIALIZE, CONFIGURE, BEFORE_RENDER, RENDER_HEAD, AFTER_RENDER
	}

	private enum OnAjax
	{
		UPDATE, RENDER_TO_STRING, RENDER_PAGE, UPDATE_PLAIN_COMPONENT
	}

	private static String nonce()
	{
		return WebApplication.get().getPageCspSettings().getNonce(RequestCycle.get());
	}

	public static class NoncePage extends WebPage implements IMarkupResourceStreamProvider
	{
		private static final long serialVersionUID = 1L;

		private final String nonceInConstructor = nonce();

		private OnAjax onAjax = OnAjax.UPDATE;

		private boolean failInRender;

		public NoncePage()
		{
			add(new Link<Void>("link")
			{
				private static final long serialVersionUID = 1L;

				@Override
				public void onClick()
				{
					// the nonce of the document that is replaced
					nonce();
				}
			});

			add(new Link<Void>("newPage")
			{
				private static final long serialVersionUID = 1L;

				@Override
				public void onClick()
				{
					setResponsePage(new NoncePage());
				}
			});

			add(new AjaxLink<Void>("newPageAjax")
			{
				private static final long serialVersionUID = 1L;

				@Override
				public void onClick(AjaxRequestTarget target)
				{
					setResponsePage(new NoncePage());
				}
			});

			add(new Link<Void>("twice")
			{
				private static final long serialVersionUID = 1L;

				@Override
				public void onClick()
				{
					setResponsePage(new RenderedTwicePage());
				}
			});

			add(new AjaxLink<Void>("failingLink")
			{
				private static final long serialVersionUID = 1L;

				@Override
				public void onClick(AjaxRequestTarget target)
				{
					nonce();
					throw new IllegalStateException("click");
				}
			});

			add(new WebMarkupContainer("script")
			{
				private static final long serialVersionUID = 1L;

				@Override
				protected void onComponentTag(ComponentTag tag)
				{
					super.onComponentTag(tag);
					tag.put("nonce", nonce());
				}
			});

			WebMarkupContainer styled = new WebMarkupContainer("styled")
			{
				private static final long serialVersionUID = 1L;

				@Override
				public void renderHead(IHeaderResponse response)
				{
					response.render(CssHeaderItem.forCSS(".styled { color: red }", "styled"));
				}

				@Override
				protected void onRender()
				{
					if (failInRender)
					{
						throw new IllegalStateException("render");
					}
					super.onRender();
				}
			};
			add(styled.setOutputMarkupId(true));

			WebMarkupContainer plain = new WebMarkupContainer("plain");
			add(plain.setOutputMarkupId(true));

			add(new AjaxLink<Void>("ajaxLink")
			{
				private static final long serialVersionUID = 1L;

				@Override
				public void onClick(AjaxRequestTarget target)
				{
					switch (onAjax)
					{
						case RENDER_TO_STRING -> {
							ComponentRenderer.renderPage(new PageProvider(getPage()));
							ComponentRenderer.renderPage(new PageProvider(new NoncePage()));
						}
						case RENDER_PAGE -> setResponsePage(getPage());
						case UPDATE_PLAIN_COMPONENT -> {
							target.add(plain);
							return;
						}
						default -> {
						}
					}
					target.add(styled);
				}
			});
		}

		@Override
		public IResourceStream getMarkupResourceStream(MarkupContainer container,
			Class<?> containerClass)
		{
			return new StringResourceStream("<html><head></head><body>"
				+ "<a wicket:id=\"link\"></a><a wicket:id=\"ajaxLink\"></a>"
				+ "<a wicket:id=\"newPage\"></a><a wicket:id=\"newPageAjax\"></a>"
				+ "<a wicket:id=\"twice\"></a><a wicket:id=\"failingLink\"></a>"
				+ "<script wicket:id=\"script\"></script>"
				+ "<p wicket:id=\"styled\"></p><p wicket:id=\"plain\"></p></body></html>");
		}
	}

	private static class UpdateWithoutRender extends AbstractDefaultAjaxBehavior
	{
		private static final long serialVersionUID = 1L;

		@Override
		protected void respond(AjaxRequestTarget target)
		{
			target.appendJavaScript("alert('updated')");
		}

		@Override
		public boolean rendersPage()
		{
			return false;
		}
	}

	public static class StatelessNoncePage extends WebPage implements IMarkupResourceStreamProvider
	{
		private static final long serialVersionUID = 1L;

		private final AjaxEventBehavior behavior = new AjaxEventBehavior("click")
		{
			private static final long serialVersionUID = 1L;

			@Override
			protected void onEvent(AjaxRequestTarget target)
			{
				target.appendJavaScript("alert('updated')");
			}

			@Override
			public boolean getStatelessHint(Component component)
			{
				return true;
			}
		};

		public StatelessNoncePage()
		{
			add(new WebMarkupContainer("clicked").add(behavior));
		}

		@Override
		public IResourceStream getMarkupResourceStream(MarkupContainer container,
			Class<?> containerClass)
		{
			return new StringResourceStream(
				"<html><head></head><body><p wicket:id=\"clicked\"></p></body></html>");
		}
	}

	public static class ErrorPage extends NoncePage
	{
		private static final long serialVersionUID = 1L;
	}

	public static class RenderPageOverride extends NoncePage
	{
		private static final long serialVersionUID = 1L;

		private String nonceBeforeRender;

		@Override
		public void renderPage()
		{
			nonceBeforeRender = nonce();
			super.renderPage();
		}
	}

	public static class RenderedTwicePage extends NoncePage
	{
		private static final long serialVersionUID = 1L;

		@Override
		protected void onBeforeRender()
		{
			super.onBeforeRender();
			getPageParameters().set(0, "more");
		}
	}

	public static class RestartInConstructorPage extends NoncePage
	{
		private static final long serialVersionUID = 1L;

		public RestartInConstructorPage()
		{
			throw new RestartResponseException(NoncePage.class);
		}
	}

	public static class RestartingPage extends NoncePage
	{
		private static final long serialVersionUID = 1L;

		private final Phase phase;

		public RestartingPage(Phase phase)
		{
			this.phase = phase;
		}

		private void restartIn(Phase current)
		{
			nonce();
			if (current == phase)
			{
				throw new RestartResponseException(NoncePage.class);
			}
		}

		@Override
		protected void onInitialize()
		{
			super.onInitialize();
			restartIn(Phase.INITIALIZE);
		}

		@Override
		protected void onConfigure()
		{
			super.onConfigure();
			restartIn(Phase.CONFIGURE);
		}

		@Override
		protected void onBeforeRender()
		{
			super.onBeforeRender();
			restartIn(Phase.BEFORE_RENDER);
		}

		@Override
		public void renderHead(IHeaderResponse response)
		{
			super.renderHead(response);
			restartIn(Phase.RENDER_HEAD);
		}

		@Override
		protected void onAfterRender()
		{
			super.onAfterRender();
			restartIn(Phase.AFTER_RENDER);
		}
	}
}
