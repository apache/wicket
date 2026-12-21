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
import java.util.function.Predicate;

import org.apache.wicket.browser.app.Probe;
import org.apache.wicket.browser.harness.Browser;
import org.apache.wicket.browser.harness.BrowserMatrix;
import org.apache.wicket.browser.harness.Client;
import org.apache.wicket.browser.harness.Engine;
import org.apache.wicket.browser.harness.Protocol;
import org.apache.wicket.browser.harness.RequestLog;

/**
 * Another origin links to a listener, or posts a form to one. The listeners are on a stateless
 * page, so they are reached without a session and whether or not the browser sends cookies along:
 * only resource isolation stands in their way.
 */
class CrossSiteListenerTest extends BrowserTestCase
{
	private static final Predicate<RequestLog.Entry> LINK = entry -> entry.pathQuery()
		.contains("-link");

	private static final Predicate<RequestLog.Entry> FORM = entry -> "POST".equals(
		entry.method());

	@BrowserMatrix(protocols = { Protocol.H1, Protocol.H2 }, engines = Engine.JQUERY)
	void aLinkOnAnotherSiteDoesNotInvokeTheListener(Browser browser, Protocol protocol,
		Engine engine)
	{
		Client client = open(browser, protocol, engine);

		follow(client, Client.CROSS_SITE_HOST, linkUrl(client));

		assertEquals(403, client.awaitRequest(LINK).status(), client.describe());
		assertEquals(0, Probe.count(Probe.LINK), client.describe());
	}

	@BrowserMatrix(protocols = { Protocol.H1, Protocol.H2 }, engines = Engine.JQUERY)
	void aFormOnAnotherSiteDoesNotInvokeTheListener(Browser browser, Protocol protocol,
		Engine engine)
	{
		Client client = open(browser, protocol, engine);

		post(client, Client.CROSS_SITE_HOST, formUrl(client));

		assertEquals(403, client.awaitRequest(FORM).status(), client.describe());
		assertEquals(0, Probe.count(Probe.FORM), client.describe());
	}

	@BrowserMatrix(protocols = { Protocol.H1, Protocol.H2 }, engines = Engine.JQUERY)
	void aLinkOnAnotherOriginOnTheSameSiteDoesNotInvokeTheListener(Browser browser,
		Protocol protocol, Engine engine)
	{
		Client client = open(browser, protocol, engine);

		follow(client, Client.SAME_SITE_HOST, linkUrl(client));

		assertEquals(403, client.awaitRequest(LINK).status(), client.describe());
		assertEquals(0, Probe.count(Probe.LINK), client.describe());
	}

	/**
	 * The same link and form on the application's own origin invoke the listeners, so what stops
	 * them in the other tests is the origin.
	 */
	@BrowserMatrix(protocols = { Protocol.H1, Protocol.H2 }, engines = Engine.JQUERY)
	void aLinkAndAFormOnTheSameOriginInvokeTheListeners(Browser browser, Protocol protocol,
		Engine engine)
	{
		Client client = open(browser, protocol, engine);
		String link = linkUrl(client);
		String form = formUrl(client);

		follow(client, Client.APP_HOST, link);
		client.await("the link's listener", () -> Probe.count(Probe.LINK) == 1);
		post(client, Client.APP_HOST, form);
		client.await("the form's listener", () -> Probe.count(Probe.FORM) == 1);
	}

	/**
	 * Another site may still link to a page: only invoking a listener is refused.
	 */
	@BrowserMatrix(protocols = { Protocol.H1, Protocol.H2 }, engines = Engine.JQUERY)
	void aLinkOnAnotherSiteRendersThePage(Browser browser, Protocol protocol, Engine engine)
	{
		Client client = open(browser, protocol, engine);

		follow(client, Client.CROSS_SITE_HOST, client.app("listener"));

		client.await("a.link");
		assertEquals(200,
			client.awaitRequest(entry -> entry.pathQuery().endsWith("/listener")).status(),
			client.describe());
	}

	/**
	 * Wicket's Ajax requests carry the Fetch Metadata of a same-origin request, with either engine.
	 */
	@BrowserMatrix(protocols = { Protocol.H1, Protocol.H2 })
	void anAjaxLinkInvokesItsListener(Browser browser, Protocol protocol, Engine engine)
	{
		Client client = open(browser, protocol, engine);
		client.get(client.app("socket"));

		client.await("a.ajax").click();

		client.await("the Ajax listener", () -> Probe.count(Probe.AJAX) == 1);
	}

	private static String linkUrl(Client client)
	{
		client.get(client.app("listener"));
		return (String)client.script("return document.querySelector('a.link').href;");
	}

	private static String formUrl(Client client)
	{
		client.get(client.app("listener"));
		return (String)client.script("return document.querySelector('form.form').action;");
	}

	private static void follow(Client client, String host, String url)
	{
		client.get(client.staticPage(host, "navigate.html", Map.of("href", url)));
		client.log().clear();
		client.find("#link").click();
	}

	private static void post(Client client, String host, String url)
	{
		client.get(client.staticPage(host, "navigate.html", Map.of("action", url)));
		client.log().clear();
		client.find("#submit").click();
	}
}
