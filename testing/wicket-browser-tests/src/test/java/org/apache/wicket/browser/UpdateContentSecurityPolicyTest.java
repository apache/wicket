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

import java.util.List;

import org.apache.wicket.browser.app.UpdatePage.Update;
import org.apache.wicket.browser.harness.Browser;
import org.apache.wicket.browser.harness.BrowserMatrix;
import org.apache.wicket.browser.harness.Client;
import org.apache.wicket.browser.harness.Engine;
import org.apache.wicket.browser.harness.Protocol;
import org.openqa.selenium.Keys;

/**
 * The scripts of an update under the default Content Security Policy: the ones Wicket renders run,
 * and a script in a model value that is not escaped does not, as when the page is loaded. The
 * protocol makes no difference to the policy, so one is enough. It is not plain HTTP, where
 * resource isolation refuses an Ajax request without Fetch Metadata.
 */
class UpdateContentSecurityPolicyTest extends BrowserTestCase
{
	@BrowserMatrix(protocols = Protocol.H1)
	void anAjaxUpdateDoesNotRunAnInlineScriptWithoutTheNonce(Browser browser, Protocol protocol,
		Engine engine)
	{
		assertBlocked(updateByAjax(open(browser, protocol, engine), Update.INLINE_SCRIPT),
			"injected", "inline");
	}

	@BrowserMatrix(protocols = Protocol.H1)
	void anAjaxUpdateDoesNotRunAnExternalScriptWithoutTheNonce(Browser browser,
		Protocol protocol, Engine engine)
	{
		assertBlocked(updateByAjax(open(browser, protocol, engine), Update.EXTERNAL_SCRIPT),
			"externalRan", externalScript(engine));
	}

	@BrowserMatrix(protocols = Protocol.H1)
	void aWebSocketUpdateDoesNotRunAnInlineScriptWithoutTheNonce(Browser browser,
		Protocol protocol, Engine engine)
	{
		assertBlocked(updateByWebSocket(open(browser, protocol, engine), Update.INLINE_SCRIPT),
			"injected", "inline");
	}

	@BrowserMatrix(protocols = Protocol.H1)
	void aWebSocketUpdateDoesNotRunAnExternalScriptWithoutTheNonce(Browser browser,
		Protocol protocol, Engine engine)
	{
		assertBlocked(updateByWebSocket(open(browser, protocol, engine), Update.EXTERNAL_SCRIPT),
			"externalRan", externalScript(engine));
	}

	@BrowserMatrix(protocols = Protocol.H1)
	void anAjaxUpdateRunsItsHeaderItems(Browser browser, Protocol protocol, Engine engine)
	{
		assertHeaderItems(updateByAjax(open(browser, protocol, engine), Update.HEADER_ITEMS));
	}

	@BrowserMatrix(protocols = Protocol.H1)
	void aWebSocketUpdateRunsItsHeaderItems(Browser browser, Protocol protocol, Engine engine)
	{
		assertHeaderItems(
			updateByWebSocket(open(browser, protocol, engine), Update.HEADER_ITEMS));
	}

	/** As when the page is opened in a second tab, and the first one opens its connection again. */
	@BrowserMatrix(protocols = Protocol.H1)
	void aWebSocketThatIsOpenedAgainRunsItsHeaderItems(Browser browser, Protocol protocol,
		Engine engine)
	{
		Client client = open(browser, protocol, engine);
		openSocketPage(client, client.app("update"));
		client.script("fetch(location.href).then(response => window.rendered = response.ok);");
		client.await("the page to be rendered again",
			() -> Boolean.TRUE.equals(client.script("return window.rendered;")));
		client.script("Wicket.WebSocket.close(); Wicket.WebSocket.createDefaultConnection();");
		client.await("the second connection",
			() -> client.events().stream().filter("opened"::equals).count() == 2);

		client.script("Wicket.WebSocket.send(arguments[0]);", Update.HEADER_ITEMS.name());
		awaitFinished(client);
		assertHeaderItems(client);
	}

	@BrowserMatrix(protocols = Protocol.H1)
	void theScriptsOfAWebSocketResourceRun(Browser browser, Protocol protocol, Engine engine)
	{
		Client client = open(browser, protocol, engine);
		openSocketPage(client, client.app("resource-socket"));
		client.script("Wicket.WebSocket.send('scripts');");
		awaitFinished(client);
		assertEquals(true, client.script("return window.prepended;"), client.describe());
		assertNothingBlocked(client);
	}

	@BrowserMatrix(protocols = Protocol.H1)
	void theComponentsOfAnAjaxUpdateWork(Browser browser, Protocol protocol, Engine engine)
	{
		Client client = updateByAjax(open(browser, protocol, engine), Update.COMPONENTS);

		client.await("button.in-dialog").sendKeys(Keys.ESCAPE);
		client.await("the dialog to close",
			() -> Boolean.FALSE.equals(exists(client, "button.in-dialog")));
		client.await("the lazy panel",
			() -> "loaded lazily".equals(text(client, ".lazy")));
		client.find("input.autocomplete").sendKeys("text");
		client.await(".wicket-aa li");

		assertNothingBlocked(client);
	}

	private static Client updateByAjax(Client client, Update update)
	{
		client.get(client.app("update"));
		client.await("#" + update.name()).click();
		awaitFinished(client);
		return client;
	}

	private static Client updateByWebSocket(Client client, Update update)
	{
		openSocketPage(client, client.app("update"));
		client.script("Wicket.WebSocket.send(arguments[0]);", update.name());
		awaitFinished(client);
		return client;
	}

	private static void awaitFinished(Client client)
	{
		client.await("the end of the update",
			() -> Boolean.TRUE.equals(client.script("return window.finished;")));
	}

	/**
	 * @return what the browser reports as blocked for a script of the application's own host. jQuery
	 *         requests the file and runs it as an inline script.
	 */
	private static String externalScript(Engine engine)
	{
		return engine == Engine.JQUERY ? "inline" : "external";
	}

	private static void assertBlocked(Client client, String variable, String url)
	{
		client.await("the script to run or to be blocked",
			() -> client.events().stream()
				.anyMatch(event -> event.startsWith("blocked script-src-elem") && event.contains(url))
				|| client.script("return window[arguments[0]];", variable) != null);
		assertNull(client.script("return window[arguments[0]];", variable), client.describe());
	}

	private static void assertHeaderItems(Client client)
	{
		assertEquals(true, client.script("return window.inlineRan;"), client.describe());
		assertEquals(true, client.script("return window.externalRan;"), client.describe());
		assertEquals("rgb(1, 2, 3)",
			client.script("return getComputedStyle(document.body).color;"), client.describe());
		assertNothingBlocked(client);
	}

	private static void assertNothingBlocked(Client client)
	{
		assertEquals(List.of(),
			client.events().stream().filter(event -> event.startsWith("blocked")).toList(),
			client.describe());
	}

	private static Object text(Client client, String selector)
	{
		return client.script("return document.querySelector(arguments[0]).textContent.trim();",
			selector);
	}

	private static Object exists(Client client, String selector)
	{
		return client.script("return document.querySelector(arguments[0]) !== null;", selector);
	}
}
