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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.apache.wicket.MarkupContainer;
import org.apache.wicket.markup.IMarkupResourceStreamProvider;
import org.apache.wicket.markup.html.WebPage;
import org.apache.wicket.mock.MockApplication;
import org.apache.wicket.protocol.http.FetchMetadataResourceIsolationPolicy;
import org.apache.wicket.protocol.http.IResourceIsolationPolicy;
import org.apache.wicket.protocol.http.OriginResourceIsolationPolicy;
import org.apache.wicket.protocol.http.ResourceIsolationConfiguration;
import org.apache.wicket.protocol.http.ResourceIsolationRequestCycleListener;
import org.apache.wicket.protocol.http.ResourceIsolationRequestCycleListener.CsrfAction;
import org.apache.wicket.protocol.http.WebApplication;
import org.apache.wicket.protocol.http.mock.MockHttpServletRequest;
import org.apache.wicket.protocol.ws.WebSocketAwareResourceIsolationRequestCycleListener;
import org.apache.wicket.protocol.ws.WebSocketHandshakePolicy;
import org.apache.wicket.protocol.ws.WebSocketSettings;
import org.apache.wicket.protocol.ws.api.IWebSocketConnection;
import org.apache.wicket.protocol.ws.api.WebSocketBehavior;
import org.apache.wicket.protocol.ws.api.WebSocketConnectionOriginFilter;
import org.apache.wicket.protocol.ws.api.WebSocketRequestHandler;
import org.apache.wicket.protocol.ws.api.message.ClosedMessage;
import org.apache.wicket.protocol.ws.api.message.ConnectedMessage;
import org.apache.wicket.protocol.ws.api.message.TextMessage;
import org.apache.wicket.protocol.ws.api.registry.IWebSocketConnectionRegistry;
import org.apache.wicket.protocol.ws.api.registry.PageIdKey;
import org.apache.wicket.request.component.IRequestablePage;
import org.apache.wicket.request.http.WebRequest;
import org.apache.wicket.util.resource.IResourceStream;
import org.apache.wicket.util.resource.StringResourceStream;
import org.apache.wicket.util.tester.WicketTester;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Tests that a registered {@link ResourceIsolationRequestCycleListener} decides whether a WebSocket
 * connection to a page may be opened.
 * <p>
 * The handshake that opens the connection is handled by the servlet container and never passes
 * through a request cycle, while every message sent over the connection invokes the
 * {@link WebSocketBehavior} of the page. The listener is therefore asked about the handshake when
 * the connection is opened, and a connection it refuses never reaches the page.
 */
@SuppressWarnings("removal")
class WebSocketResourceIsolationTest
{
	private static final String SEC_FETCH_SITE = FetchMetadataResourceIsolationPolicy.SEC_FETCH_SITE_HEADER;

	private static final String MESSAGE = "message";

	private static final String PAGE_EXPIRED = "Page expired";

	private WicketTester tester;

	private List<String> pushed;

	@BeforeEach
	void before()
	{
		RecordingPage.reset();
		TestWebSocketResource.resetCallbacks();
		pushed = new CopyOnWriteArrayList<>();

		tester = new WicketTester(new MockApplication()
		{
			@Override
			protected void init()
			{
				super.init();
				getSecuritySettings().getResourceIsolationConfiguration().setEnabled(false);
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
	}

	@AfterEach
	void after()
	{
		tester.destroy();
		RecordingPage.reset();
		TestWebSocketResource.resetCallbacks();
	}

	/**
	 * Without a listener the application has not asked for a cross-origin boundary, and a
	 * connection from another site is accepted as it always was.
	 */
	@Test
	void withoutAListenerACrossSiteConnectionIsAccepted()
	{
		RecordingPage page = startPage();

		TestWebSocketProcessor processor = connect(page.getPageId(), SEC_FETCH_SITE, "cross-site");
		processor.onMessage(MESSAGE);

		assertAccepted(processor);
	}

	@Test
	void aSameOriginConnectionIsAccepted()
	{
		register(new ResourceIsolationRequestCycleListener());
		RecordingPage page = startPage();

		TestWebSocketProcessor processor = connect(page.getPageId(), SEC_FETCH_SITE, "same-origin");
		processor.onMessage(MESSAGE);

		assertAccepted(processor);
	}

	@Test
	void aCrossSiteConnectionIsRefused()
	{
		register(new ResourceIsolationRequestCycleListener());
		RecordingPage page = startPage();

		TestWebSocketProcessor processor = connect(page.getPageId(), SEC_FETCH_SITE, "cross-site");
		processor.onMessage(MESSAGE);

		assertRefused(processor);
	}

	/**
	 * The variant meant for applications that use WebSockets skips the messages, but not the
	 * connection they are sent over.
	 */
	@Test
	void theWebSocketAwareListenerRefusesACrossSiteConnection()
	{
		register(new WebSocketAwareResourceIsolationRequestCycleListener());
		RecordingPage page = startPage();

		TestWebSocketProcessor processor = connect(page.getPageId(), SEC_FETCH_SITE, "cross-site");
		processor.onMessage(MESSAGE);

		assertRefused(processor);
	}

	/**
	 * A sibling origin, such as another subdomain, is refused unless the application trusts the
	 * origins of its own site.
	 */
	@Test
	void aSameSiteConnectionIsRefusedByDefault()
	{
		register(new WebSocketAwareResourceIsolationRequestCycleListener());
		RecordingPage page = startPage();

		TestWebSocketProcessor processor = connect(page.getPageId(), SEC_FETCH_SITE, "same-site");
		processor.onMessage(MESSAGE);

		assertRefused(processor);
	}

	@Test
	void aSameSiteConnectionIsAcceptedWhenTheApplicationTrustsItsSite()
	{
		register(new ResourceIsolationRequestCycleListener(
			new FetchMetadataResourceIsolationPolicy().setSameSiteAllowed(true)));
		RecordingPage page = startPage();

		TestWebSocketProcessor processor = connect(page.getPageId(), SEC_FETCH_SITE, "same-site");
		processor.onMessage(MESSAGE);

		assertAccepted(processor);
	}

	/**
	 * A browser that sends no fetch metadata with a handshake, such as Chromium, always sends
	 * Origin, and the handshake fallback refuses one that does not match.
	 */
	@Test
	void aForeignOriginIsRefusedWithoutFetchMetadata()
	{
		register(withHandshakeFallback());
		RecordingPage page = startPage();

		TestWebSocketProcessor processor = connect(page.getPageId(), WebRequest.HEADER_ORIGIN,
			"https://other.example");
		processor.onMessage(MESSAGE);

		assertRefused(processor);
	}

	/**
	 * Without fetch metadata, an {@code Origin} that names the server the handshake was sent to is
	 * the page's own, even though the handshake was made with a {@code ws} URL.
	 */
	@Test
	void aMatchingOriginIsAcceptedWithoutFetchMetadata()
	{
		register(withHandshakeFallback());
		RecordingPage page = startPage();

		TestWebSocketProcessor processor = connect(page.getPageId(), WebRequest.HEADER_ORIGIN,
			"http://localhost");
		processor.onMessage(MESSAGE);

		assertAccepted(processor);
	}

	/**
	 * Fetch Metadata comes first: the Origin is only consulted when it cannot decide.
	 */
	@Test
	void fetchMetadataDecidesBeforeTheOrigin()
	{
		register(withHandshakeFallback());
		RecordingPage page = startPage();

		TestWebSocketProcessor processor = connect(page.getPageId(), SEC_FETCH_SITE, "cross-site",
			WebRequest.HEADER_ORIGIN, "http://localhost");
		processor.onMessage(MESSAGE);

		assertRefused(processor);
	}

	/**
	 * A listener without the handshake fallback leaves a handshake without fetch metadata unknown,
	 * whatever its Origin.
	 */
	@Test
	void withoutTheFallbackAMatchingOriginIsNotEnough()
	{
		register(new ResourceIsolationRequestCycleListener(new ResourceIsolationConfiguration()));
		RecordingPage page = startPage();

		TestWebSocketProcessor processor = connect(page.getPageId(), WebRequest.HEADER_ORIGIN,
			"http://localhost");
		processor.onMessage(MESSAGE);

		assertRefused(processor);
	}

	/**
	 * A handshake that tells nothing about where it came from is an unknown outcome, which the
	 * listener aborts by default.
	 */
	@Test
	void aConnectionWithoutProvenanceIsRefusedByDefault()
	{
		register(new ResourceIsolationRequestCycleListener());
		RecordingPage page = startPage();

		TestWebSocketProcessor processor = connect(page.getPageId());
		processor.onMessage(MESSAGE);

		assertRefused(processor);
	}

	@Test
	void theAllowActionLetsARefusedConnectionThrough()
	{
		register(new ResourceIsolationRequestCycleListener()
			.setDisallowedOutcomeAction(CsrfAction.ALLOW));
		RecordingPage page = startPage();

		TestWebSocketProcessor processor = connect(page.getPageId(), SEC_FETCH_SITE, "cross-site");
		processor.onMessage(MESSAGE);

		assertAccepted(processor);
	}

	/**
	 * Suppressing a listener invocation renders the page instead, which a WebSocket connection
	 * cannot do, so the connection is refused just as it would be aborted.
	 */
	@Test
	void theSuppressActionRefusesTheConnection()
	{
		register(new ResourceIsolationRequestCycleListener()
			.setDisallowedOutcomeAction(CsrfAction.SUPPRESS));
		RecordingPage page = startPage();

		TestWebSocketProcessor processor = connect(page.getPageId(), SEC_FETCH_SITE, "cross-site");
		processor.onMessage(MESSAGE);

		assertRefused(processor);
	}

	@Test
	void aPageOptedOutOfResourceIsolationAcceptsACrossSiteConnection()
	{
		register(new ResourceIsolationRequestCycleListener()
		{
			@Override
			protected boolean isChecked(IRequestablePage targetedPage)
			{
				return (targetedPage instanceof RecordingPage) == false;
			}
		});
		RecordingPage page = startPage();

		TestWebSocketProcessor processor = connect(page.getPageId(), SEC_FETCH_SITE, "cross-site");
		processor.onMessage(MESSAGE);

		assertAccepted(processor);
	}

	@Test
	void aDisabledListenerAcceptsACrossSiteConnection()
	{
		register(new ResourceIsolationRequestCycleListener()
		{
			@Override
			protected boolean isEnabled()
			{
				return false;
			}
		});
		RecordingPage page = startPage();

		TestWebSocketProcessor processor = connect(page.getPageId(), SEC_FETCH_SITE, "cross-site");
		processor.onMessage(MESSAGE);

		assertAccepted(processor);
	}

	/**
	 * A connection to a page id the session does not have is closed as expired, whatever its
	 * origin, so that a client whose page has expired learns that a reload helps. It is never
	 * registered, so a page created later under that id does not inherit it.
	 */
	@Test
	void aConnectionToAPageTheSessionDoesNotHaveIsClosedAsExpired()
	{
		register(new ResourceIsolationRequestCycleListener());
		RecordingPage page = startPage();

		TestWebSocketProcessor sameOrigin = connect(page.getPageId() + 1, SEC_FETCH_SITE, "same-origin");
		TestWebSocketProcessor crossSite = connect(page.getPageId() + 1, SEC_FETCH_SITE, "cross-site");

		for (TestWebSocketProcessor processor : List.of(sameOrigin, crossSite))
		{
			assertFalse(processor.getTestConnection().isOpen());
			assertEquals(WebSocketConnectionOriginFilter.POLICY_VIOLATION_ERROR_CODE,
				processor.getTestConnection().getCloseCode());
			assertEquals(PAGE_EXPIRED, processor.getTestConnection().getCloseReason());
		}
		assertTrue(connections().isEmpty());
	}

	/**
	 * A policy that fails cannot have allowed the connection.
	 */
	@Test
	void aFailingPolicyRefusesTheConnection()
	{
		IResourceIsolationPolicy failing = (request, targetPage) -> {
			throw new IllegalStateException("failing policy");
		};
		register(new ResourceIsolationRequestCycleListener(failing));
		RecordingPage page = startPage();

		TestWebSocketProcessor processor = connect(page.getPageId(), SEC_FETCH_SITE, "same-origin");
		processor.onMessage(MESSAGE);

		assertRefused(processor);
	}

	/**
	 * Every registered listener is asked, and any one of them can refuse.
	 */
	@Test
	void anyRegisteredListenerCanRefuse()
	{
		register(new ResourceIsolationRequestCycleListener(
			(request, targetPage) -> IResourceIsolationPolicy.ResourceIsolationOutcome.ALLOWED));
		register(new ResourceIsolationRequestCycleListener(new OriginResourceIsolationPolicy()));
		RecordingPage page = startPage();

		TestWebSocketProcessor processor = connect(page.getPageId(), WebRequest.HEADER_ORIGIN,
			"https://other.example");
		processor.onMessage(MESSAGE);

		assertRefused(processor);
	}

	/**
	 * A shared WebSocketResource is not a listener on a page; its connections are decided by the
	 * IAuthorizationStrategy instead.
	 */
	@Test
	void aConnectionToASharedResourceIsNotChecked()
	{
		register(new ResourceIsolationRequestCycleListener());
		tester.getApplication().getSharedResources().add(TestWebSocketResource.TEXT,
			new TestWebSocketResource(MESSAGE));

		MockHttpServletRequest request = newHandshake(SEC_FETCH_SITE, "cross-site");
		request.addParameter("resourceName", TestWebSocketResource.TEXT);
		request.addParameter("context", "");
		TestWebSocketProcessor processor = open(request);

		assertTrue(processor.getTestConnection().isOpen());
		assertTrue(TestWebSocketResource.ON_CONNECT_CALLED.get());
	}

	/**
	 * A connection is put into the registry only once it has been accepted, so nothing that looks
	 * a connection up by its key - a push to the page - can reach it while it is being decided on.
	 */
	@Test
	void aConnectionIsNotRegisteredWhileItIsDecidedOn()
	{
		List<IWebSocketConnection> registeredDuringDecision = new CopyOnWriteArrayList<>();
		AtomicBoolean asked = new AtomicBoolean();
		register(new ResourceIsolationRequestCycleListener((request, targetPage) -> {
			asked.set(true);
			IWebSocketConnection registered = registry().getConnection(tester.getApplication(),
				sessionId(), key((RecordingPage)targetPage));
			if (registered != null)
			{
				registeredDuringDecision.add(registered);
			}
			return IResourceIsolationPolicy.ResourceIsolationOutcome.DISALLOWED;
		}));
		RecordingPage page = startPage();

		TestWebSocketProcessor processor = connect(page.getPageId(), SEC_FETCH_SITE, "cross-site");

		assertTrue(asked.get());
		assertTrue(registeredDuringDecision.isEmpty());
		assertRefused(processor);
	}

	/**
	 * A refused connection to a page that already has one, with the same key, leaves that
	 * connection registered and open, and pushes still reach it.
	 */
	@Test
	void aRefusedConnectionDoesNotReplaceTheConnectionOfThePage()
	{
		register(new ResourceIsolationRequestCycleListener());
		RecordingPage page = startPage();

		TestWebSocketProcessor accepted = connect(page.getPageId(), SEC_FETCH_SITE, "same-origin");
		TestWebSocketProcessor refused = connect(page.getPageId(), SEC_FETCH_SITE, "cross-site");

		assertFalse(refused.getTestConnection().isOpen());
		assertTrue(accepted.getTestConnection().isOpen());
		assertSame(accepted.getTestConnection(), registeredConnection(page));

		accepted.onMessage(MESSAGE);
		assertEquals(List.of(MESSAGE), RecordingPage.MESSAGES);
		assertEquals(List.of(MESSAGE.toUpperCase()), pushed);
	}

	/**
	 * The container reports the close of a refused connection like any other. The page never saw
	 * that connection, so it is not told about its close, and the connection the page does have
	 * stays registered.
	 */
	@Test
	void theCloseOfARefusedConnectionIsNotAnnounced()
	{
		register(new ResourceIsolationRequestCycleListener());
		RecordingPage page = startPage();

		TestWebSocketProcessor accepted = connect(page.getPageId(), SEC_FETCH_SITE, "same-origin");
		TestWebSocketProcessor refused = connect(page.getPageId(), SEC_FETCH_SITE, "cross-site");
		refused.onClose(refused.getTestConnection().getCloseCode(),
			refused.getTestConnection().getCloseReason());

		assertFalse(RecordingPage.CLOSED.get());
		assertSame(accepted.getTestConnection(), registeredConnection(page));
	}

	/**
	 * A frame that would arrive over a refused connection is not delivered over the connection that
	 * is registered under the same key.
	 */
	@Test
	void aMessageOverARefusedConnectionIsNotDelivered()
	{
		register(new ResourceIsolationRequestCycleListener());
		RecordingPage page = startPage();

		connect(page.getPageId(), SEC_FETCH_SITE, "same-origin");
		TestWebSocketProcessor refused = connect(page.getPageId(), SEC_FETCH_SITE, "cross-site");
		refused.onMessage(MESSAGE);

		assertTrue(RecordingPage.MESSAGES.isEmpty());
		assertTrue(pushed.isEmpty());
	}

	/**
	 * A refused connection does not keep the page locked, so a connection to the page from another
	 * thread is not held up.
	 */
	@Test
	void aRefusedConnectionLeavesThePageUnlocked() throws Exception
	{
		tester.getApplication().getRequestCycleSettings().setTimeout(Duration.ofMillis(500));
		register(new ResourceIsolationRequestCycleListener());
		RecordingPage page = startPage();

		connect(page.getPageId(), SEC_FETCH_SITE, "cross-site");
		TestWebSocketProcessor accepted = CompletableFuture
			.supplyAsync(() -> connect(page.getPageId(), SEC_FETCH_SITE, "same-origin"))
			.get(10, TimeUnit.SECONDS);
		accepted.onMessage(MESSAGE);

		assertAccepted(accepted);
	}

	/**
	 * A connection whose key a newer connection to the page has taken stays open, and its messages
	 * are still delivered, with the replies sent over that same connection.
	 */
	@Test
	void aReplacedConnectionStillDeliversItsMessages()
	{
		RecordingPage page = startPage();
		List<String> pushedToOlder = new CopyOnWriteArrayList<>();

		TestWebSocketProcessor older = connect(pushedToOlder, page.getPageId(), SEC_FETCH_SITE,
			"same-origin");
		connect(page.getPageId(), SEC_FETCH_SITE, "same-origin");
		older.onMessage(MESSAGE);

		assertEquals(List.of(MESSAGE), RecordingPage.MESSAGES);
		assertEquals(List.of(MESSAGE.toUpperCase()), pushedToOlder);
		assertTrue(pushed.isEmpty());
	}

	/**
	 * When a newer connection to the page has taken the key, closing the older one is announced
	 * but does not remove the newer one from the registry.
	 */
	@Test
	void closingAReplacedConnectionLeavesTheNewerOneRegistered()
	{
		RecordingPage page = startPage();

		TestWebSocketProcessor older = connect(page.getPageId(), SEC_FETCH_SITE, "same-origin");
		TestWebSocketProcessor newer = connect(page.getPageId(), SEC_FETCH_SITE, "same-origin");
		older.onClose(1001, "Going away");

		assertTrue(RecordingPage.CLOSED.get());
		assertSame(newer.getTestConnection(), registeredConnection(page));

		newer.onClose(1001, "Going away");

		assertNull(registeredConnection(page));
	}

	private void assertAccepted(TestWebSocketProcessor processor)
	{
		assertTrue(processor.getTestConnection().isOpen());
		assertTrue(RecordingPage.CONNECTED.get());
		assertEquals(List.of(MESSAGE), RecordingPage.MESSAGES);
		assertEquals(List.of(MESSAGE.toUpperCase()), pushed);
	}

	private void assertRefused(TestWebSocketProcessor processor)
	{
		assertFalse(processor.getTestConnection().isOpen());
		assertEquals(WebSocketConnectionOriginFilter.POLICY_VIOLATION_ERROR_CODE,
			processor.getTestConnection().getCloseCode());
		assertEquals(ResourceIsolationRequestCycleListener.ERROR_MESSAGE,
			processor.getTestConnection().getCloseReason());

		assertFalse(RecordingPage.CONNECTED.get());
		assertTrue(RecordingPage.MESSAGES.isEmpty());
		assertTrue(pushed.isEmpty());
		assertTrue(connections().isEmpty());
	}

	private static ResourceIsolationRequestCycleListener withHandshakeFallback()
	{
		return new ResourceIsolationRequestCycleListener(
			new ResourceIsolationConfiguration().addFallbackPolicies(
				new WebSocketHandshakePolicy(new OriginResourceIsolationPolicy())));
	}

	private void register(ResourceIsolationRequestCycleListener listener)
	{
		tester.getApplication().getRequestCycleListeners().add(listener);
	}

	private RecordingPage startPage()
	{
		RecordingPage page = new RecordingPage();
		tester.startPage(page);
		return page;
	}

	private TestWebSocketProcessor connect(int pageId, String... headers)
	{
		return connect(pushed, pageId, headers);
	}

	private TestWebSocketProcessor connect(List<String> sink, int pageId, String... headers)
	{
		MockHttpServletRequest request = newHandshake(headers);
		request.addParameter("pageId", String.valueOf(pageId));
		request.addParameter("context", RecordingPage.class.getName());
		return open(request, sink);
	}

	private MockHttpServletRequest newHandshake(String... headers)
	{
		MockHttpServletRequest request = new MockHttpServletRequest(tester.getApplication(),
			tester.getHttpSession(), null);
		request.addParameter(WebRequest.PARAM_AJAX_BASE_URL, ".");
		request.setMethod("GET");
		request.setHeader("Upgrade", "websocket");
		request.setHeader("Sec-WebSocket-Key", "dGhlIHNhbXBsZSBub25jZQ==");
		request.setHeader("Sec-WebSocket-Version", "13");
		for (int i = 0; i < headers.length; i += 2)
		{
			request.setHeader(headers[i], headers[i + 1]);
		}
		return request;
	}

	private TestWebSocketProcessor open(MockHttpServletRequest request)
	{
		return open(request, pushed);
	}

	private TestWebSocketProcessor open(MockHttpServletRequest request, List<String> sink)
	{
		TestWebSocketProcessor processor = new TestWebSocketProcessor(request,
			tester.getApplication())
		{
			@Override
			protected void onOutMessage(String message)
			{
				sink.add(message);
			}

			@Override
			protected void onOutMessage(byte[] message, int offset, int length)
			{
				sink.add(new String(message, offset, length));
			}
		};
		processor.onOpen(null);
		return processor;
	}

	private List<?> connections()
	{
		return List.copyOf(registry().getConnections(tester.getApplication()));
	}

	private IWebSocketConnectionRegistry registry()
	{
		return WebSocketSettings.Holder.get(tester.getApplication()).getConnectionRegistry();
	}

	private IWebSocketConnection registeredConnection(RecordingPage page)
	{
		return registry().getConnection(tester.getApplication(), sessionId(), key(page));
	}

	private String sessionId()
	{
		return tester.getHttpSession().getId();
	}

	private static PageIdKey key(RecordingPage page)
	{
		return new PageIdKey(page.getPageId(), RecordingPage.class.getName());
	}

	/**
	 * Records what reaches its {@link WebSocketBehavior}, in static fields because the page itself
	 * may be serialized between requests.
	 */
	static class RecordingPage extends WebPage implements IMarkupResourceStreamProvider
	{
		private static final long serialVersionUID = 1L;

		static final AtomicBoolean CONNECTED = new AtomicBoolean();

		static final AtomicBoolean CLOSED = new AtomicBoolean();

		static final List<String> MESSAGES = new CopyOnWriteArrayList<>();

		static void reset()
		{
			CONNECTED.set(false);
			CLOSED.set(false);
			MESSAGES.clear();
		}

		RecordingPage()
		{
			add(new WebSocketBehavior()
			{
				private static final long serialVersionUID = 1L;

				@Override
				protected void onConnect(ConnectedMessage message)
				{
					CONNECTED.set(true);
				}

				@Override
				protected void onClose(ClosedMessage message)
				{
					CLOSED.set(true);
				}

				@Override
				protected void onMessage(WebSocketRequestHandler handler, TextMessage message)
				{
					MESSAGES.add(message.getText());
					handler.push(message.getText().toUpperCase());
				}
			});
		}

		@Override
		public IResourceStream getMarkupResourceStream(MarkupContainer container,
			Class<?> containerClass)
		{
			return new StringResourceStream("<html><head></head><body></body></html>");
		}
	}
}
