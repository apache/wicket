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
package org.apache.wicket.browser.harness;

import org.apache.wicket.browser.app.Probe;
import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.openqa.selenium.WebDriver;

/**
 * Starts the {@link TestServer} and the browsers once for the whole test run, and stops them when
 * it ends. Each test starts with a new session and an empty {@link RequestLog}.
 */
public final class BrowserHarness implements BeforeAllCallback, BeforeEachCallback
{
	private static final ExtensionContext.Namespace NAMESPACE = ExtensionContext.Namespace
		.create(BrowserHarness.class);

	private ExtensionContext.Store store;

	@Override
	public void beforeAll(ExtensionContext context)
	{
		store = context.getRoot().getStore(NAMESPACE);
	}

	@Override
	public void beforeEach(ExtensionContext context)
	{
		Probe.reset();
		server().log().clear();
	}

	/**
	 * Opens a browser for a test.
	 *
	 * @param browser
	 *            the browser
	 * @param protocol
	 *            the protocol the test reaches the server with
	 * @param engine
	 *            the Ajax engine of the application the test uses
	 * @return the client, with a new session
	 */
	public Client open(Browser browser, Protocol protocol, Engine engine)
	{
		Client client = new Client(driver(browser), server(), protocol, engine);
		client.resetSession();
		server().log().clear();
		return client;
	}

	private TestServer server()
	{
		return store.computeIfAbsent(TestServer.class, key -> {
			try
			{
				return TestServer.start();
			}
			catch (Exception e)
			{
				throw new IllegalStateException("the test server did not start", e);
			}
		}, TestServer.class);
	}

	private WebDriver driver(Browser browser)
	{
		return store.computeIfAbsent(browser, key -> new Driver(browser.create()), Driver.class)
			.driver();
	}

	private record Driver(WebDriver driver) implements AutoCloseable
	{
		@Override
		public void close()
		{
			driver.quit();
		}
	}
}
