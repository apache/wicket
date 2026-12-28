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

import java.util.Map;

import org.apache.wicket.browser.app.Probe;
import org.apache.wicket.browser.harness.Browser;
import org.apache.wicket.browser.harness.BrowserMatrix;
import org.apache.wicket.browser.harness.Client;
import org.apache.wicket.browser.harness.Engine;
import org.apache.wicket.browser.harness.Protocol;
import org.apache.wicket.browser.harness.RequestLog;

/**
 * A link to a listener on a protected page sends a visitor who has not signed in to the login
 * page, which sends them on to the link after they signed in. The browser reports that last
 * request as same-origin, but it is judged by where the link was.
 */
class ResumedDestinationTest extends BrowserTestCase
{
	@BrowserMatrix(protocols = { Protocol.H1, Protocol.H2 }, engines = Engine.JQUERY)
	void aListenerChosenOnAnotherSiteIsNotInvokedAfterSigningIn(Browser browser,
		Protocol protocol, Engine engine)
	{
		Client client = open(browser, protocol, engine);

		signInThrough(client, Client.CROSS_SITE_HOST);

		RequestLog.Entry resumed = client.awaitRequest(
			entry -> entry.pathQuery().contains("-link") && "same-origin".equals(entry.fetchSite()));
		assertEquals(403, resumed.status(), client.describe());
		assertEquals(0, Probe.count(Probe.SECURE_LINK), client.describe());
	}

	/**
	 * The same link on the application's own origin is followed after signing in, to a page whose
	 * WebSocket connection opens.
	 */
	@BrowserMatrix(protocols = { Protocol.H1, Protocol.H2 }, engines = Engine.JQUERY)
	void aListenerChosenOnTheSameOriginIsInvokedAfterSigningIn(Browser browser,
		Protocol protocol, Engine engine)
	{
		Client client = open(browser, protocol, engine);

		signInThrough(client, Client.APP_HOST);

		client.awaitEvent("opened"::equals);
		assertEquals(1, Probe.count(Probe.SECURE_LINK), client.describe());
	}

	private static void signInThrough(Client client, String host)
	{
		client.get(client.staticPage(host, "navigate.html",
			Map.of("href", client.app("secure?-1.-link"))));
		client.find("#link").click();
		client.await("button.sign-in").click();
	}
}
