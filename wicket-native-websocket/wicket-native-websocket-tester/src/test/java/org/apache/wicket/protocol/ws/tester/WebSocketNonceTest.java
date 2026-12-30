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
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.wicket.MarkupContainer;
import org.apache.wicket.markup.IMarkupResourceStreamProvider;
import org.apache.wicket.markup.head.CssHeaderItem;
import org.apache.wicket.markup.head.IHeaderResponse;
import org.apache.wicket.markup.html.WebMarkupContainer;
import org.apache.wicket.markup.html.WebPage;
import org.apache.wicket.mock.MockApplication;
import org.apache.wicket.protocol.http.BufferedWebResponse;
import org.apache.wicket.protocol.http.WebApplication;
import org.apache.wicket.protocol.http.mock.MockHttpServletRequest;
import org.apache.wicket.protocol.ws.api.WebSocketBehavior;
import org.apache.wicket.protocol.ws.api.WebSocketRequestHandler;
import org.apache.wicket.protocol.ws.api.WebSocketResource;
import org.apache.wicket.protocol.ws.api.message.IWebSocketPushMessage;
import org.apache.wicket.protocol.ws.api.message.TextMessage;
import org.apache.wicket.protocol.ws.api.registry.PageIdKey;
import org.apache.wicket.request.Url;
import org.apache.wicket.request.http.WebRequest;
import org.apache.wicket.util.resource.IResourceStream;
import org.apache.wicket.util.resource.StringResourceStream;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.Test;

/**
 * Tests the Content Security Policy nonce of an update that is sent over a WebSocket.
 */
class WebSocketNonceTest extends WicketTestCase
{
	private static final Pattern NONCE = Pattern.compile("nonce[-=]\"?([^\"']+)");

	private final List<String> updates = new ArrayList<>();

	private final List<String> bufferedPages = new ArrayList<>();

	@Override
	protected WebApplication newApplication()
	{
		return new MockApplication()
		{
			@Override
			protected void init()
			{
				super.init();
				getPageCspSettings().blocking().strict();
				getWicketFilter().setFilterPath("");
				getSharedResources().add("scripts", new ScriptResource());
			}

			@Override
			public void storeBufferedResponse(String sessionId, Url url,
				BufferedWebResponse response)
			{
				bufferedPages.add(response.getText().toString());
				super.storeBufferedResponse(sessionId, url, response);
			}
		};
	}

	private static Set<String> nonces(String text)
	{
		return NONCE.matcher(text).results().map(r -> r.group(1)).collect(Collectors.toSet());
	}

	private String documentNonce()
	{
		Set<String> nonces = nonces(
			tester.getLastResponse().getHeader("Content-Security-Policy"));
		assertEquals(1, nonces.size());
		assertEquals(nonces, nonces(tester.getLastResponseAsString()));
		return nonces.iterator().next();
	}

	private WebSocketTester connect(WebPage page)
	{
		return new WebSocketTester(tester, page)
		{
			@Override
			protected void onOutMessage(String message)
			{
				updates.add(message);
			}
		};
	}

	private void assertUpdateHasNonce(String nonce)
	{
		assertEquals(1, updates.size());
		assertEquals(Set.of(nonce), nonces(updates.remove(0)));
	}

	private String renderAgain(WebPage page, String previousNonce)
	{
		tester.startPage(page);
		String nonce = documentNonce();
		assertNotEquals(previousNonce, nonce);
		return nonce;
	}

	@Test
	void replyHasTheNonceOfTheDocumentThatOpenedTheConnection()
	{
		UpdatedPage page = tester.startPage(UpdatedPage.class);
		String nonce = documentNonce();
		WebSocketTester connection = connect(page);

		connection.sendMessage("update");
		assertUpdateHasNonce(nonce);

		renderAgain(page, nonce);
		connection.sendMessage("update");
		assertUpdateHasNonce(nonce);
		connection.destroy();
	}

	@Test
	void pushHasTheNonceOfTheDocumentThatOpenedTheConnection()
	{
		UpdatedPage page = tester.startPage(UpdatedPage.class);
		String nonce = documentNonce();
		WebSocketTester connection = connect(page);

		renderAgain(page, nonce);
		connection.broadcast(tester.getApplication(), tester.getHttpSession().getId(),
			new PageIdKey(page.getPageId(), page.getClass().getName()), new PushMessage());
		assertUpdateHasNonce(nonce);
		connection.destroy();
	}

	@Test
	void eachOfTwoDocumentsGetsItsOwnNonce()
	{
		UpdatedPage page = tester.startPage(UpdatedPage.class);
		String first = documentNonce();
		WebSocketTester firstConnection = connect(page);
		String second = renderAgain(page, first);
		WebSocketTester secondConnection = connect(page);

		firstConnection.sendMessage("update");
		assertUpdateHasNonce(first);
		secondConnection.sendMessage("update");
		assertUpdateHasNonce(second);
		firstConnection.destroy();
		secondConnection.destroy();
	}

	/** The first tab opens its connection again after the second one rendered the page. */
	@Test
	void aConnectionThatIsOpenedAgainHasTheNonceOfItsDocument()
	{
		UpdatedPage page = tester.startPage(UpdatedPage.class);
		String first = documentNonce();
		renderAgain(page, first);

		Processor connection = connect("pageId", page.getId(), first);
		connection.onMessage("update");
		assertUpdateHasNonce(first);
		connection.onClose(1000, "");
	}

	@Test
	void theScriptOfAResourceHasTheNonceOfTheDocument()
	{
		tester.startPage(UpdatedPage.class);
		String nonce = documentNonce();

		Processor connection = connect("resourceName", "scripts", nonce);
		connection.onMessage("script");
		assertUpdateHasNonce(nonce);
		connection.onClose(1000, "");
	}

	@Test
	void aNonceWithOtherCharactersIsIgnored()
	{
		Processor connection = connect("resourceName", "scripts", "a\"><script>");
		connection.onMessage("script");
		assertEquals(1, updates.size());
		assertFalse(updates.get(0).contains("a\"><script>"), updates.get(0));
		connection.onClose(1000, "");
	}

	private Processor connect(String parameter, String value, String nonce)
	{
		MockHttpServletRequest request = new MockHttpServletRequest(tester.getApplication(),
			tester.getHttpSession(), null);
		request.addParameter(parameter, value);
		request.addParameter("wicket-nonce", nonce);
		request.addParameter(WebRequest.PARAM_AJAX_BASE_URL, ".");
		request.setHeader("Sec-Fetch-Site", "same-origin");
		Processor processor = new Processor(request, tester.getApplication());
		processor.onOpen(null);
		return processor;
	}

	/** The page is rendered into a buffer while the message is processed. */
	@Test
	void pageRenderedByAMessageHasItsOwnNonce()
	{
		UpdatedPage page = tester.startPage(UpdatedPage.class);
		String nonce = documentNonce();
		WebSocketTester connection = connect(page);

		bufferedPages.clear();
		connection.sendMessage("page");
		assertEquals(1, bufferedPages.size());
		Set<String> nonces = nonces(bufferedPages.get(0));
		assertEquals(1, nonces.size());
		assertNotEquals(Set.of(nonce), nonces);
		connection.destroy();
	}

	private class Processor extends TestWebSocketProcessor
	{
		private Processor(HttpServletRequest request, WebApplication application)
		{
			super(request, application);
		}

		@Override
		protected void onOutMessage(String message)
		{
			updates.add(message);
		}

		@Override
		protected void onOutMessage(byte[] message, int offset, int length)
		{
		}
	}

	private static class ScriptResource extends WebSocketResource
	{
		private static final long serialVersionUID = 1L;

		@Override
		protected void onMessage(WebSocketRequestHandler handler, TextMessage message)
		{
			handler.appendJavaScript("window.ran = true;");
		}
	}

	private static class PushMessage implements IWebSocketPushMessage
	{
	}

	public static class UpdatedPage extends WebPage implements IMarkupResourceStreamProvider
	{
		private static final long serialVersionUID = 1L;

		public UpdatedPage()
		{
			WebMarkupContainer styled = new WebMarkupContainer("styled")
			{
				private static final long serialVersionUID = 1L;

				@Override
				public void renderHead(IHeaderResponse response)
				{
					response.render(CssHeaderItem.forCSS(".styled { color: red }", "styled"));
				}
			};
			add(styled.setOutputMarkupId(true));
			add(new WebSocketBehavior()
			{
				private static final long serialVersionUID = 1L;

				@Override
				protected void onMessage(WebSocketRequestHandler handler, TextMessage message)
				{
					if ("page".equals(message.getText()))
					{
						setResponsePage(new UpdatedPage());
					}
					else
					{
						handler.add(styled);
					}
				}

				@Override
				protected void onPush(WebSocketRequestHandler handler,
					IWebSocketPushMessage message)
				{
					handler.add(styled);
				}
			});
		}

		@Override
		public IResourceStream getMarkupResourceStream(MarkupContainer container,
			Class<?> containerClass)
		{
			return new StringResourceStream(
				"<html><head></head><body><p wicket:id=\"styled\"></p></body></html>");
		}
	}
}
