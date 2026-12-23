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
package org.apache.wicket.protocol.ws.tester;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import org.apache.wicket.mock.MockApplication;
import org.apache.wicket.protocol.http.FetchMetadataResourceIsolationPolicy;
import org.apache.wicket.protocol.http.IResourceIsolationPolicy.RequestType;
import org.apache.wicket.protocol.http.IResourceIsolationPolicy.ResourceIsolationOutcome;
import org.apache.wicket.protocol.http.OriginResourceIsolationPolicy;
import org.apache.wicket.protocol.http.ResourceIsolationConfiguration;
import org.apache.wicket.protocol.http.WebApplication;
import org.apache.wicket.protocol.http.mock.MockHttpServletRequest;
import org.apache.wicket.protocol.ws.WebSocketHandshakePolicy;
import org.apache.wicket.protocol.ws.WebSocketSettings;
import org.apache.wicket.protocol.ws.tester.WebSocketResourceIsolationTest.RecordingPage;
import org.apache.wicket.request.http.WebRequest;
import org.apache.wicket.util.tester.WicketTester;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The resource isolation an application gets by default with {@code wicket-native-websocket}.
 */
class DefaultWebSocketResourceIsolationTest
{
	private WicketTester tester;

	private final AtomicInteger asked = new AtomicInteger();

	@BeforeEach
	void before()
	{
		RecordingPage.reset();
		asked.set(0);
		tester = newTester(configuration -> configuration.setPolicies((request, page) -> {
			asked.incrementAndGet();
			return new FetchMetadataResourceIsolationPolicy().isRequestAllowed(request, page);
		}));
	}

	private static WicketTester newTester(Consumer<ResourceIsolationConfiguration> configurer)
	{
		WicketTester tester = new WicketTester(new MockApplication()
		{
			@Override
			protected void init()
			{
				super.init();
				configurer.accept(getSecuritySettings().getResourceIsolationConfiguration());
			}
		});
		tester.getSession().bind();

		WebApplication application = tester.getApplication();
		if (application.getWicketFilter().getFilterPath() == null)
		{
			application.getWicketFilter().setFilterPath("");
		}
		WebSocketSettings.Holder.get(application)
			.setWebSocketPushMessageExecutor(new WebSocketSettings.SameThreadExecutor());
		return tester;
	}

	@AfterEach
	void after()
	{
		tester.destroy();
		RecordingPage.reset();
	}

	/**
	 * The handshake fallback survives an application that sets policies of its own.
	 */
	@Test
	void theHandshakeFallbackIsAdded()
	{
		List<?> fallback = tester.getApplication()
			.getSecuritySettings()
			.getResourceIsolationConfiguration()
			.getFallbackPolicies();

		assertEquals(1, fallback.size());
		assertTrue(fallback.get(0) instanceof WebSocketHandshakePolicy);
	}

	/**
	 * Chromium sends no Fetch Metadata with a handshake, only {@code Origin}.
	 */
	@Test
	void aSameOriginHandshakeWithoutFetchMetadataIsAccepted()
	{
		tester.setFetchMetadataEnabled(false);
		RecordingPage page = startPage();

		WebSocketTester webSocket = new WebSocketTester(tester, page);
		webSocket.sendMessage("message");

		assertTrue(webSocket.isConnectionOpen());
		assertEquals(List.of("message"), RecordingPage.MESSAGES);
	}

	@Test
	void aForeignHandshakeWithoutFetchMetadataIsRefused()
	{
		RecordingPage page = startPage();

		TestWebSocketProcessor processor = open(page, WebRequest.HEADER_ORIGIN,
			"https://other.example");
		processor.onMessage("message");

		assertFalse(processor.getTestConnection().isOpen());
		assertTrue(RecordingPage.MESSAGES.isEmpty());
	}

	/**
	 * An application that trusts its sibling origins has the handshake from Chromium, which sends
	 * no Fetch Metadata, judged by a handshake policy of its own before the fallback.
	 */
	@Test
	void anAcceptedOriginOfTheApplicationAppliesToAHandshakeWithoutFetchMetadata()
	{
		tester.destroy();
		tester = newTester(configuration -> configuration.setPolicies(
			new FetchMetadataResourceIsolationPolicy().setSameSiteAllowed(true),
			new WebSocketHandshakePolicy(
				new OriginResourceIsolationPolicy().addAcceptedOrigin("example.com"))));
		RecordingPage page = startPage();

		TestWebSocketProcessor sibling = open(page, WebRequest.HEADER_ORIGIN,
			"https://www.example.com");
		sibling.onMessage("sibling");
		TestWebSocketProcessor foreign = open(page, WebRequest.HEADER_ORIGIN,
			"https://other.example");
		foreign.onMessage("foreign");

		assertTrue(sibling.getTestConnection().isOpen());
		assertFalse(foreign.getTestConnection().isOpen());
		assertEquals(List.of("sibling"), RecordingPage.MESSAGES);
	}

	/**
	 * A sandboxed frame on any site opens a handshake with {@code Origin: null}.
	 */
	@Test
	void aHandshakeFromAnOpaqueOriginIsDisallowed()
	{
		WebSocketHandshakePolicy policy = new WebSocketHandshakePolicy(
			new OriginResourceIsolationPolicy());
		MockHttpServletRequest request = new MockHttpServletRequest(tester.getApplication(),
			tester.getHttpSession(), null);
		request.setMethod("GET");
		request.setHeader("Upgrade", "websocket");
		request.setHeader("Sec-WebSocket-Key", "dGhlIHNhbXBsZSBub25jZQ==");
		request.setHeader("Sec-WebSocket-Version", "13");
		request.setHeader(WebRequest.HEADER_ORIGIN, "null");

		assertEquals(ResourceIsolationOutcome.DISALLOWED,
			policy.isRequestAllowed(request, null, RequestType.LISTENER));
	}

	/**
	 * A handshake over HTTP/2 is an extended {@code CONNECT} without {@code Upgrade} and
	 * {@code Sec-WebSocket-Key}.
	 */
	@Test
	void aSameOriginHandshakeOverHttp2WithoutFetchMetadataIsAccepted()
	{
		RecordingPage page = startPage();

		MockHttpServletRequest request = newHandshake(page);
		request.setHeader("Sec-WebSocket-Version", "13");
		request.setHeader(WebRequest.HEADER_ORIGIN,
			request.getScheme() + "://" + request.getServerName() + ":" + request.getServerPort());
		TestWebSocketProcessor processor = open(request);
		processor.onMessage("message");

		assertTrue(processor.getTestConnection().isOpen());
		assertEquals(List.of("message"), RecordingPage.MESSAGES);
	}

	/**
	 * Messages carry no headers of their own, so only the handshake is judged.
	 */
	@Test
	void theMessagesOverAnAcceptedConnectionAreNotJudgedAgain()
	{
		RecordingPage page = startPage();
		asked.set(0);

		WebSocketTester webSocket = new WebSocketTester(tester, page);
		webSocket.sendMessage("one");
		webSocket.sendMessage("two");

		assertTrue(webSocket.isConnectionOpen());
		assertEquals(List.of("one", "two"), RecordingPage.MESSAGES);
		assertEquals(1, asked.get());
	}

	@Test
	void anOrdinaryRequestIsNotJudgedByItsOrigin()
	{
		WebSocketHandshakePolicy policy = new WebSocketHandshakePolicy(
			(request, page) -> ResourceIsolationOutcome.ALLOWED);
		MockHttpServletRequest request = new MockHttpServletRequest(tester.getApplication(),
			tester.getHttpSession(), null);
		request.setMethod("GET");
		request.setHeader("Sec-WebSocket-Key", "dGhlIHNhbXBsZSBub25jZQ==");
		request.setHeader("Sec-WebSocket-Version", "13");

		assertEquals(ResourceIsolationOutcome.UNKNOWN, policy.isRequestAllowed(request, null));

		request.setHeader("Upgrade", "WebSocket");
		assertEquals(ResourceIsolationOutcome.ALLOWED, policy.isRequestAllowed(request, null));

		request.setMethod("POST");
		assertEquals(ResourceIsolationOutcome.UNKNOWN, policy.isRequestAllowed(request, null));
	}

	private RecordingPage startPage()
	{
		RecordingPage page = new RecordingPage();
		tester.startPage(page);
		return page;
	}

	private TestWebSocketProcessor open(RecordingPage page, String... headers)
	{
		MockHttpServletRequest request = newHandshake(page);
		request.setHeader("Upgrade", "websocket");
		request.setHeader("Sec-WebSocket-Key", "dGhlIHNhbXBsZSBub25jZQ==");
		request.setHeader("Sec-WebSocket-Version", "13");
		for (int i = 0; i < headers.length; i += 2)
		{
			request.setHeader(headers[i], headers[i + 1]);
		}
		return open(request);
	}

	private MockHttpServletRequest newHandshake(RecordingPage page)
	{
		MockHttpServletRequest request = new MockHttpServletRequest(tester.getApplication(),
			tester.getHttpSession(), null);
		request.addParameter(WebRequest.PARAM_AJAX_BASE_URL, ".");
		request.addParameter("pageId", String.valueOf(page.getPageId()));
		request.addParameter("context", RecordingPage.class.getName());
		request.setMethod("GET");
		return request;
	}

	private TestWebSocketProcessor open(MockHttpServletRequest request)
	{
		TestWebSocketProcessor processor = new TestWebSocketProcessor(request,
			tester.getApplication())
		{
			@Override
			protected void onOutMessage(String message)
			{
			}

			@Override
			protected void onOutMessage(byte[] message, int offset, int length)
			{
			}
		};
		processor.onOpen(null);
		return processor;
	}
}
