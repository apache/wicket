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
package org.apache.wicket.protocol.ws;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.util.List;
import java.util.Locale;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.wicket.ThreadContext;
import org.apache.wicket.mock.MockWebResponse;
import org.apache.wicket.protocol.http.mock.MockHttpServletRequest;
import org.apache.wicket.protocol.http.mock.MockHttpServletResponse;
import org.apache.wicket.protocol.http.mock.MockHttpSession;
import org.apache.wicket.protocol.http.servlet.ServletWebRequest;
import org.apache.wicket.request.cycle.IRequestCycleListener;
import org.apache.wicket.request.cycle.RequestCycle;
import org.apache.wicket.request.http.WebResponse;
import org.apache.wicket.util.tester.WicketTester;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

/**
 * Tests how {@link AbstractUpgradeFilter} answers a WebSocket handshake that reaches it.
 */
class AbstractUpgradeFilterTest
{
	private MockHttpServletRequest request;

	private CommittingResponse response;

	private FilterChain chain;

	private RequestCycle requestCycle;

	@BeforeEach
	void before()
	{
		request = new MockHttpServletRequest(null, new MockHttpSession(null), null, Locale.ROOT);
		request.addHeader("Upgrade", "websocket");
		request.addHeader("Connection", "keep-alive, Upgrade");
		request.addHeader("Sec-WebSocket-Version", "13");
		request.addHeader("Sec-WebSocket-Key", "dGhlIHNhbXBsZSBub25jZQ==");
		response = new CommittingResponse();
		chain = mock(FilterChain.class);
		requestCycle = mock(RequestCycle.class);
	}

	@AfterEach
	void after()
	{
		ThreadContext.detach();
	}

	@Test
	void handshakeWicketDoesNotHandleIsPassedOnAfterItsRequestCycle() throws Exception
	{
		boolean processed = process(new AbstractUpgradeFilter());

		assertFalse(processed);
		InOrder inOrder = inOrder(requestCycle, chain);
		inOrder.verify(requestCycle).processRequest();
		inOrder.verify(requestCycle).detach();
		inOrder.verify(chain).doFilter(request, response);
	}

	@Test
	void handshakeWicketHandlesIsNotPassedOn() throws Exception
	{
		when(requestCycle.processRequest()).thenReturn(true);

		boolean processed = process(new AbstractUpgradeFilter());

		assertTrue(processed);
		verify(chain, never()).doFilter(any(ServletRequest.class), any(ServletResponse.class));
	}

	@Test
	void requestCycleListenersRunBeforeAHandshakeIsPassedOn() throws Exception
	{
		WicketTester tester = new WicketTester();
		try
		{
			IRequestCycleListener listener = mock(IRequestCycleListener.class);
			tester.getApplication().getRequestCycleListeners().add(listener);
			request.setURL("own/endpoint");
			requestCycle = tester.getApplication()
				.createRequestCycle(new ServletWebRequest(request, ""), new MockWebResponse());

			boolean processed = process(new AbstractUpgradeFilter());

			assertFalse(processed);
			InOrder inOrder = inOrder(listener, chain);
			inOrder.verify(listener).onBeginRequest(requestCycle);
			inOrder.verify(chain).doFilter(request, response);
		}
		finally
		{
			tester.destroy();
		}
	}

	@Test
	void handshakeASubclassUpgradesIsNotPassedOn() throws Exception
	{
		AbstractUpgradeFilter filter = new AbstractUpgradeFilter()
		{
			@Override
			protected boolean acceptWebSocket(HttpServletRequest req, HttpServletResponse resp)
				throws ServletException, IOException
			{
				boolean accepted = super.acceptWebSocket(req, resp);
				resp.setStatus(HttpServletResponse.SC_SWITCHING_PROTOCOLS);
				return accepted;
			}
		};

		boolean processed = process(filter);

		assertTrue(processed);
		verify(chain, never()).doFilter(any(ServletRequest.class), any(ServletResponse.class));
		verify(requestCycle, never()).processRequest();
	}

	@Test
	void unsupportedVersionIsAnsweredWithTheSupportedOne() throws Exception
	{
		request.setHeader("Sec-WebSocket-Version", "8");

		boolean processed = process(new AbstractUpgradeFilter());

		assertTrue(processed);
		assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
		assertEquals("13", response.getHeader("Sec-WebSocket-Version"));
		verify(chain, never()).doFilter(any(ServletRequest.class), any(ServletResponse.class));
		verify(requestCycle, never()).processRequest();
	}

	@Test
	void subProtocolIsSelectedFromTheOnesTheClientOffers() throws Exception
	{
		request.addHeader("Sec-WebSocket-Protocol", "chat, superchat");
		AbstractUpgradeFilter filter = new SelectingFilter()
		{
			@Override
			protected boolean acceptWebSocket(HttpServletRequest req, HttpServletResponse resp)
				throws ServletException, IOException
			{
				boolean accepted = super.acceptWebSocket(req, resp);
				resp.setStatus(HttpServletResponse.SC_SWITCHING_PROTOCOLS);
				return accepted;
			}
		};

		process(filter);

		assertEquals("superchat", response.getHeader("Sec-WebSocket-Protocol"));
	}

	@Test
	void subProtocolIsNotSelectedForAnotherEndpoint() throws Exception
	{
		request.addHeader("Sec-WebSocket-Protocol", "chat, superchat");

		process(new SelectingFilter());

		verify(chain).doFilter(request, response);
		assertNull(response.getHeader("Sec-WebSocket-Protocol"));
	}

	private static class SelectingFilter extends AbstractUpgradeFilter
	{
		@Override
		protected String selectSubProtocol(List<String> subProtocols)
		{
			return subProtocols.get(1);
		}
	}

	private boolean process(AbstractUpgradeFilter filter) throws IOException, ServletException
	{
		return filter.processRequestCycle(requestCycle, mock(WebResponse.class), request,
			response, chain);
	}

	/**
	 * Like a container, counts the response as committed once an error is sent, and ignores
	 * headers set after that.
	 */
	private static class CommittingResponse extends MockHttpServletResponse
	{
		private boolean committed;

		private CommittingResponse()
		{
			super(null);
		}

		@Override
		public void sendError(int code) throws IOException
		{
			super.sendError(code);
			committed = true;
		}

		@Override
		public boolean isCommitted()
		{
			return committed;
		}

		@Override
		public void setHeader(String name, String value)
		{
			if (!committed)
			{
				super.setHeader(name, value);
			}
		}
	}
}
