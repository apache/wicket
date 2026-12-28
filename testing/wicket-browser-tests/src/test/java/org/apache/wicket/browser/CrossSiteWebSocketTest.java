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
 * A page on another origin opens a WebSocket connection to a page of the visitor's session. The
 * connection carries the session id in its URL, so that it reaches the session whether or not the
 * browser sends cookies along: only resource isolation stands in its way.
 */
class CrossSiteWebSocketTest extends BrowserTestCase
{
	@BrowserMatrix(engines = Engine.JQUERY)
	void aConnectionFromAnotherSiteIsRefused(Browser browser, Protocol protocol, Engine engine)
	{
		Client client = open(browser, protocol, engine);
		String url = openSocketPage(client, client.app("socket"));

		List<String> events = connectFrom(client, Client.CROSS_SITE_HOST, url, protocol, false);

		assertEquals(REFUSED, last(events), client.describe());
		assertEquals(1, Probe.count(Probe.CONNECTED), client.describe());
	}

	@BrowserMatrix(engines = Engine.JQUERY)
	void aConnectionFromAnotherOriginOnTheSameSiteIsRefused(Browser browser, Protocol protocol,
		Engine engine)
	{
		Client client = open(browser, protocol, engine);
		String url = openSocketPage(client, client.app("socket"));

		List<String> events = connectFrom(client, Client.SAME_SITE_HOST, url, protocol, false);

		assertEquals(REFUSED, last(events), client.describe());
		assertEquals(1, Probe.count(Probe.CONNECTED), client.describe());
	}

	/**
	 * Without resource isolation the same connection is accepted, so what refuses it in the other
	 * tests is resource isolation and nothing else.
	 */
	@BrowserMatrix(engines = Engine.JQUERY)
	void aConnectionFromAnotherSiteIsAcceptedWithoutResourceIsolation(Browser browser,
		Protocol protocol, Engine engine)
	{
		Client client = open(browser, protocol, engine);
		String url = openSocketPage(client, client.unprotected("socket"));

		List<String> events = connectFrom(client, Client.CROSS_SITE_HOST, url, protocol, true);

		assertTrue(events.contains(ECHO), client.describe());
		assertEquals(2, Probe.count(Probe.CONNECTED), client.describe());
	}

	// Unread data from the client can turn Jetty's refusal into a reset the browser reports as 1006
	private static List<String> connectFrom(Client client, String host, String url,
		Protocol protocol, boolean ping)
	{
		Map<String, String> parameters = ping ? Map.of("url", url, "ping", "")
			: Map.of("url", url);
		client.get(client.staticPage(host, "socket.html", parameters));
		List<String> events = awaitOutcome(client);

		List<RequestLog.Entry> handshakes = client.handshakes();
		assertEquals(2, handshakes.size(), client.describe());
		assertEquals(client.origin(host), handshakes.get(1).origin(), client.describe());
		assertArrivedOver(protocol, handshakes.get(1), client);
		return events;
	}
}
