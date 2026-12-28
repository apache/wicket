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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.Test;

/**
 * Tests that the url of a {@link WebSocketRequest} is that of the endpoint, wherever the Wicket
 * filter is mapped to.
 */
class WebSocketRequestTest
{
	@Test
	void urlWithTheFilterMappedToTheRoot()
	{
		assertEquals("wicket/websocket?pageId=1", url("/context", "/context/wicket/websocket", ""));
	}

	@Test
	void urlWithTheFilterMappedToAPath()
	{
		assertEquals("wicket/websocket?pageId=1",
			url("/context", "/context/wicket/websocket", "app/"));
		assertEquals("wicket/websocket?pageId=1", url("", "/wicket/websocket", "app"));
	}

	@Test
	void urlOfAnEndpointBelowTheFilter()
	{
		assertEquals("wicket/websocket?pageId=1",
			url("/context", "/context/app/wicket/websocket", "app/"));
	}

	private static String url(String contextPath, String requestUri, String filterPrefix)
	{
		HttpServletRequest request = mock(HttpServletRequest.class);
		when(request.getContextPath()).thenReturn(contextPath);
		when(request.getRequestURI()).thenReturn(requestUri);
		when(request.getQueryString()).thenReturn("pageId=1");
		return new WebSocketRequest(request, filterPrefix).getUrl().toString();
	}
}
