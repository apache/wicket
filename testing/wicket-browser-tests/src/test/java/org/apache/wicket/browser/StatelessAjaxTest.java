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

import org.apache.wicket.browser.app.Probe;
import org.apache.wicket.browser.harness.Browser;
import org.apache.wicket.browser.harness.BrowserMatrix;
import org.apache.wicket.browser.harness.Client;
import org.apache.wicket.browser.harness.Engine;
import org.apache.wicket.browser.harness.Protocol;

/**
 * An Ajax update has the nonce of the document, or the browser blocks the styles and scripts it
 * adds.
 */
class StatelessAjaxTest extends BrowserTestCase
{
	@BrowserMatrix(protocols = Protocol.H1)
	void theStyleAndTheScriptOfAnUpdateWork(Browser browser, Protocol protocol, Engine engine)
	{
		Client client = open(browser, protocol, engine);

		client.get(client.app("stateless-ajax"));
		assertEquals("1", opacity(client), client.describe());

		client.find(".styled").click();
		client.await("the style", () -> "0.5".equals(opacity(client)));
		client.await("the script",
			() -> Boolean.TRUE.equals(client.script("return window.inlineRan;")));
		assertEquals(1, Probe.count(Probe.AJAX), client.describe());
	}

	/** Read in one step, because the update replaces the element. */
	private static Object opacity(Client client)
	{
		return client.script("return getComputedStyle(document.querySelector('.styled')).opacity;");
	}
}
