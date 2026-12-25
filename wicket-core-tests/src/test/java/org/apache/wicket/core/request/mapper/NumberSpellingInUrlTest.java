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
package org.apache.wicket.core.request.mapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.apache.wicket.MarkupContainer;
import org.apache.wicket.ajax.AbstractDefaultAjaxBehavior;
import org.apache.wicket.ajax.AjaxRequestTarget;
import org.apache.wicket.markup.IMarkupResourceStreamProvider;
import org.apache.wicket.markup.html.WebPage;
import org.apache.wicket.markup.html.link.Link;
import org.apache.wicket.mock.MockApplication;
import org.apache.wicket.protocol.http.WebApplication;
import org.apache.wicket.request.mapper.parameter.PageParameters;
import org.apache.wicket.util.resource.IResourceStream;
import org.apache.wicket.util.resource.StringResourceStream;
import org.apache.wicket.util.tester.WicketTestCase;
import org.apache.wicket.util.tester.WicketTester;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests which spellings of a page id, a render count and a behavior index in a URL are read as a
 * number.
 */
class NumberSpellingInUrlTest extends WicketTestCase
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
				mountPage("mounted", ListenerPage.class);
			}
		};
	}

	@ParameterizedTest
	@ValueSource(strings = { "0-1.-link", "0-1.0-link", "0--link" })
	void aUrlThatWicketWritesInvokesTheListener(String parameter)
	{
		assertEquals(1, invocationsOf("wicket/page?" + parameter));
		assertEquals(1, invocationsOf("mounted?" + parameter));
	}

	@Test
	void aNumberCanBeLeftOut()
	{
		assertEquals(1, invocationsOf("wicket/page?0-.-link"));
		assertEquals(1, invocationsOf("mounted?0-.-link"));
	}

	@ParameterizedTest
	@ValueSource(strings = { "00-1.-link", "%2B0-1.-link", "\u0660-1.-link", "99999999999-1.-link",
			"0-01.-link", "0-%2B1.-link", "0-\u0661.-link", "0-99999999999.-link", "0-1a.-link",
			"0-1.00-link", "0-1.%2B0-link", "0-1.\u0660-link", "0-1.99999999999-link",
			"0-1.1a-link" })
	void anotherSpellingInvokesNoListener(String parameter)
	{
		assertEquals(0, invocationsOf("wicket/page?" + parameter));
		assertEquals(0, invocationsOf("mounted?" + parameter));
	}

	private int invocationsOf(String url)
	{
		WicketTester newTester = new WicketTester(newApplication());
		try
		{
			ListenerPage page = newTester.startPage(ListenerPage.class);
			assertEquals("0", page.getId());
			assertEquals(1, page.getRenderCount());
			newTester.executeUrl(url);
			return page.invocations;
		}
		finally
		{
			newTester.destroy();
		}
	}

	@Test
	void aRenderCountInAnotherSpellingRendersThePage()
	{
		ListenerPage page = tester.startPage(ListenerPage.class);

		tester.executeUrl("wicket/page?0-01.-link");

		assertSame(page, tester.getLastRenderedPage());
		assertEquals(2, page.getRenderCount());
		assertEquals(0, page.invocations);
	}

	@Test
	void theUrlsOfARenderedPageInvokeTheirListener()
	{
		ListenerPage page = tester.startPage(ListenerPage.class);

		tester.clickLink("link");
		assertEquals(1, page.invocations);

		tester.executeBehavior(page.behavior);
		assertEquals(2, page.invocations);
	}

	@ParameterizedTest
	@ValueSource(strings = { "005", "%2B5", "\u0665", "name", "name=5", "name=005" })
	void aMountedPageGetsItsQueryParameter(String parameter)
	{
		tester.executeUrl("mounted?" + parameter);

		ListenerPage page = (ListenerPage)tester.getLastRenderedPage();
		PageParameters parameters = page.getPageParameters();
		String name = parameter.replaceFirst("=.*", "").replace("%2B", "+");
		assertTrue(parameters.getNamedKeys().contains(name), parameters.toString());
		assertEquals(parameter.contains("=") ? parameter.replaceFirst(".*=", "") : "",
			parameters.get(name).toString());
	}

	/**
	 * A page with a listener on a component and one on a behavior.
	 */
	public static class ListenerPage extends WebPage implements IMarkupResourceStreamProvider
	{
		private static final long serialVersionUID = 1L;

		private int invocations;

		private final AbstractDefaultAjaxBehavior behavior = new AbstractDefaultAjaxBehavior()
		{
			private static final long serialVersionUID = 1L;

			@Override
			protected void respond(AjaxRequestTarget target)
			{
				invocations++;
			}
		};

		/**
		 * @param parameters
		 *            the page parameters
		 */
		public ListenerPage(PageParameters parameters)
		{
			super(parameters);
			add(new Link<Void>("link")
			{
				private static final long serialVersionUID = 1L;

				@Override
				public void onClick()
				{
					invocations++;
				}
			}.add(behavior));
		}

		@Override
		public IResourceStream getMarkupResourceStream(MarkupContainer container,
			Class<?> containerClass)
		{
			return new StringResourceStream(
				"<html><head></head><body><a wicket:id=\"link\">link</a></body></html>");
		}
	}
}
