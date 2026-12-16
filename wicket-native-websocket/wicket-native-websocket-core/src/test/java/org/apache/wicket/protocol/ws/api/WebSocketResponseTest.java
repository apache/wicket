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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.StringReader;

import javax.xml.parsers.DocumentBuilderFactory;

import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;
import org.xml.sax.InputSource;

/**
 * Tests for {@link WebSocketResponse}
 */
class WebSocketResponseTest
{
	/**
	 * A redirect is sent as an &lt;ajax-response&gt; holding the url.
	 *
	 * @throws Exception
	 */
	@Test
	void sendRedirect() throws Exception
	{
		IWebSocketConnection connection = mock(IWebSocketConnection.class);
		when(connection.isOpen()).thenReturn(true);

		WebSocketResponse response = new WebSocketResponse(connection);
		response.sendRedirect("./relative/path?q=a");
		response.close();

		assertTrue(response.isRedirect());
		verify(connection).sendMessage(
			"<ajax-response><redirect><![CDATA[./relative/path?q=a]]></redirect></ajax-response>");
	}

	/**
	 * A CDATA end delimiter in the url is split across two CDATA sections, so the
	 * &lt;ajax-response&gt; keeps a single &lt;redirect&gt; holding the url.
	 *
	 * @throws Exception
	 */
	@Test
	void sendRedirectWithCdataEndInUrl() throws Exception
	{
		final String url = "./relative/path?q=a]]></redirect><evaluate/><redirect><![CDATA[b";

		IWebSocketConnection connection = mock(IWebSocketConnection.class);
		when(connection.isOpen()).thenReturn(true);

		WebSocketResponse response = new WebSocketResponse(connection);
		response.sendRedirect(url);
		response.close();

		String message = "<ajax-response><redirect><![CDATA[./relative/path?q=a]]]]><![CDATA[></redirect>" +
			"<evaluate/><redirect><![CDATA[b]]></redirect></ajax-response>";
		verify(connection).sendMessage(message);

		Element root = DocumentBuilderFactory.newInstance()
			.newDocumentBuilder()
			.parse(new InputSource(new StringReader(message)))
			.getDocumentElement();
		assertEquals(1, root.getChildNodes().getLength());
		assertEquals("redirect", root.getFirstChild().getNodeName());
		assertEquals(url, root.getFirstChild().getTextContent());
	}
}
