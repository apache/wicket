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
package org.apache.wicket.browser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.apache.wicket.browser.app.Probe;
import org.apache.wicket.browser.harness.Browser;
import org.apache.wicket.browser.harness.BrowserMatrix;
import org.apache.wicket.browser.harness.Client;
import org.apache.wicket.browser.harness.Engine;
import org.apache.wicket.browser.harness.Protocol;
import org.apache.wicket.browser.harness.RequestLog;

/**
 * A sandboxed frame has an opaque origin, and sends {@code Origin: null} with a WebSocket
 * handshake, wherever it is served from. Such a connection is refused even when it is served from
 * the application's own origin, and over plain HTTP, where only the {@code Origin} is known.
 */
class OpaqueOriginWebSocketTest extends BrowserTestCase
{
	@BrowserMatrix(engines = Engine.JQUERY)
	void aConnectionFromASandboxedFrameOnAnotherSiteIsRefused(Browser browser,
		Protocol protocol, Engine engine)
	{
		Client client = open(browser, protocol, engine);
		String url = openSocketPage(client, client.app("socket"));

		List<String> events = connectFromSandbox(client, Client.CROSS_SITE_HOST, url,
			protocol, false);

		assertEquals(REFUSED, last(events), client.describe());
		assertEquals(1, Probe.count(Probe.CONNECTED), client.describe());
	}

	@BrowserMatrix(engines = Engine.JQUERY)
	void aConnectionFromASandboxedFrameOnTheApplicationsOriginIsRefused(Browser browser,
		Protocol protocol, Engine engine)
	{
		Client client = open(browser, protocol, engine);
		String url = openSocketPage(client, client.app("socket"));

		List<String> events = connectFromSandbox(client, Client.APP_HOST, url, protocol, false);

		assertEquals(REFUSED, last(events), client.describe());
		assertEquals(1, Probe.count(Probe.CONNECTED), client.describe());
	}

	/**
	 * Without resource isolation the same connection is accepted.
	 */
	@BrowserMatrix(engines = Engine.JQUERY)
	void aConnectionFromASandboxedFrameIsAcceptedWithoutResourceIsolation(Browser browser,
		Protocol protocol, Engine engine)
	{
		Client client = open(browser, protocol, engine);
		String url = openSocketPage(client, client.unprotected("socket"));

		List<String> events = connectFromSandbox(client, Client.APP_HOST, url, protocol, true);

		assertTrue(events.contains(ECHO), client.describe());
		assertEquals(2, Probe.count(Probe.CONNECTED), client.describe());
	}

	// Unread data from the client can turn Jetty's refusal into a reset the browser reports as 1006
	private static List<String> connectFromSandbox(Client client, String host, String url,
		Protocol protocol, boolean ping)
	{
		Map<String, String> parameters = ping ? Map.of("url", url, "ping", "")
			: Map.of("url", url);
		client.get(client.staticPage(host, "sandbox.html", parameters));
		List<String> events = awaitOutcome(client);

		List<RequestLog.Entry> handshakes = client.handshakes();
		assertEquals(2, handshakes.size(), client.describe());
		assertEquals("null", handshakes.get(1).origin(), client.describe());
		assertArrivedOver(protocol, handshakes.get(1), client);
		return events;
	}
}
