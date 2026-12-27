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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.apache.wicket.MarkupContainer;
import org.apache.wicket.markup.IMarkupResourceStreamProvider;
import org.apache.wicket.markup.html.WebPage;
import org.apache.wicket.markup.html.link.StatelessLink;
import org.apache.wicket.protocol.https.HttpsConfig;
import org.apache.wicket.protocol.https.HttpsMapper;
import org.apache.wicket.request.component.IRequestablePage;
import org.apache.wicket.request.mapper.CompoundRequestMapper;
import org.apache.wicket.request.mapper.parameter.PageParameters;
import org.apache.wicket.settings.PageClassUrls;
import org.apache.wicket.settings.SecuritySettings;
import org.apache.wicket.util.resource.IResourceStream;
import org.apache.wicket.util.resource.StringResourceStream;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.Test;

/**
 * Tests which pages a URL with the name of a page class can open
 */
class BookmarkableMapperMountedPageTest extends WicketTestCase
{
	private static int clicks;

	@Test
	void unmountedPageIsServed()
	{
		assertServed(classUrl(FirstPage.class));
	}

	@Test
	void mountedPageIsServedOnItsMountOnly()
	{
		tester.getApplication().mountPage("first", FirstPage.class);

		assertServed("first");
		assertNotServed(classUrl(FirstPage.class));
		assertNotServed(classUrl(FirstPage.class) + "?a=b");
		assertNotServed(classUrl(FirstPage.class) + "/x/y?a=b");
		assertNotServed(classUrl(FirstPage.class) + ";x=y");
		assertNotServed("bookmarkable/" + FirstPage.class.getName());
		assertServed(classUrl(SecondPage.class));
	}

	@Test
	void pageOfMountedPackageIsServedOnItsMountOnly()
	{
		tester.getApplication().mountPackage("pages", FirstPage.class);

		assertServed("pages/" + FirstPage.class.getName()
			.substring(FirstPage.class.getPackageName().length() + 1));
		assertNotServed(classUrl(FirstPage.class));
	}

	@Test
	void homePageIsServedOnTheRootOnly()
	{
		assertServed("");
		assertNotServed(classUrl(tester.getApplication().getHomePage()));
		assertNotServed(classUrl(tester.getApplication().getHomePage()) + "/x/y");
	}

	@Test
	void listenerOfMountedPageIsNotInvoked()
	{
		String listener = "?-1.-link";

		clicks = 0;
		tester.executeUrl(classUrl(FirstPage.class) + listener);
		assertEquals(1, clicks);

		tester.getApplication().mountPage("first", FirstPage.class);

		tester.executeUrl(classUrl(FirstPage.class) + listener);
		assertEquals(1, clicks);
		tester.executeUrl("first" + listener);
		assertEquals(2, clicks);
	}

	@Test
	void requiredParameterOfTheMountIsMissing()
	{
		tester.getApplication().mountPage("first/${id}", FirstPage.class);

		assertServed("first/5");
		assertNotServed(classUrl(FirstPage.class) + "?id=5");

		String url = tester.getRequestCycle().urlFor(FirstPage.class, new PageParameters())
			.toString();
		assertTrue(url.contains("wicket/bookmarkable/"), url);
		assertServed(classUrl(FirstPage.class));
	}

	@Test
	void mountInNestedMappersIsFound()
	{
		CompoundRequestMapper nested = new CompoundRequestMapper();
		nested.add(new MountedMapper("first", FirstPage.class));
		tester.getApplication().getRootRequestMapperAsCompound().add(nested);
		tester.getApplication().setRootRequestMapper(
			new HttpsMapper(tester.getApplication().getRootRequestMapper(), new HttpsConfig()));

		assertServed("first");
		assertNotServed(classUrl(FirstPage.class));
	}

	@Test
	void unmountedAgain()
	{
		tester.getApplication().mountPage("first", FirstPage.class);
		tester.getApplication().unmount("first");

		assertServed(classUrl(FirstPage.class));
	}

	@Test
	void allPages()
	{
		tester.getApplication().mountPage("first", FirstPage.class);
		tester.getApplication().getSecuritySettings().setPageClassUrls(PageClassUrls.ALL);

		assertServed("first");
		assertServed(classUrl(FirstPage.class));
		assertServed(classUrl(SecondPage.class));
	}

	@Test
	void noPages()
	{
		tester.getApplication().mountPage("first", FirstPage.class);
		tester.getApplication().getSecuritySettings().setPageClassUrls(PageClassUrls.NONE);

		assertServed("first");
		assertNotServed(classUrl(FirstPage.class));
		assertNotServed(classUrl(SecondPage.class));
	}

	@Test
	void enforceMounts()
	{
		SecuritySettings settings = new SecuritySettings();
		assertEquals(PageClassUrls.UNMOUNTED, settings.getPageClassUrls());
		assertEquals(false, settings.getEnforceMounts());

		assertEquals(PageClassUrls.NONE, settings.setEnforceMounts(true).getPageClassUrls());
		assertEquals(true, settings.getEnforceMounts());
		assertEquals(PageClassUrls.ALL, settings.setEnforceMounts(false).getPageClassUrls());
	}

	private static String classUrl(Class<? extends IRequestablePage> pageClass)
	{
		return "wicket/bookmarkable/" + pageClass.getName();
	}

	private void assertServed(String url)
	{
		tester.executeUrl(url);
		assertTrue(tester.getLastRenderedPage() != null, url);
	}

	private void assertNotServed(String url)
	{
		tester.executeUrl(url);
		assertNull(tester.getLastRenderedPage(), url);
	}

	/**
	 * Page with a link
	 */
	public static class FirstPage extends WebPage implements IMarkupResourceStreamProvider
	{
		private static final long serialVersionUID = 1L;

		/**
		 * @param parameters
		 *            the page parameters
		 */
		public FirstPage(PageParameters parameters)
		{
			super(parameters);
			add(new StatelessLink<Void>("link")
			{
				private static final long serialVersionUID = 1L;

				@Override
				public void onClick()
				{
					clicks++;
				}
			});
		}

		@Override
		public IResourceStream getMarkupResourceStream(MarkupContainer container,
			Class<?> containerClass)
		{
			return new StringResourceStream("<html><body><a wicket:id=\"link\"></a></body></html>");
		}
	}

	/**
	 * Another page
	 */
	public static class SecondPage extends FirstPage
	{
		private static final long serialVersionUID = 1L;

		/**
		 * @param parameters
		 *            the page parameters
		 */
		public SecondPage(PageParameters parameters)
		{
			super(parameters);
		}
	}
}
