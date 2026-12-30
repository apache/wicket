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
package org.apache.wicket.protocol.ws.javax;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.websocket.EndpointConfig;
import jakarta.websocket.Session;

import org.apache.wicket.protocol.http.mock.MockHttpSession;
import org.apache.wicket.protocol.ws.api.ServletRequestCopy;
import org.apache.wicket.protocol.ws.api.WebSocketConnectionOriginFilter;
import org.junit.jupiter.api.Test;

/**
 * Tests that {@link JavaxUpgradeHttpRequest} keeps the header contract of
 * {@link HttpServletRequest}, and describes the handshake it was created for.
 */
class JavaxUpgradeHttpRequestTest
{
	@Test
	void headerNamesAreCaseInsensitive()
	{
		JavaxUpgradeHttpRequest request = upgradeRequest(
			Map.of("origin", List.of("http://example.com")));

		assertEquals("http://example.com", request.getHeader("Origin"));
		assertEquals(List.of("http://example.com"), Collections.list(request.getHeaders("ORIGIN")));
	}

	@Test
	void headerNamesDifferingOnlyInCaseAreMerged()
	{
		Map<String, List<String>> headers = new LinkedHashMap<>();
		headers.put("Origin", List.of("http://example.com"));
		headers.put("origin", List.of("http://example.org"));

		JavaxUpgradeHttpRequest request = upgradeRequest(headers);

		assertEquals(List.of("Origin"), Collections.list(request.getHeaderNames()));
		assertEquals(List.of("http://example.com", "http://example.org"),
			Collections.list(request.getHeaders("origin")));
	}

	@Test
	void absentHeaderHasNoValues()
	{
		JavaxUpgradeHttpRequest request = upgradeRequest(null);

		assertNull(request.getHeader("Origin"));
		assertNotNull(request.getHeaders("Origin"));
		assertEquals(List.of(), Collections.list(request.getHeaders("Origin")));
		assertNotNull(request.getHeaderNames());
		assertEquals(List.of(), Collections.list(request.getHeaderNames()));
	}

	@Test
	void copyOfTheUpgradeRequestPassesTheOriginFilter()
	{
		ServletRequestCopy copy = new ServletRequestCopy(
			upgradeRequest(Map.of("origin", List.of("http://example.com"))));

		WebSocketConnectionOriginFilter filter = new WebSocketConnectionOriginFilter(
			List.of("http://example.com"));
		assertNull(filter.doFilter(copy));
		assertNull(filter.doFilter(copy));
		assertEquals("http://example.com", copy.getHeader("Origin"));
	}

	@Test
	void schemeHostAndPortAreThoseOfTheHandshake()
	{
		JavaxUpgradeHttpRequest secure = upgradeRequest(null,
			URI.create("wss://example.com/app/wicket/websocket"));
		assertEquals("https", secure.getScheme());
		assertTrue(secure.isSecure());
		assertEquals("example.com", secure.getServerName());
		assertEquals(443, secure.getServerPort());

		JavaxUpgradeHttpRequest plain = upgradeRequest(null,
			URI.create("ws://example.com:8080/app/wicket/websocket"));
		assertEquals("http", plain.getScheme());
		assertFalse(plain.isSecure());
		assertEquals("example.com", plain.getServerName());
		assertEquals(8080, plain.getServerPort());
	}

	@Test
	void hostHeaderNamesTheServerWhenTheRequestUriDoesNot()
	{
		JavaxUpgradeHttpRequest explicitPort = upgradeRequest(
			Map.of("Host", List.of("example.com:8443")), URI.create("/app/wicket/websocket"), true);
		assertEquals("https", explicitPort.getScheme());
		assertTrue(explicitPort.isSecure());
		assertEquals("example.com", explicitPort.getServerName());
		assertEquals(8443, explicitPort.getServerPort());

		JavaxUpgradeHttpRequest defaultPort = upgradeRequest(
			Map.of("Host", List.of("example.com")), URI.create("/app/wicket/websocket"), false);
		assertEquals("http", defaultPort.getScheme());
		assertFalse(defaultPort.isSecure());
		assertEquals("example.com", defaultPort.getServerName());
		assertEquals(80, defaultPort.getServerPort());
	}

	@Test
	void theHandshakeIsAnHttp11Get()
	{
		JavaxUpgradeHttpRequest request = upgradeRequest(null);

		assertEquals("GET", request.getMethod());
		assertEquals("HTTP/1.1", request.getProtocol());
	}

	@Test
	void cookiesAreThoseOfTheCookieHeaders()
	{
		JavaxUpgradeHttpRequest request = upgradeRequest(Map.of("Cookie",
			List.of("JSESSIONID=abc; theme = dark;flag; =nameless", "lang=en")));

		assertEquals(List.of("JSESSIONID=abc", "theme=dark", "lang=en"),
			Arrays.stream(request.getCookies())
				.map(cookie -> cookie.getName() + '=' + cookie.getValue())
				.toList());
	}

	@Test
	void cookieValuesAreUtf8()
	{
		JavaxUpgradeHttpRequest request = upgradeRequest(Map.of("Cookie",
			List.of("utf8=caf\u00c3\u00a9; latin1=caf\u00e9; decoded=\u20ac; quoted=\"a b\"")));

		assertEquals(List.of("caf\u00e9", "caf\u00e9", "\u20ac", "\"a b\""),
			Arrays.stream(request.getCookies()).map(Cookie::getValue).toList());
	}

	@Test
	void noCookieHeaderMeansNoCookies()
	{
		assertEquals(0, upgradeRequest(null).getCookies().length);
	}

	@Test
	void requestUriIsThePathWithoutTheQuery()
	{
		JavaxUpgradeHttpRequest request = upgradeRequest(null,
			URI.create("ws://example.com:8080/my%20app/wicket/websocket?pageId=1"));

		assertEquals("/my%20app/wicket/websocket", request.getRequestURI());
		assertEquals("http://example.com:8080/my%20app/wicket/websocket",
			request.getRequestURL().toString());
		assertEquals("pageId=1", request.getQueryString());
	}

	@Test
	void queryStringIsNotDecoded()
	{
		Session session = session(null,
			URI.create("ws://example.com/app/wicket/websocket?baseUrl=page%3F1%26x%3Dy"), false);
		when(session.getQueryString()).thenReturn("baseUrl=page?1&x=y");

		assertEquals("baseUrl=page%3F1%26x%3Dy", requestOf(session).getQueryString());
	}

	@Test
	void queryStringIsTheSessionsWhenTheRequestUriHasNone()
	{
		Session session = session(null, null, false);
		when(session.getQueryString()).thenReturn("pageId=1");

		assertEquals("pageId=1", requestOf(session).getQueryString());
	}

	@Test
	void requestUrlLeavesOutTheDefaultPort()
	{
		JavaxUpgradeHttpRequest request = upgradeRequest(null,
			URI.create("wss://example.com/app/wicket/websocket?pageId=1"));

		assertEquals("https://example.com/app/wicket/websocket",
			request.getRequestURL().toString());
	}

	@Test
	void remoteUserIsTheNameOfThePrincipal()
	{
		Session session = session(null, null, false);
		when(session.getUserPrincipal()).thenReturn(() -> "alice");

		assertEquals("alice", requestOf(session).getRemoteUser());
		assertNull(upgradeRequest(null).getRemoteUser());
	}

	@Test
	void remoteAddressIsTheOneTheContainerTells() throws UnknownHostException
	{
		Session session = session(null, null, false);
		InetAddress address = InetAddress.getByAddress(new byte[] { (byte)192, 0, 2, 1 });
		session.getUserProperties().put("jakarta.websocket.endpoint.remoteAddress",
			new InetSocketAddress(address, 54321));

		JavaxUpgradeHttpRequest request = requestOf(session);

		assertEquals("192.0.2.1", request.getRemoteAddr());
		assertEquals("192.0.2.1", request.getRemoteHost());
		assertEquals(54321, request.getRemotePort());
	}

	@Test
	void remoteAddressIsUnknownWhenTheContainerDoesNotTell()
	{
		JavaxUpgradeHttpRequest request = upgradeRequest(null);

		assertNull(request.getRemoteAddr());
		assertNull(request.getRemoteHost());
		assertEquals(0, request.getRemotePort());
	}

	@Test
	void copyOfTheUpgradeRequestDescribesTheHandshake()
	{
		ServletRequestCopy copy = new ServletRequestCopy(upgradeRequest(
			Map.of("Cookie", List.of("theme=dark")),
			URI.create("ws://example.com/app/wicket/websocket?pageId=1")));

		assertEquals("GET", copy.getMethod());
		assertEquals("HTTP/1.1", copy.getProtocol());
		assertEquals("/app/wicket/websocket", copy.getRequestURI());
		assertEquals("http", copy.getScheme());
		assertEquals("pageId=1", copy.getQueryString());
		Cookie[] cookies = copy.getCookies();
		assertEquals(1, cookies.length);
		assertEquals("theme", cookies[0].getName());
		assertEquals("dark", cookies[0].getValue());
	}

	private static JavaxUpgradeHttpRequest upgradeRequest(Map<String, List<String>> headers)
	{
		return upgradeRequest(headers, null);
	}

	private static JavaxUpgradeHttpRequest upgradeRequest(Map<String, List<String>> headers,
		URI requestUri)
	{
		return upgradeRequest(headers, requestUri, false);
	}

	private static JavaxUpgradeHttpRequest upgradeRequest(Map<String, List<String>> headers,
		URI requestUri, boolean secure)
	{
		return requestOf(session(headers, requestUri, secure));
	}

	private static JavaxUpgradeHttpRequest requestOf(Session session)
	{
		return new JavaxUpgradeHttpRequest(session, mock(EndpointConfig.class));
	}

	private static Session session(Map<String, List<String>> headers, URI requestUri,
		boolean secure)
	{
		Map<String, Object> userProperties = new HashMap<>();
		userProperties.put(JavaxUpgradeHttpRequest.SESSION, new MockHttpSession(null));
		if (headers != null)
		{
			userProperties.put(JavaxUpgradeHttpRequest.HEADERS, headers);
		}

		Session session = mock(Session.class);
		when(session.getUserProperties()).thenReturn(userProperties);
		when(session.getRequestURI()).thenReturn(requestUri);
		when(session.isSecure()).thenReturn(secure);
		return session;
	}
}
