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
package org.apache.wicket.examples.websocket;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.apache.wicket.protocol.http.WebApplication;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.Test;

/**
 * Tests that the WebSocket examples run under the default Content-Security-Policy.
 */
class WebSocketDemoPagesTest extends WicketTestCase
{
	@Override
	protected WebApplication newApplication()
	{
		return new JSR356Application();
	}

	@Test
	void thePagesAreServedWithTheContentSecurityPolicy()
	{
		tester.startPage(WebSocketBehaviorDemoPage.class);

		String policy = tester.getLastResponse().getHeader("Content-Security-Policy");
		assertTrue(policy != null && policy.contains("script-src 'strict-dynamic' 'nonce-"), policy);
	}

	@Test
	void theChartLoadsNoScriptFromAnotherSite()
	{
		tester.startPage(WebSocketResourceDemoPage.class);

		tester.assertContains("charts.*\\.js");
		tester.assertContainsNot("<script[^>]+src=\"https?:");
	}
}
