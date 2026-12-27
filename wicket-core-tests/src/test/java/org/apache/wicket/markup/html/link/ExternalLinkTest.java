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
package org.apache.wicket.markup.html.link;

import org.apache.wicket.MarkupContainer;
import org.apache.wicket.markup.IMarkupResourceStreamProvider;
import org.apache.wicket.markup.html.WebPage;
import org.apache.wicket.util.resource.IResourceStream;
import org.apache.wicket.util.resource.StringResourceStream;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.apache.wicket.MockPageWithOneComponent.COMPONENT_ID;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Test ExternalLink (href="...")
 * 
 * <a href="https://issues.apache.org/jira/browse/WICKET-1016"></<a>
 */
class ExternalLinkTest extends WicketTestCase
{

	private static final String JAVASCRIPT_URL = "javascript:alert(1)";

	@ParameterizedTest
	@ValueSource(strings = { JAVASCRIPT_URL, "JavaScript:alert(1)", " \u0001javascript:alert(1)",
			"java\tscript:alert(1)", "javascript\n:alert(1)", "data:text/html,alert(1)",
			"vbscript:alert(1)" })
	void doesNotRenderUrlWithOtherScheme(String url)
	{
		assertThat(renderAnchor(new ExternalLink(COMPONENT_ID, url)))
			.contains("label")
			.doesNotContain("href")
			.doesNotContain("alert(1)");
	}

	@ParameterizedTest
	@ValueSource(strings = { "http://example.com/", "HTTPS://example.com/", "//example.com/",
			"mailto:user@example.com", "tel:+31201234567", "page?time=10:30", "/path:1", "#a:b", "" })
	void rendersUrlWithoutSchemeOrWithDefaultScheme(String url)
	{
		assertThat(renderAnchor(new ExternalLink(COMPONENT_ID, url)))
			.contains("href=\"" + url + "\"");
	}

	@Test
	void doesNotRenderClickHandlerForOtherScheme()
	{
		assertThat(renderSpan(new ExternalLink(COMPONENT_ID, JAVASCRIPT_URL)))
			.doesNotContain("window.location.href")
			.doesNotContain("alert(1)");
	}

	@Test
	void doesNotRenderPopupForOtherScheme()
	{
		ExternalLink link = new ExternalLink(COMPONENT_ID, JAVASCRIPT_URL);
		link.setPopupSettings(new PopupSettings());

		assertThat(renderAnchor(link)).doesNotContain("window.open").doesNotContain("alert(1)");
	}

	@Test
	void rendersSchemeAddedToSettings()
	{
		tester.getApplication().getSecuritySettings().addExternalLinkSchemes("Slack");

		assertThat(renderAnchor(new ExternalLink(COMPONENT_ID, "slack://open")))
			.contains("href=\"slack://open\"");
	}

	@Test
	void rendersSchemeAllowedByOverride()
	{
		assertThat(renderAnchor(new JavaScriptLink(JAVASCRIPT_URL)))
			.contains("href=\"" + JAVASCRIPT_URL + "\"");
	}

	@Test
	void escapesQuotesInClickHandler()
	{
		assertThat(renderSpan(new JavaScriptLink("javascript:alert('foo')")))
			.contains("window.location.href='javascript:alert(\\'foo\\')'");
	}

	@Test
	void escapesQuotesInPopupTarget()
	{
		ExternalLink link = new JavaScriptLink("javascript:alert('foo')");
		link.setPopupSettings(new PopupSettings());

		assertThat(renderSpan(link)).contains("window.open('javascript:alert(\\'foo\\')'");
	}

	private String renderAnchor(ExternalLink link)
	{
		return render(link, "a");
	}

	private String renderSpan(ExternalLink link)
	{
		return render(link, "span");
	}

	private String render(ExternalLink link, String tagName)
	{
		LinkPage page = new LinkPage(tagName);
		page.add(link);
		tester.startPage(page);
		return tester.getLastResponseAsString();
	}

	private static class LinkPage extends WebPage implements IMarkupResourceStreamProvider
	{
		private static final long serialVersionUID = 1L;

		private final String tagName;

		private LinkPage(String tagName)
		{
			this.tagName = tagName;
		}

		@Override
		public IResourceStream getMarkupResourceStream(MarkupContainer container,
			Class<?> containerClass)
		{
			return new StringResourceStream("<html><head></head><body><" + tagName + " wicket:id=\"" +
				COMPONENT_ID + "\">label</" + tagName + "></body></html>");
		}
	}

	private static class JavaScriptLink extends ExternalLink
	{
		private static final long serialVersionUID = 1L;

		private JavaScriptLink(String url)
		{
			super(COMPONENT_ID, url);
		}

		@Override
		protected boolean isSchemeAllowed(String scheme)
		{
			return "javascript".equals(scheme);
		}
	}

	/**
	 * @throws Exception
	 */
	@Test
    void renderExternalLink_1() throws Exception
	{
		tester.getApplication().getMarkupSettings().setAutomaticLinking(true);
		executeTest(ExternalLinkPage_1.class, "ExternalLinkPageExpectedResult_1.html");
	}

	/**
	 * @throws Exception
	 */
	@Test
    void renderExternalLink_2() throws Exception
	{
		tester.getApplication().getMarkupSettings().setAutomaticLinking(true);
		executeTest(ExternalLinkPage_2.class, "ExternalLinkPageExpectedResult_2.html");
	}

}
