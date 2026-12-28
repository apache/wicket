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
package org.apache.wicket.request.resource;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.Serializable;
import java.time.Duration;
import java.util.function.Consumer;

import org.apache.wicket.protocol.http.mock.MockHttpServletResponse;
import org.apache.wicket.request.Url;
import org.apache.wicket.request.resource.AbstractResource.ResourceResponse;
import org.apache.wicket.request.resource.caching.FilenameWithVersionResourceCachingStrategy;
import org.apache.wicket.request.resource.caching.IStaticCacheableResource;
import org.apache.wicket.request.resource.caching.version.StaticResourceVersion;
import org.apache.wicket.util.resource.IResourceStream;
import org.apache.wicket.util.resource.StringResourceStream;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.Test;

/**
 * Tests for {@link AbstractResource}
 */
class AbstractResourceTest extends WicketTestCase
{
	private static final String NOT_CACHED = "no-cache, no-store";

	@Test
	void successIsCachedForTheDefaultDuration()
	{
		MockHttpServletResponse response = respond(data -> {
		});

		assertEquals(200, response.getStatus());
		assertEquals("private", response.getHeader("Cache-Control"));
	}

	@Test
	void errorIsNotCachedForTheDefaultDuration()
	{
		MockHttpServletResponse response = respond(data -> data.setError(403));

		assertEquals(403, response.getStatus());
		assertEquals(NOT_CACHED, response.getHeader("Cache-Control"));
	}

	@Test
	void errorStatusIsNotCachedForTheDefaultDuration()
	{
		MockHttpServletResponse response = respond(data -> data.setStatusCode(500));

		assertEquals(500, response.getStatus());
		assertEquals(NOT_CACHED, response.getHeader("Cache-Control"));
	}

	@Test
	void errorIsCachedForAnExplicitDuration()
	{
		MockHttpServletResponse response = respond(
			data -> data.setError(404).setCacheDuration(Duration.ofMinutes(1)));

		assertEquals(404, response.getStatus());
		assertEquals("private", response.getHeader("Cache-Control"));
	}

	/**
	 * The url of a static resource names its version, which the caching strategy takes as a
	 * permission to cache the response in public caches, for as long as possible.
	 */
	@Test
	void errorIsNotCachedByTheCachingStrategy()
	{
		tester.getApplication().getResourceSettings().setCachingStrategy(
			new FilenameWithVersionResourceCachingStrategy(new StaticResourceVersion("1")));
		ResourceReference reference = new ResourceReference(AbstractResourceTest.class, "static.txt")
		{
			@Override
			public IResource getResource()
			{
				return new ForbiddenStaticResource();
			}
		};
		tester.getApplication().getResourceReferenceRegistry().registerResourceReference(reference);
		Url url = Url.parse(tester.getRequestCycle().mapUrlFor(reference, null).toString());
		assertEquals("static-ver-1.txt", url.getSegments().get(url.getSegments().size() - 1));

		tester.executeUrl(url.toString());

		MockHttpServletResponse response = tester.getLastResponse();
		assertEquals(403, response.getStatus());
		assertEquals(NOT_CACHED, response.getHeader("Cache-Control"));
	}

	private MockHttpServletResponse respond(Consumer<ResourceResponse> customizer)
	{
		tester.startResource(new AbstractResource()
		{
			@Override
			protected ResourceResponse newResourceResponse(Attributes attributes)
			{
				ResourceResponse data = textResponse();
				customizer.accept(data);
				return data;
			}
		});
		return tester.getLastResponse();
	}

	private static ResourceResponse textResponse()
	{
		return new ResourceResponse().setContentType("text/plain")
			.setWriteCallback(new AbstractResource.WriteCallback()
			{
				@Override
				public void writeData(IResource.Attributes attributes)
				{
					attributes.getResponse().write("text");
				}
			});
	}

	private static class ForbiddenStaticResource extends AbstractResource
		implements
			IStaticCacheableResource
	{
		@Override
		protected ResourceResponse newResourceResponse(Attributes attributes)
		{
			return textResponse().setError(403);
		}

		@Override
		public boolean isCachingEnabled()
		{
			return true;
		}

		@Override
		public Serializable getCacheKey()
		{
			return "static.txt";
		}

		@Override
		public IResourceStream getResourceStream()
		{
			return new StringResourceStream("text");
		}
	}
}
