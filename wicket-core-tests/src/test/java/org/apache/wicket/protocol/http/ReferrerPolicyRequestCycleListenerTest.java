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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.apache.wicket.coep.CrossOriginEmbedderPolicyConfiguration.CoepMode;
import org.apache.wicket.mock.MockApplication;
import org.apache.wicket.protocol.http.ReferrerPolicyConfiguration.ReferrerPolicyMode;
import org.apache.wicket.util.tester.WicketTester;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * Tests for the {@code Referrer-Policy} header set by
 * {@link ReferrerPolicyRequestCycleListener}, and for the COOP/COEP headers on a response
 * that never resolves a handler.
 */
class ReferrerPolicyRequestCycleListenerTest
{
	private WicketTester tester;

	@AfterEach
	void tearDown()
	{
		if (tester != null)
		{
			tester.destroy();
		}
	}

	private WicketTester createTester(ReferrerPolicyMode mode, String... exemptions)
	{
		MockApplication application = new MockApplication()
		{
			@Override
			protected void init()
			{
				super.init();
				if (mode != null)
				{
					getSecuritySettings().setReferrerPolicyConfiguration(mode, exemptions);
				}
				mountPage("exempt", MockPage.class);
				mountPage("exempt/page", MockPage.class);
			}
		};
		return new WicketTester(application);
	}

	@Test
	void sameOriginByDefault()
	{
		tester = createTester(null);
		tester.startPage(MockPage.class);
		assertEquals("same-origin",
			tester.getLastResponse().getHeader("Referrer-Policy"));
	}

	@Test
	void configuredMode()
	{
		tester = createTester(ReferrerPolicyMode.NO_REFERRER);
		tester.startPage(MockPage.class);
		assertEquals("no-referrer",
			tester.getLastResponse().getHeader("Referrer-Policy"));
	}

	@Test
	void disabled()
	{
		tester = createTester(ReferrerPolicyMode.DISABLED);
		tester.startPage(MockPage.class);
		assertNull(tester.getLastResponse().getHeader("Referrer-Policy"));
	}

	@Test
	void exemptedPath()
	{
		tester = createTester(ReferrerPolicyMode.SAME_ORIGIN, "exempt");
		tester.executeUrl("exempt");
		assertNull(tester.getLastResponse().getHeader("Referrer-Policy"));
	}

	@Test
	void exemptedPathWildcard()
	{
		tester = createTester(ReferrerPolicyMode.SAME_ORIGIN, "exempt/*");
		tester.executeUrl("exempt/page");
		assertNull(tester.getLastResponse().getHeader("Referrer-Policy"));
	}

	@Test
	void headersOnResponseWithoutHandler()
	{
		MockApplication application = new MockApplication()
		{
			@Override
			protected void init()
			{
				super.init();
				getSecuritySettings().setCrossOriginEmbedderPolicyConfiguration(
					CoepMode.ENFORCING);
			}
		};
		tester = new WicketTester(application);

		// No handler is resolved for this path, so the headers can only come from
		// onBeginRequest.
		tester.executeUrl("no-such-path");

		assertEquals("same-origin",
			tester.getLastResponse().getHeader("Referrer-Policy"));
		assertEquals("same-origin",
			tester.getLastResponse().getHeader("Cross-Origin-Opener-Policy"));
		assertEquals("require-corp",
			tester.getLastResponse().getHeader("Cross-Origin-Embedder-Policy"));
	}
}
