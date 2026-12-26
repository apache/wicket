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
import java.util.Map;

import org.apache.wicket.browser.harness.Browser;
import org.apache.wicket.browser.harness.BrowserMatrix;
import org.apache.wicket.browser.harness.Client;
import org.apache.wicket.browser.harness.Engine;
import org.apache.wicket.browser.harness.Protocol;

/**
 * An image of the application has the header {@code Cross-Origin-Resource-Policy: same-site}, so
 * the browser does not show it on a page of another site, unless the image allows it.
 */
class CrossSiteImageTest extends BrowserTestCase
{
	private static final String LOADED = "loaded";

	private static final String BLOCKED = "error";

	@BrowserMatrix(engines = Engine.JQUERY)
	void anImageIsBlockedOnAnotherSite(Browser browser, Protocol protocol, Engine engine)
	{
		Client client = open(browser, protocol, engine);

		assertImage(BLOCKED, client, Client.CROSS_SITE_HOST, client.app("image"));
	}

	@BrowserMatrix(engines = Engine.JQUERY)
	void anImageThatAllowsItIsLoadedOnAnotherSite(Browser browser, Protocol protocol,
		Engine engine)
	{
		Client client = open(browser, protocol, engine);

		assertImage(LOADED, client, Client.CROSS_SITE_HOST, client.app("shared-image"));
	}

	@BrowserMatrix(engines = Engine.JQUERY)
	void anImageIsLoadedOnTheSameSite(Browser browser, Protocol protocol, Engine engine)
	{
		Client client = open(browser, protocol, engine);

		assertImage(LOADED, client, Client.SAME_SITE_HOST, client.app("image"));
	}

	/**
	 * A sandboxed frame has an opaque origin, which is on no site.
	 */
	@BrowserMatrix(engines = Engine.JQUERY)
	void anImageIsBlockedInASandboxedFrameOnTheApplicationsOrigin(Browser browser,
		Protocol protocol, Engine engine)
	{
		Client client = open(browser, protocol, engine);

		assertImageInASandbox(LOADED, client, client.app("shared-image"));
		assertImageInASandbox(BLOCKED, client, client.app("image"));
	}

	/**
	 * An image that was sent over HTTPS is not for a page that was sent over HTTP.
	 */
	@BrowserMatrix(protocols = Protocol.HTTP, engines = Engine.JQUERY)
	void anImageOverHttpsIsBlockedOnAnHttpPageOfTheSameSite(Browser browser, Protocol protocol,
		Engine engine)
	{
		Client https = open(browser, Protocol.H1, engine);
		Client client = open(browser, protocol, engine);

		assertImage(LOADED, client, Client.APP_HOST, https.app("shared-image"));
		assertImage(BLOCKED, client, Client.APP_HOST, https.app("image"));
	}

	private static void assertImage(String event, Client client, String host, String url)
	{
		client.get(client.staticPage(host, "image.html", Map.of("url", url)));

		assertImage(event, client);
	}

	private static void assertImageInASandbox(String event, Client client, String url)
	{
		client.get(client.staticPage(Client.APP_HOST, "sandbox.html",
			Map.of("page", "image.html", "url", url)));

		assertImage(event, client);
	}

	private static void assertImage(String event, Client client)
	{
		List<String> events = client.awaitEvent(any -> true);
		assertEquals(List.of(event), events, client.describe());
	}
}
