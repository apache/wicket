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

import static org.apache.wicket.protocol.http.FetchMetadataResourceIsolationPolicy.CROSS_SITE;
import static org.apache.wicket.protocol.http.FetchMetadataResourceIsolationPolicy.SEC_FETCH_SITE_HEADER;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import jakarta.servlet.http.HttpServletResponse;

import org.apache.wicket.mock.MockApplication;
import org.apache.wicket.request.cycle.IRequestCycleListener;
import org.apache.wicket.request.cycle.RequestCycle;
import org.apache.wicket.request.cycle.RequestCycleListenerCollection;
import org.apache.wicket.request.http.WebRequest;
import org.apache.wicket.util.tester.WicketTester;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * The {@link ResourceIsolationRequestCycleListener} that {@link WebApplication} registers from
 * {@link org.apache.wicket.settings.SecuritySettings#getResourceIsolationConfiguration()}.
 */
class DefaultResourceIsolationTest
{
	private WicketTester tester;

	@AfterEach
	void destroy()
	{
		if (tester != null)
		{
			tester.destroy();
		}
	}

	@Test
	void oneListenerIsRegisteredByDefault()
	{
		start(app -> {
		});

		assertEquals(1, isolationListeners().size());
	}

	@Test
	void noListenerIsRegisteredWhenDisabled()
	{
		start(app -> app.getSecuritySettings().getResourceIsolationConfiguration()
			.setEnabled(false));

		assertEquals(0, isolationListeners().size());
	}

	@Test
	void aSameOriginListenerInvocationIsAllowed()
	{
		start(app -> {
		});
		tester.startPage(FirstPage.class);

		tester.clickLink("link");

		tester.assertRenderedPage(SecondPage.class);
	}

	@Test
	void aCrossSiteListenerInvocationIsAborted()
	{
		start(app -> {
		});
		tester.startPage(FirstPage.class);

		tester.addRequestHeader(SEC_FETCH_SITE_HEADER, CROSS_SITE);
		tester.clickLink("link");

		assertEquals(HttpServletResponse.SC_FORBIDDEN, tester.getLastResponse().getStatus());
	}

	/**
	 * Only the Fetch Metadata policy is consulted, so a request that carries none is not decided by
	 * its {@code Origin}: it is aborted, although its origin is the application's own.
	 */
	@Test
	void aListenerInvocationWithoutFetchMetadataIsAborted()
	{
		start(app -> {
		});
		tester.setFetchMetadataEnabled(false);
		tester.startPage(FirstPage.class);

		tester.addRequestHeader(WebRequest.HEADER_ORIGIN, "http://localhost");
		tester.clickLink("link");

		assertEquals(HttpServletResponse.SC_FORBIDDEN, tester.getLastResponse().getStatus());
	}

	@Test
	void theConfigurationReachesTheListener()
	{
		start(app -> app.getSecuritySettings().getResourceIsolationConfiguration()
			.setErrorCode(HttpServletResponse.SC_BAD_REQUEST)
			.setErrorMessage("refused"));
		tester.startPage(FirstPage.class);

		tester.addRequestHeader(SEC_FETCH_SITE_HEADER, CROSS_SITE);
		tester.clickLink("link");

		assertEquals(HttpServletResponse.SC_BAD_REQUEST, tester.getLastResponse().getStatus());
		assertEquals("refused", tester.getLastResponse().getErrorMessage());
	}

	@Test
	void theListenerIsCreatedByTheFactory()
	{
		List<ResourceIsolationConfiguration> given = new ArrayList<>();
		start(app -> app.getSecuritySettings().getResourceIsolationConfiguration()
			.setListenerFactory(configuration -> {
				given.add(configuration);
				return new CustomListener(configuration);
			}));

		assertEquals(1, isolationListeners().size());
		assertTrue(isolationListeners().get(0) instanceof CustomListener);
		assertSame(tester.getApplication().getSecuritySettings()
			.getResourceIsolationConfiguration(), given.get(0));
	}

	@Test
	@SuppressWarnings("removal")
	void anApplicationThatRegistersItsOwnListenerDoesNotStart()
	{
		assertThrows(IllegalStateException.class, () -> start(app -> app.getRequestCycleListeners()
			.add(new ResourceIsolationRequestCycleListener())));
	}

	@Test
	void anOwnListenerInANestedCollectionIsFoundToo()
	{
		RequestCycleListenerCollection nested = new RequestCycleListenerCollection();
		nested.add(new ResourceIsolationRequestCycleListener(new ResourceIsolationConfiguration()));

		assertThrows(IllegalStateException.class,
			() -> start(app -> app.getRequestCycleListeners().add(nested)));
	}

	@Test
	void anApplicationMayNotRegisterItsOwnListenerWhenTheDefaultIsDisabled()
	{
		ResourceIsolationRequestCycleListener own = new ResourceIsolationRequestCycleListener(
			new ResourceIsolationConfiguration());

		assertThrows(IllegalStateException.class, () -> start(app -> {
			app.getSecuritySettings().getResourceIsolationConfiguration().setEnabled(false);
			app.getRequestCycleListeners().add(own);
		}));
	}

	/**
	 * The listener records where a request came from before a listener of the application can
	 * interrupt it, so that the destination it remembers is judged by that origin when resumed.
	 */
	@Test
	void theListenerBeginsTheRequestBeforeTheApplicationsListeners()
	{
		List<String> order = new ArrayList<>();
		start(app -> {
			app.getSecuritySettings().getResourceIsolationConfiguration().setListenerFactory(
				configuration -> new ResourceIsolationRequestCycleListener(configuration)
				{
					@Override
					public void onBeginRequest(RequestCycle cycle)
					{
						order.add("isolation");
						super.onBeginRequest(cycle);
					}
				});
			app.getRequestCycleListeners().add(new IRequestCycleListener()
			{
				@Override
				public void onBeginRequest(RequestCycle cycle)
				{
					order.add("application");
				}
			});
		});

		tester.startPage(FirstPage.class);

		assertEquals(List.of("isolation", "application"), order.subList(0, 2));
	}

	private void start(Consumer<WebApplication> init)
	{
		tester = new WicketTester(new MockApplication()
		{
			@Override
			protected void init()
			{
				super.init();
				init.accept(this);
			}
		});
	}

	private List<ResourceIsolationRequestCycleListener> isolationListeners()
	{
		List<ResourceIsolationRequestCycleListener> found = new ArrayList<>();
		for (IRequestCycleListener listener : tester.getApplication().getRequestCycleListeners())
		{
			if (listener instanceof ResourceIsolationRequestCycleListener isolation)
			{
				found.add(isolation);
			}
		}
		return found;
	}

	private static class CustomListener extends ResourceIsolationRequestCycleListener
	{
		CustomListener(ResourceIsolationConfiguration configuration)
		{
			super(configuration);
		}
	}
}
