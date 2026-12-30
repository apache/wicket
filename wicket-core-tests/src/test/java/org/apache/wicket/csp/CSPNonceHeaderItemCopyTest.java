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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;

import org.apache.wicket.MarkupContainer;
import org.apache.wicket.markup.IMarkupResourceStreamProvider;
import org.apache.wicket.markup.head.AbstractCspHeaderItem;
import org.apache.wicket.markup.head.CssHeaderItem;
import org.apache.wicket.markup.head.CssReferenceHeaderItem;
import org.apache.wicket.markup.head.HeaderItem;
import org.apache.wicket.markup.head.IHeaderResponse;
import org.apache.wicket.markup.head.JavaScriptHeaderItem;
import org.apache.wicket.markup.head.JavaScriptReferenceHeaderItem;
import org.apache.wicket.markup.head.PriorityHeaderItem;
import org.apache.wicket.markup.head.StringHeaderItem;
import org.apache.wicket.markup.head.filter.FilteredHeaderItem;
import org.apache.wicket.markup.head.filter.JavaScriptDeferHeaderResponse;
import org.apache.wicket.markup.head.internal.HeaderResponse;
import org.apache.wicket.markup.html.WebPage;
import org.apache.wicket.mock.MockApplication;
import org.apache.wicket.protocol.http.WebApplication;
import org.apache.wicket.request.Response;
import org.apache.wicket.request.cycle.RequestCycle;
import org.apache.wicket.request.resource.CssResourceReference;
import org.apache.wicket.request.resource.JavaScriptResourceReference;
import org.apache.wicket.response.StringResponse;
import org.apache.wicket.util.resource.IResourceStream;
import org.apache.wicket.util.resource.StringResourceStream;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.Test;

/**
 * Tests that {@link CSPNonceHeaderResponseDecorator} renders a header item with the nonce of the
 * response, and does not change the item, which other requests may render at the same time.
 */
class CSPNonceHeaderItemCopyTest extends WicketTestCase
{
	private static final CssResourceReference STYLES = new CssResourceReference(
		CSPNonceHeaderItemCopyTest.class, "styles.css");

	private final List<HeaderItem> rendered = new ArrayList<>();

	private final StringResponse markup = new StringResponse();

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
			}
		};
	}

	private ContentSecurityPolicySettings<WebPage> settings(String nonce)
	{
		var settings = new ContentSecurityPolicySettings<WebPage>(tester.getApplication())
		{
			@Override
			public String getNonce(RequestCycle cycle)
			{
				return nonce;
			}
		};
		settings.blocking().strict();
		return settings;
	}

	private IHeaderResponse response(ContentSecurityPolicySettings<WebPage> settings)
	{
		return new CSPNonceHeaderResponseDecorator(realResponse(), settings);
	}

	private IHeaderResponse realResponse()
	{
		return new HeaderResponse()
		{
			@Override
			public void render(HeaderItem item)
			{
				rendered.add(item);
				super.render(item);
			}

			@Override
			protected Response getRealResponse()
			{
				return markup;
			}
		};
	}

	@Test
	void sharedBundleIsNotGivenTheNonce()
	{
		CssReferenceHeaderItem bundle = tester.getApplication()
			.getResourceBundles()
			.addCssBundle(CSPNonceHeaderItemCopyTest.class, "bundle.css", STYLES);

		tester.startPage(StyledPage.class);

		assertThat(tester.getLastResponseAsString()).containsPattern("bundle[^>]+nonce=\"");
		assertNull(bundle.getNonce());
	}

	@Test
	void concurrentResponsesRenderASharedItemWithTheirOwnNonce() throws Exception
	{
		HeaderItem shared = JavaScriptHeaderItem.forScript("shared();", "shared");
		CyclicBarrier bothHaveTheNonce = new CyclicBarrier(2);

		var first = CompletableFuture
			.supplyAsync(() -> renderWithNonce(shared, "first", bothHaveTheNonce));
		var second = CompletableFuture
			.supplyAsync(() -> renderWithNonce(shared, "second", bothHaveTheNonce));

		assertThat(first.get(1, TimeUnit.MINUTES)).contains("nonce=\"first\"");
		assertThat(second.get(1, TimeUnit.MINUTES)).contains("nonce=\"second\"");
	}

	private String renderWithNonce(HeaderItem item, String nonce, CyclicBarrier bothHaveTheNonce)
	{
		StringResponse ownMarkup = new StringResponse();
		new CSPNonceHeaderResponseDecorator(new HeaderResponse()
		{
			@Override
			public void render(HeaderItem item)
			{
				try
				{
					bothHaveTheNonce.await(1, TimeUnit.MINUTES);
				}
				catch (Exception e)
				{
					throw new IllegalStateException(e);
				}
				super.render(item);
			}

			@Override
			protected Response getRealResponse()
			{
				return ownMarkup;
			}
		}, settings(nonce)).render(item);
		return ownMarkup.toString();
	}

	@Test
	void wrappersAreKept()
	{
		JavaScriptHeaderItem script = JavaScriptHeaderItem.forScript("script();", "script");
		HeaderItem wrapped = new PriorityHeaderItem(new FilteredHeaderItem(script, "filter"));
		IHeaderResponse response = response(settings("nonce"));

		response.render(wrapped);
		response.render(wrapped);

		assertEquals(List.of(wrapped, wrapped), rendered);
		assertThat(markup.toString()).containsOnlyOnce("<script").contains("nonce=\"nonce\"");
		assertTrue(response.wasRendered("script"));
		assertNull(script.getNonce());
	}

	@Test
	void responseThatDefersAScriptChangesTheCopy()
	{
		JavaScriptReferenceHeaderItem script = JavaScriptHeaderItem.forReference(
			new JavaScriptResourceReference(CSPNonceHeaderItemCopyTest.class, "script.js"));

		new CSPNonceHeaderResponseDecorator(new JavaScriptDeferHeaderResponse(realResponse()),
			settings("nonce")).render(script);

		assertThat(markup.toString()).contains("defer=\"defer\"").contains("nonce=\"nonce\"");
		assertFalse(script.isDefer());
		assertNull(script.getNonce());
	}

	@Test
	void nonceOfTheItemIsReplacedInTheCopyOnly()
	{
		AbstractCspHeaderItem item = JavaScriptHeaderItem.forScript("script();", "script")
			.setNonce("own");

		response(settings("nonce")).render(item);

		assertThat(markup.toString()).contains("nonce=\"nonce\"");
		assertEquals("own", item.getNonce());
	}

	@Test
	void subclassIsCopiedWithItsFields()
	{
		CustomHeaderItem item = new CustomHeaderItem("custom");

		response(settings("nonce")).render(item);

		assertEquals("custom nonce changed", markup.toString());
		assertNull(item.getNonce());
	}

	@Test
	void itemWithoutANonceIsNotCopied()
	{
		HeaderItem string = new PriorityHeaderItem(StringHeaderItem.forString("<meta>"));
		response(settings("nonce")).render(string);
		assertSame(string, rendered.get(0));
	}

	@Test
	void itemIsNotCopiedWhenNoNonceIsUsed()
	{
		HeaderItem script = JavaScriptHeaderItem.forScript("script();", "script");
		var settings = settings("nonce");
		settings.blocking().disabled();
		response(settings).render(script);
		assertSame(script, rendered.get(0));
		assertThat(markup.toString()).doesNotContain("nonce");
	}

	private static class CustomHeaderItem extends AbstractCspHeaderItem
	{
		private static final long serialVersionUID = 1L;

		private final String text;

		private CustomHeaderItem(String text)
		{
			this.text = text;
		}

		/** Returns another item, which the decorator has always ignored. */
		@Override
		public AbstractCspHeaderItem setNonce(String nonce)
		{
			super.setNonce(nonce + " changed");
			return new CustomHeaderItem("other");
		}

		@Override
		public Iterable<?> getRenderTokens()
		{
			return List.of(text);
		}

		@Override
		public void render(Response response)
		{
			response.write(text + " " + getNonce());
		}
	}

	public static class StyledPage extends WebPage implements IMarkupResourceStreamProvider
	{
		private static final long serialVersionUID = 1L;

		@Override
		public void renderHead(IHeaderResponse response)
		{
			response.render(CssHeaderItem.forReference(STYLES));
		}

		@Override
		public IResourceStream getMarkupResourceStream(MarkupContainer container,
			Class<?> containerClass)
		{
			return new StringResourceStream("<html><head></head><body></body></html>");
		}
	}
}
