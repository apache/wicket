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
package org.apache.wicket.protocol.ws.api;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.Serializable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;

import org.apache.wicket.MarkupContainer;
import org.apache.wicket.markup.IMarkupResourceStreamProvider;
import org.apache.wicket.markup.html.WebPage;
import org.apache.wicket.protocol.http.FetchMetadataResourceIsolationPolicy;
import org.apache.wicket.protocol.http.mock.MockHttpServletRequest;
import org.apache.wicket.protocol.ws.api.message.TextMessage;
import org.apache.wicket.request.Url;
import org.apache.wicket.request.UrlRenderer;
import org.apache.wicket.request.cycle.RequestCycle;
import org.apache.wicket.request.http.WebRequest;
import org.apache.wicket.util.resource.IResourceStream;
import org.apache.wicket.util.resource.StringResourceStream;
import org.apache.wicket.util.tester.WicketTester;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Tests that the base URL a WebSocket connection is opened with only sets the path that URLs are
 * rendered relative to, and that the protocol, host and port of a full URL come from the request.
 */
class WebSocketBaseUrlAuthorityTest
{
	private WicketTester tester;

	@BeforeEach
	void before()
	{
		tester = new WicketTester();
		tester.getApplication().getWicketFilter().setFilterPath("");
	}

	@AfterEach
	void after()
	{
		tester.destroy();
	}

	/**
	 * The base URL the page sends has no authority, so the full URL takes it from the request.
	 */
	@Test
	void contextRelativeBaseUrl()
	{
		Rendered rendered = renderInMessage("wicket/page?0");

		Url full = Url.parse(rendered.full);
		assertEquals("localhost", full.getHost());
		assertEquals("/context/wicket/reset", full.getPath());
		assertEquals("./other", rendered.relative);
	}

	/**
	 * A full URL in the base URL parameter does not set the protocol, host or port of the URLs
	 * rendered while processing the messages of the connection.
	 */
	@Test
	void fullBaseUrl()
	{
		assertRendersLike("https://example.org:8443/wicket/page?0", "/wicket/page?0");
	}

	/**
	 * Neither does a protocol-relative URL.
	 */
	@Test
	void protocolRelativeBaseUrl()
	{
		assertRendersLike("//example.org:8443/wicket/page?0", "/wicket/page?0");
	}

	/**
	 * Nor does a full URL whose path starts with another authority.
	 */
	@Test
	void authorityInPathOfFullBaseUrl()
	{
		assertRendersLike("https://x//example.org/wicket/page?0", "/example.org/wicket/page?0");
	}

	private void assertRendersLike(String baseUrl, String baseUrlWithoutAuthority)
	{
		Rendered expected = renderInMessage(baseUrlWithoutAuthority);
		Rendered actual = renderInMessage(baseUrl);

		assertEquals("localhost", Url.parse(actual.full).getHost());
		assertEquals(expected.full, actual.full);
		assertEquals(expected.relative, actual.relative);
	}

	private Rendered renderInMessage(String baseUrl)
	{
		Rendered rendered = new Rendered();
		WsPage page = new WsPage(rendered);
		tester.startPage(page);

		MockHttpServletRequest upgrade = new MockHttpServletRequest(tester.getApplication(),
			tester.getHttpSession(), tester.getServletContext());
		upgrade.setScheme("http");
		upgrade.setServerName("localhost");
		upgrade.setServerPort(80);
		upgrade.setHeader(FetchMetadataResourceIsolationPolicy.SEC_FETCH_SITE_HEADER,
			FetchMetadataResourceIsolationPolicy.SAME_ORIGIN);
		upgrade.setParameter("pageId", page.getId());
		upgrade.setParameter(WebRequest.PARAM_AJAX_BASE_URL, baseUrl);

		AbstractWebSocketProcessor processor = new AbstractWebSocketProcessor(upgrade,
			tester.getApplication())
		{
			@Override
			public void onOpen(Object containerConnection)
			{
				onConnect(new NoopConnection(this));
			}
		};
		processor.onOpen(new Object());
		processor.onMessage("render");

		return rendered;
	}

	private static class Rendered implements Serializable
	{
		private static final long serialVersionUID = 1L;

		private String full;

		private String relative;
	}

	public static class WsPage extends WebPage implements IMarkupResourceStreamProvider
	{
		private static final long serialVersionUID = 1L;

		private WsPage(Rendered rendered)
		{
			add(new WebSocketBehavior()
			{
				private static final long serialVersionUID = 1L;

				@Override
				protected void onMessage(WebSocketRequestHandler handler, TextMessage message)
				{
					UrlRenderer renderer = RequestCycle.get().getUrlRenderer();
					rendered.full = renderer.renderFullUrl(Url.parse("reset?token=secret"));
					rendered.relative = renderer.renderRelativeUrl(Url.parse("wicket/other"));
				}
			});
		}

		@Override
		public IResourceStream getMarkupResourceStream(MarkupContainer c, Class<?> cl)
		{
			return new StringResourceStream("<html><body>ws</body></html>");
		}
	}

	private static class NoopConnection extends AbstractWebSocketConnection
	{
		private NoopConnection(AbstractWebSocketProcessor processor)
		{
			super(processor);
		}

		@Override
		public boolean isOpen()
		{
			return true;
		}

		@Override
		public void close(int code, String reason)
		{
		}

		@Override
		public IWebSocketConnection sendMessage(String message)
		{
			return this;
		}

		@Override
		public Future<Void> sendMessageAsync(String message)
		{
			return CompletableFuture.completedFuture(null);
		}

		@Override
		public Future<Void> sendMessageAsync(String message, long timeout)
		{
			return CompletableFuture.completedFuture(null);
		}

		@Override
		public IWebSocketConnection sendMessage(byte[] message, int offset, int length)
		{
			return this;
		}

		@Override
		public Future<Void> sendMessageAsync(byte[] message, int offset, int length)
		{
			return CompletableFuture.completedFuture(null);
		}

		@Override
		public Future<Void> sendMessageAsync(byte[] message, int offset, int length,
			long timeout)
		{
			return CompletableFuture.completedFuture(null);
		}
	}
}
