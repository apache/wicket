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

import java.util.List;

import org.apache.wicket.browser.app.Probe;
import org.apache.wicket.browser.harness.Browser;
import org.apache.wicket.browser.harness.BrowserMatrix;
import org.apache.wicket.browser.harness.Client;
import org.apache.wicket.browser.harness.Engine;
import org.apache.wicket.browser.harness.Protocol;

/**
 * A page's own WebSocket connection is accepted, whichever protocol carries the handshake: an
 * HTTP/1.1 upgrade, or an extended CONNECT over HTTP/2 (RFC 8441), which has no {@code Upgrade}
 * or {@code Sec-WebSocket-Key}. Over plain HTTP the browser sends no Fetch Metadata, and the
 * handshake is judged by its {@code Origin}.
 */
class SameOriginWebSocketTest extends BrowserTestCase
{
	@BrowserMatrix
	void aConnectionFromThePageItselfIsAccepted(Browser browser, Protocol protocol, Engine engine)
	{
		Client client = open(browser, protocol, engine);

		openSocketPage(client, client.app("socket"));
		client.script("Wicket.WebSocket.send('ping');");

		assertEquals(List.of("opened", ECHO), awaitOutcome(client), client.describe());
		assertEquals(1, Probe.count(Probe.CONNECTED), client.describe());
		assertEquals(1, client.handshakes().size(), client.describe());
		assertArrivedOver(protocol, client.handshakes().get(0), client);
	}
}
