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

import org.apache.wicket.browser.harness.Browser;
import org.apache.wicket.browser.harness.BrowserHarness;
import org.apache.wicket.browser.harness.BrowserTest;
import org.apache.wicket.browser.harness.Client;
import org.apache.wicket.browser.harness.Engine;
import org.apache.wicket.browser.harness.Protocol;
import org.apache.wicket.browser.harness.RequestLog;
import org.apache.wicket.protocol.http.ResourceIsolationRequestCycleListener;
import org.eclipse.jetty.http.HttpVersion;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * The base of the browser tests.
 */
@BrowserTest
abstract class BrowserTestCase
{
	/** How the page records a connection that resource isolation refused. */
	static final String REFUSED = "closed 1008 " + ResourceIsolationRequestCycleListener.ERROR_MESSAGE;

	/** How the page records the answer to the {@code ping} it sends. */
	static final String ECHO = "message echo ping";

	@RegisterExtension
	static final BrowserHarness HARNESS = new BrowserHarness();

	static Client open(Browser browser, Protocol protocol, Engine engine)
	{
		return HARNESS.open(browser, protocol, engine);
	}

	/**
	 * Loads a page with a WebSocket connection and waits until it is open.
	 *
	 * @return the URL of the connection, to open another one to the same page from elsewhere
	 */
	static String openSocketPage(Client client, String url)
	{
		client.get(url);
		client.awaitEvent("opened"::equals);
		return client.socketUrl();
	}

	/**
	 * @return the events up to and including the close of the connection, or the answer to
	 *         {@code ping}
	 */
	static List<String> awaitOutcome(Client client)
	{
		return client.awaitEvent(event -> event.equals(ECHO) || event.startsWith("closed"));
	}

	static String last(List<String> events)
	{
		return events.get(events.size() - 1);
	}

	/**
	 * Asserts that a handshake arrived over the protocol the test asked for, so that a browser
	 * that fell back to another one fails the test instead of passing without testing it.
	 */
	static void assertArrivedOver(Protocol protocol, RequestLog.Entry handshake, Client client)
	{
		if (protocol == Protocol.H2)
		{
			assertEquals(HttpVersion.HTTP_2, handshake.version(), client.describe());
			assertEquals("CONNECT", handshake.method(), client.describe());
		}
		else
		{
			assertEquals(HttpVersion.HTTP_1_1, handshake.version(), client.describe());
			assertEquals("GET", handshake.method(), client.describe());
		}
	}
}
