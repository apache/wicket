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
package org.apache.wicket.markup.head.filter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import java.util.List;

import org.apache.wicket.csp.ContentSecurityPolicySettings;
import org.apache.wicket.markup.head.HeaderItem;
import org.apache.wicket.markup.head.IHeaderResponse;
import org.apache.wicket.markup.head.JavaScriptBrowserProcessedContentType;
import org.apache.wicket.markup.head.JavaScriptContentType;
import org.apache.wicket.markup.head.JavaScriptDataBlockType;
import org.apache.wicket.markup.head.JavaScriptHeaderItem;
import org.apache.wicket.markup.head.OnLoadHeaderItem;
import org.apache.wicket.markup.head.StringHeaderItem;
import org.apache.wicket.markup.head.internal.HeaderResponse;
import org.apache.wicket.mock.MockApplication;
import org.apache.wicket.protocol.http.WebApplication;
import org.apache.wicket.request.Response;
import org.apache.wicket.request.cycle.RequestCycle;
import org.apache.wicket.response.StringResponse;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests for FilteringHeaderResponse
 * 
 * @since 6.0
 */
class FilteringHeaderResponseTest extends WicketTestCase
{
	@Override
	protected WebApplication newApplication()
	{
		return new MockApplication()
		{
			@Override
			protected void init()
			{
				super.init();

				setPageCspSettings(new ContentSecurityPolicySettings<>(this)
				{
					@Override
					public String getNonce(RequestCycle cycle)
					{
						return "NONCE";
					}

					@Override
					public boolean isEnabled()
					{
						return true;
					}
				});
			}
		};
	}

	@Test
	void footerDependsOnHeadItem() throws Exception
	{
		// use this header resource decorator to load all JavaScript resources in the page
		// footer (after </body>)
		tester.getApplication().getHeaderResponseDecorators()
			.add(response -> new JavaScriptFilteredIntoFooterHeaderResponse(response, "footerJS"));
		executeTest(FilteredHeaderPage.class, "FilteredHeaderPageExpected.html");
	}

	/**
	 * https://issues.apache.org/jira/browse/WICKET-5057
	 *
	 * @throws Exception
	 */
	@Test
	void createBucketOnTheFlyForFilteredHeaderItem() throws Exception
	{
		try (FilteringHeaderResponse headerResponse = new FilteringHeaderResponse(
			new HeaderResponse()
			{
				@Override
				protected Response getRealResponse()
				{
					return new StringResponse();
				}
			}, "headerBucketName", Collections.emptyList()))
		{
			String filterName = "filterName";
			String headerContent = "content";
			FilteredHeaderItem item = new FilteredHeaderItem(
				StringHeaderItem.forString(headerContent), filterName);
			headerResponse.render(item);
			CharSequence realContent = headerResponse.getContent(filterName);
			assertEquals(headerContent, realContent.toString());
		}
	}

	/**
	 * WICKET-6498 all JavaScript resources have an "defer" attribute, all other JavaScript is
	 * inside a {@code document.addEventListener('DOMContentLoaded', function() {}; } hook.
	 */
	@Test
	void deferred() throws Exception
	{
		tester.getApplication().getHeaderResponseDecorators()
			.add(response -> new JavaScriptDeferHeaderResponse(response));
		
		DeferredPage page = new DeferredPage();
		executeTest(page, "DeferredPageExpected.html");
		
		executeBehavior(page.behavior, "DeferredPage_AjaxExpected.html");
	}

	/**
	 * With a nonce in the policy, the browser only runs an inline script that carries it.
	 */
	@Test
	void deferredNonce() throws Exception
	{
		tester.getApplication().getPageCspSettings().blocking().strict();
		tester.getApplication().getHeaderResponseDecorators()
			.add(response -> new JavaScriptDeferHeaderResponse(response));

		executeTest(new DeferredNoncePage(), "DeferredNoncePageExpected.html");
	}

	static List<JavaScriptContentType> typesOfOtherScripts()
	{
		return List.of(JavaScriptBrowserProcessedContentType.MODULE,
			JavaScriptBrowserProcessedContentType.IMPORT_MAP,
			JavaScriptBrowserProcessedContentType.SPECULATION_RULES,
			new JavaScriptDataBlockType("application/json"));
	}

	@ParameterizedTest
	@MethodSource("typesOfOtherScripts")
	void deferredLeavesOtherScriptsUnchanged(JavaScriptContentType type)
	{
		HeaderItem item = JavaScriptHeaderItem.forScript("{}", "id").setType(type);
		StringResponse unchanged = new StringResponse();
		item.render(unchanged);

		assertEquals(unchanged.toString(), renderDeferred(item));
	}

	@Test
	void deferredScriptWithoutType()
	{
		HeaderItem item = JavaScriptHeaderItem.forScript("run();", "id").setType(null);

		assertTrue(renderDeferred(item).contains("'DOMContentLoaded', function() { run();; }"));
	}

	@ParameterizedTest
	@ValueSource(strings = { "", "application/javascript", "TEXT/JavaScript" })
	void deferredScriptWithAnotherNameForItsType(String type)
	{
		HeaderItem item = JavaScriptHeaderItem.forScript("run();", "id").setType(() -> type);

		assertTrue(renderDeferred(item).contains("'DOMContentLoaded', function() { run();; }"));
	}

	private static String renderDeferred(HeaderItem item)
	{
		StringResponse markup = new StringResponse();
		new JavaScriptDeferHeaderResponse(new HeaderResponse()
		{
			@Override
			protected Response getRealResponse()
			{
				return markup;
			}
		}).render(item);
		return markup.toString();
	}

	/**
	 * WICKET-6682
	 */
	@Test
	void nonce() throws Exception
	{
		tester.getApplication().getPageCspSettings().blocking().strict();
		executeTest(CspNoncePage.class, "CspNoncePageExpected.html");
	}

	/**
	 * Has all kinds of scripts that {@link JavaScriptDeferHeaderResponse} replaces.
	 */
	public static class DeferredNoncePage extends DeferredPage
	{
		private static final long serialVersionUID = 1L;

		@Override
		public void renderHead(IHeaderResponse response)
		{
			super.renderHead(response);
			response.render(OnLoadHeaderItem.forScript("window.loaded = true"));
		}
	}
}
