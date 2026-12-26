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

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import org.openqa.selenium.By;
import org.openqa.selenium.Cookie;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.TimeoutException;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.WebDriverWait;

/**
 * A browser on one {@link Protocol}, using the application with one {@link Engine}.
 * <p>
 * The pages the tests look at, the application's and the static ones, list what happened to their
 * WebSocket in {@code <ol id="events">}: {@code opened}, {@code message <data>},
 * {@code closed <code> <reason>} and {@code error}. They record from the start, so nothing is
 * missed by a test that reads them after the page has loaded.
 */
public final class Client
{
	/** The host name of the application. */
	public static final String APP_HOST = "wicket.test";

	/** Another origin on the application's site. */
	public static final String SAME_SITE_HOST = "other.wicket.test";

	/** Another site. */
	public static final String CROSS_SITE_HOST = "attacker.test";

	private static final Duration TIMEOUT = Duration.ofSeconds(10);

	private final WebDriver driver;

	private final TestServer server;

	private final Protocol protocol;

	private final Engine engine;

	Client(WebDriver driver, TestServer server, Protocol protocol, Engine engine)
	{
		this.driver = driver;
		this.server = server;
		this.protocol = protocol;
		this.engine = engine;
	}

	void resetSession()
	{
		// Over TLS Jetty marks the session cookie as secure, and a browser neither sends a secure
		// cookie over plain HTTP nor lets a plain HTTP response replace it: a test over plain HTTP
		// after one over TLS would keep no session. The cookies are deleted from a page over TLS,
		// which sees the secure ones as well.
		driver.get(Protocol.H1.scheme() + "://" + APP_HOST + ":" + server.port(Protocol.H1) +
			"/reset");
		driver.manage().deleteAllCookies();
	}

	/**
	 * @param host
	 *            the host name
	 * @return the origin of {@code host} on this client's protocol
	 */
	public String origin(String host)
	{
		return protocol.scheme() + "://" + host + ":" + server.port(protocol);
	}

	/**
	 * @param path
	 *            a path in the application
	 * @return the URL of {@code path} in the application with this client's engine
	 */
	public String app(String path)
	{
		return origin(APP_HOST) + "/" + engine.path() + "/" + path;
	}

	/**
	 * @param path
	 *            a path in the application
	 * @return the URL of {@code path} in the application without resource isolation
	 */
	public String unprotected(String path)
	{
		return origin(APP_HOST) + "/" + TestServer.UNPROTECTED + "/" + path;
	}

	/**
	 * @param host
	 *            the host to serve the page from
	 * @param page
	 *            the name of the page
	 * @param parameters
	 *            the parameters of the page
	 * @return the URL of a static page
	 */
	public String staticPage(String host, String page, Map<String, String> parameters)
	{
		return origin(host) + "/static/" + page + parameters.entrySet()
			.stream()
			.map(parameter -> parameter.getKey() + "=" +
				URLEncoder.encode(parameter.getValue(), StandardCharsets.UTF_8))
			.collect(Collectors.joining("&", "?", ""));
	}

	/**
	 * Loads a URL.
	 *
	 * @param url
	 *            the URL
	 */
	public void get(String url)
	{
		driver.get(url);
	}

	/**
	 * @param selector
	 *            a CSS selector
	 * @return the first element that matches it
	 */
	public WebElement find(String selector)
	{
		return driver.findElement(By.cssSelector(selector));
	}

	/**
	 * Waits until an element exists.
	 *
	 * @param selector
	 *            a CSS selector
	 * @return the first element that matches it
	 */
	public WebElement await(String selector)
	{
		return wait("an element matching " + selector).until(
			d -> d.findElements(By.cssSelector(selector)).stream().findFirst().orElse(null));
	}

	/**
	 * Waits until a condition holds.
	 *
	 * @param description
	 *            what is waited for, for the message of a timeout
	 * @param condition
	 *            the condition
	 */
	public void await(String description, BooleanSupplier condition)
	{
		wait(description).until(d -> condition.getAsBoolean());
	}

	/**
	 * Runs a script in the current page.
	 *
	 * @param script
	 *            the script
	 * @param arguments
	 *            its arguments
	 * @return what it returned
	 */
	public Object script(String script, Object... arguments)
	{
		return ((JavascriptExecutor)driver).executeScript(script, arguments);
	}

	/**
	 * @return what the current page recorded about its WebSocket so far
	 */
	public List<String> events()
	{
		Object events = script("""
			const list = document.getElementById('events');
			return list ? Array.from(list.children, item => item.textContent) : [];
			""");
		return ((List<?>)events).stream().map(String::valueOf).toList();
	}

	/**
	 * Waits until the current page recorded an event.
	 *
	 * @param event
	 *            the event
	 * @return all events recorded until then
	 */
	public List<String> awaitEvent(Predicate<String> event)
	{
		await("a WebSocket event", () -> events().stream().anyMatch(event));
		return events();
	}

	/**
	 * @return the URL Wicket's default WebSocket connection of the current page was opened with,
	 *         carrying the session id, so that a page on another site can open a connection to
	 *         the same session whether or not the browser sends the session cookie along
	 */
	public String socketUrl()
	{
		String url = (String)script("return Wicket.WebSocket.INSTANCE.ws.url;");
		if (url.contains(";jsessionid="))
		{
			return url;
		}
		Cookie session = driver.manage().getCookieNamed("JSESSIONID");
		int query = url.indexOf('?');
		return url.substring(0, query) + ";jsessionid=" + session.getValue() +
			url.substring(query);
	}

	/**
	 * @return the requests the server received for this test
	 */
	public RequestLog log()
	{
		return server.log();
	}

	/**
	 * Waits until the server received a request and responded to it.
	 *
	 * @param request
	 *            the request
	 * @return the first such request
	 */
	public RequestLog.Entry awaitRequest(Predicate<RequestLog.Entry> request)
	{
		Predicate<RequestLog.Entry> completed = entry -> entry.status() != 0;
		await("a request", () -> !log().find(request.and(completed)).isEmpty());
		return log().find(request.and(completed)).get(0);
	}

	/**
	 * @return the WebSocket handshakes the server received for this test
	 */
	public List<RequestLog.Entry> handshakes()
	{
		return log().find(RequestLog.Entry::isHandshake);
	}

	/**
	 * @return a description of the state of the test, for the message of a failed assertion
	 */
	public String describe()
	{
		return "events: " + events() + "\nrequests:" + log();
	}

	private WebDriverWait wait(String description)
	{
		return new WebDriverWait(driver, TIMEOUT, Duration.ofMillis(50))
		{
			@Override
			protected RuntimeException timeoutException(String message, Throwable lastException)
			{
				return new TimeoutException(
					"waited for " + description + "\n" + safeDescribe(), lastException);
			}
		};
	}

	private String safeDescribe()
	{
		try
		{
			return describe();
		}
		catch (RuntimeException e)
		{
			return "requests:" + log();
		}
	}
}
