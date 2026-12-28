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

import java.net.MalformedURLException;
import java.net.URI;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import org.openqa.selenium.Capabilities;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;
import org.openqa.selenium.firefox.FirefoxDriver;
import org.openqa.selenium.firefox.FirefoxOptions;
import org.openqa.selenium.remote.RemoteWebDriver;

/**
 * A browser the tests drive, headless, locally or on a Selenium grid.
 * <p>
 * The browsers accept the test server's self-signed certificate and resolve the host names the
 * tests use, {@link Client#APP_HOST}, {@link Client#SAME_SITE_HOST} and
 * {@link Client#CROSS_SITE_HOST}, to the test server. They are configured by system properties:
 * <dl>
 * <dt>{@value #BROWSERS_PROPERTY}</dt>
 * <dd>a comma separated list of the browsers to run, {@code chrome,firefox} by default;
 * {@value #BROWSER_PROPERTY} names a single one</dd>
 * <dt>{@value #REMOTE_PROPERTY}</dt>
 * <dd>the URL of a Selenium grid to run the browsers on</dd>
 * <dt>{@value #HOST_PROPERTY}</dt>
 * <dd>the address under which the browser reaches the test server, {@code 127.0.0.1} by default.
 * Firefox on a grid needs an IP address here.</dd>
 * </dl>
 */
public enum Browser
{
	/** Chrome, or Chrome for Testing when no Chrome is installed. */
	CHROME
	{
		@Override
		Capabilities options()
		{
			ChromeOptions options = new ChromeOptions();
			options.addArguments("--headless=new", "--window-size=1280,1024",
				"--host-resolver-rules=MAP *.test " + serverHost() + ", EXCLUDE localhost",
				"--disable-features=HttpsUpgrades");
			options.setAcceptInsecureCerts(true);
			return options;
		}

		@Override
		WebDriver createLocal(Capabilities options)
		{
			return new ChromeDriver((ChromeOptions)options);
		}
	},

	/** Firefox. */
	FIREFOX
	{
		@Override
		Capabilities options()
		{
			FirefoxOptions options = new FirefoxOptions();
			options.addArguments("-headless");
			options.setAcceptInsecureCerts(true);
			if (System.getProperty(REMOTE_PROPERTY) == null)
			{
				options.addPreference("network.dns.localDomains", String.join(",",
					Client.APP_HOST, Client.SAME_SITE_HOST, Client.CROSS_SITE_HOST));
			}
			else
			{
				options.addPreference("network.dns.forceResolve", serverHost());
			}
			options.addPreference("network.http.http2.websockets", true);
			options.addPreference("dom.security.https_first", false);
			return options;
		}

		@Override
		WebDriver createLocal(Capabilities options)
		{
			return new FirefoxDriver((FirefoxOptions)options);
		}
	};

	/** The system property that lists the browsers to run. */
	public static final String BROWSERS_PROPERTY = "wicket.selenium.browsers";

	/** The system property that names the single browser to run. */
	public static final String BROWSER_PROPERTY = "wicket.selenium.browser";

	/** The system property with the URL of a Selenium grid. */
	public static final String REMOTE_PROPERTY = "wicket.selenium.remote";

	/** The system property with the address the browser reaches the test server under. */
	public static final String HOST_PROPERTY = "wicket.selenium.host";

	abstract Capabilities options();

	abstract WebDriver createLocal(Capabilities options);

	/**
	 * Starts this browser.
	 *
	 * @return the driver of the started browser
	 */
	WebDriver create()
	{
		Capabilities options = options();
		String remote = System.getProperty(REMOTE_PROPERTY);
		if (remote == null)
		{
			return createLocal(options);
		}
		try
		{
			return new RemoteWebDriver(URI.create(remote).toURL(), options);
		}
		catch (MalformedURLException e)
		{
			throw new IllegalArgumentException(REMOTE_PROPERTY + " is not a URL: " + remote, e);
		}
	}

	private static String serverHost()
	{
		return System.getProperty(HOST_PROPERTY, "127.0.0.1");
	}

	/**
	 * @return the browsers the system properties select
	 */
	public static List<Browser> selected()
	{
		String names = System.getProperty(BROWSERS_PROPERTY,
			System.getProperty(BROWSER_PROPERTY, "chrome,firefox"));
		return Arrays.stream(names.split(","))
			.map(String::trim)
			.filter(name -> !name.isEmpty())
			.map(name -> valueOf(name.toUpperCase(Locale.ROOT)))
			.toList();
	}
}
