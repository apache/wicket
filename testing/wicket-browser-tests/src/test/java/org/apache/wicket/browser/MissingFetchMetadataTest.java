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
import static org.junit.jupiter.api.Assertions.assertNull;

import org.apache.wicket.browser.app.Probe;
import org.apache.wicket.browser.harness.Browser;
import org.apache.wicket.browser.harness.BrowserMatrix;
import org.apache.wicket.browser.harness.Client;
import org.apache.wicket.browser.harness.Engine;
import org.apache.wicket.browser.harness.Protocol;
import org.apache.wicket.browser.harness.RequestLog;

/**
 * Browsers send Fetch Metadata only to potentially trustworthy origins. Over plain HTTP to a host
 * other than {@code localhost} they send none, and a listener invocation is refused, because
 * nothing tells where it came from.
 */
class MissingFetchMetadataTest extends BrowserTestCase
{
	@BrowserMatrix(protocols = Protocol.HTTP)
	void overPlainHttpAnAjaxLinkDoesNotInvokeItsListener(Browser browser, Protocol protocol,
		Engine engine)
	{
		Client client = open(browser, protocol, engine);
		client.get(client.app("socket"));
		client.log().clear();

		client.await("a.ajax").click();

		RequestLog.Entry ajax = client.awaitRequest(
			entry -> !entry.isHandshake() && entry.pathQuery().contains("-ajax"));
		assertNull(ajax.fetchSite(), client.describe());
		assertEquals(403, ajax.status(), client.describe());
		assertEquals(0, Probe.count(Probe.AJAX), client.describe());
	}

	@BrowserMatrix(protocols = Protocol.HTTP)
	void overPlainHttpToLocalhostAnAjaxLinkInvokesItsListener(Browser browser, Protocol protocol,
		Engine engine)
	{
		Client client = open(browser, protocol, engine);
		client.get(client.origin("localhost") + "/" + engine.path() + "/socket");

		client.await("a.ajax").click();

		client.await("the Ajax listener", () -> Probe.count(Probe.AJAX) == 1);
	}
}
