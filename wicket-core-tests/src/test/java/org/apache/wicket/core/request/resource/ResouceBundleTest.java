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
package org.apache.wicket.core.request.resource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.io.InputStream;
import java.io.Serializable;
import java.time.Instant;
import java.util.Arrays;
import java.util.Locale;

import org.apache.wicket.MarkupContainer;
import org.apache.wicket.markup.IMarkupResourceStreamProvider;
import org.apache.wicket.markup.head.CssHeaderItem;
import org.apache.wicket.markup.head.IHeaderResponse;
import org.apache.wicket.markup.head.JavaScriptHeaderItem;
import org.apache.wicket.markup.html.CrossOrigin;
import org.apache.wicket.markup.html.WebPage;
import org.apache.wicket.request.Url;
import org.apache.wicket.request.resource.CssResourceReference;
import org.apache.wicket.request.resource.IResource;
import org.apache.wicket.request.resource.JavaScriptResourceReference;
import org.apache.wicket.request.resource.ResourceReference;
import org.apache.wicket.request.resource.UrlResourceReference;
import org.apache.wicket.request.resource.caching.IStaticCacheableResource;
import org.apache.wicket.resource.bundles.ConcatBundleResource;
import org.apache.wicket.resource.bundles.ResourceBundleReference;
import org.apache.wicket.util.resource.AbstractResourceStream;
import org.apache.wicket.util.resource.IResourceStream;
import org.apache.wicket.util.resource.ResourceStreamNotFoundException;
import org.apache.wicket.util.resource.StringResourceStream;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Test cases for resource bundles
 * 
 * @author papegaaij
 */
class ResouceBundleTest extends WicketTestCase
{
	@BeforeEach
	void before()
	{
		tester.getSession().setLocale(Locale.ENGLISH);
	}

	/**
	 * Tests the concatenation of 2 javascript files
	 */
	@Test
	void concatBundle()
	{
		ConcatBundleResource bundle = new ConcatBundleResource(Arrays.asList(
			JavaScriptHeaderItem.forReference(new JavaScriptResourceReference(
				ResouceBundleTest.class, "a.js")),
			JavaScriptHeaderItem.forReference(new JavaScriptResourceReference(
				ResouceBundleTest.class, "b.js"))));

		tester.startResource(bundle);
		assertEquals("//a// b.js", tester.getLastResponseAsString().trim());
	}

	/**
	 * WICKET-6720 do not concat eagerly
	 */
	@Test
	void concatBundleLastModified()
	{
		final Instant lastModified = Instant.now();
		
		ConcatBundleResource bundle = new ConcatBundleResource(Arrays.asList(
			JavaScriptHeaderItem.forReference(new ResourceReference("foo") {
				public IResource getResource() {
					return new IStaticCacheableResource()
					{
						@Override
						public void respond(Attributes attributes)
						{
							fail();
						}

						@Override
						public boolean isCachingEnabled()
						{
							return true;
						}

						@Override
						public Serializable getCacheKey()
						{
							return "";
						}

						@Override
						public IResourceStream getResourceStream()
						{
							return new AbstractResourceStream()
							{
								
								@Override
								public Instant lastModifiedTime()
								{
									return lastModified;
								}
								
								@Override
								public InputStream getInputStream() throws ResourceStreamNotFoundException
								{
									return fail();
								}
								
								@Override
								public void close() throws IOException
								{
									fail();
								}
							};
						}
					};
				}
			})));

		assertEquals(lastModified, bundle.getResourceStream().lastModifiedTime());
	}

	/**
	 * Tests the replacement of provided resources by their bundle
	 * 
	 * @throws Exception
	 */
	@Test
	void providedResource() throws Exception
	{
		tester.getApplication()
			.getResourceBundles()
			.addJavaScriptBundle(ResouceBundleTest.class, "ab.js",
				new JavaScriptResourceReference(ResouceBundleTest.class, "a.js"),
				new JavaScriptResourceReference(ResouceBundleTest.class, "b.js"));

		executeTest(BundlesPage.class, "BundlesPage_result.html");
	}

	/**
	 * Tests the replacement of provided resources by their bundle with defer option
	 *
	 * @throws Exception
	 */
	@Test
	void providedResourceWithDefer() throws Exception
	{
		tester.getApplication()
		.getResourceBundles()
		.addJavaScriptBundle(ResouceBundleTest.class, "ab.js", true,
			new JavaScriptResourceReference(ResouceBundleTest.class, "a.js"),
			new JavaScriptResourceReference(ResouceBundleTest.class, "b.js"));

		executeTest(BundlesPage.class, "BundlesPage_result_defer.html");
	}

	/**
	 * Tests an external resource bundle
	 * 
	 * @throws Exception
	 */
	@Test
	void externalBundle() throws Exception
	{
		ResourceBundleReference bundle = new ResourceBundleReference(
			new UrlResourceReference(
				Url.parse("http://ajax.googleapis.com/ajax/libs/jquery/1.4.2/jquery.min.js")));
		bundle.addProvidedResources(
			JavaScriptHeaderItem.forReference(new JavaScriptResourceReference(
				ResouceBundleTest.class, "a.js")),
			JavaScriptHeaderItem.forReference(new JavaScriptResourceReference(
				ResouceBundleTest.class, "b.js")));

		tester.getApplication()
			.getResourceBundles()
			.addBundle(JavaScriptHeaderItem.forReference(bundle));


		executeTest(BundlesPage.class, "BundlesPage_ext_result.html");
	}

	@Test
	void externalBundlePreservesIntegrityAndCrossOrigin()
	{
		UrlResourceReference cdnRef = new UrlResourceReference(
			Url.parse("https://cdn.example.com/bundle.min.js"));
		cdnRef.setIntegrity("sha384-bundleHash");
		cdnRef.setCrossOrigin(CrossOrigin.ANONYMOUS);

		ResourceBundleReference bundle = new ResourceBundleReference(cdnRef);
		bundle.addProvidedResources(
			JavaScriptHeaderItem.forReference(new JavaScriptResourceReference(
				ResouceBundleTest.class, "a.js")),
			JavaScriptHeaderItem.forReference(new JavaScriptResourceReference(
				ResouceBundleTest.class, "b.js")));

		tester.getApplication()
			.getResourceBundles()
			.addBundle(JavaScriptHeaderItem.forReference(bundle));

		tester.startPage(BundlesPage.class);
		String response = tester.getLastResponseAsString();
		assertTrue(response.contains("https://cdn.example.com/bundle.min.js"), response);
		assertTrue(response.contains("integrity=\"sha384-bundleHash\""), response);
		assertTrue(response.contains("crossOrigin=\"anonymous\""), response);
	}

	@Test
	void javaScriptResourceReplacementPreservesIntegrityAndCrossOrigin()
	{
		UrlResourceReference cdnJs = new UrlResourceReference(
			Url.parse("https://cdn.example.com/a.js"));
		cdnJs.setIntegrity("sha384-jsHash");
		cdnJs.setCrossOrigin(CrossOrigin.ANONYMOUS);

		tester.getApplication().addResourceReplacement(
			new JavaScriptResourceReference(ResouceBundleTest.class, "a.js"), cdnJs);

		tester.startPage(BundlesPage.class);
		String response = tester.getLastResponseAsString();
		assertTrue(response.contains("https://cdn.example.com/a.js"), response);
		assertTrue(response.contains("integrity=\"sha384-jsHash\""), response);
		assertTrue(response.contains("crossOrigin=\"anonymous\""), response);
	}

	@Test
	void cssResourceReplacementPreservesIntegrityAndCrossOrigin()
	{
		CssResourceReference baseCss = new CssResourceReference(ResouceBundleTest.class, "a.css");
		UrlResourceReference cdnCss = new UrlResourceReference(
			Url.parse("https://cdn.example.com/a.css"));
		cdnCss.setIntegrity("sha384-cssHash");
		cdnCss.setCrossOrigin(CrossOrigin.USE_CREDENTIALS);

		tester.getApplication().addResourceReplacement(baseCss, cdnCss);

		tester.startPage(new CssReplacementPage(baseCss));
		String response = tester.getLastResponseAsString();
		assertTrue(response.contains("https://cdn.example.com/a.css"), response);
		assertTrue(response.contains("integrity=\"sha384-cssHash\""), response);
		assertTrue(response.contains("crossOrigin=\"use-credentials\""), response);
	}

	@Test
	void bundleIntegrityAndCrossOriginOverrideWrappedReference()
	{
		UrlResourceReference cdnRef = new UrlResourceReference(
			Url.parse("https://cdn.example.com/lib.js"));
		cdnRef.setIntegrity("sha384-wrapped");
		cdnRef.setCrossOrigin(CrossOrigin.ANONYMOUS);

		ResourceBundleReference bundle = new ResourceBundleReference(cdnRef);
		assertEquals("sha384-wrapped", bundle.getIntegrity());
		assertEquals(CrossOrigin.ANONYMOUS, bundle.getCrossOrigin());

		bundle.setIntegrity("sha384-override");
		bundle.setCrossOrigin(CrossOrigin.USE_CREDENTIALS);
		assertEquals("sha384-override", bundle.getIntegrity());
		assertEquals(CrossOrigin.USE_CREDENTIALS, bundle.getCrossOrigin());
	}

	private static class CssReplacementPage extends WebPage implements IMarkupResourceStreamProvider
	{
		private static final long serialVersionUID = 1L;
		private final CssResourceReference cssReference;

		CssReplacementPage(CssResourceReference cssReference)
		{
			this.cssReference = cssReference;
		}

		@Override
		public void renderHead(IHeaderResponse response)
		{
			response.render(CssHeaderItem.forReference(cssReference));
		}

		@Override
		public IResourceStream getMarkupResourceStream(MarkupContainer container,
			Class<?> containerClass)
		{
			return new StringResourceStream("<html><head></head><body></body></html>");
		}
	}
}
