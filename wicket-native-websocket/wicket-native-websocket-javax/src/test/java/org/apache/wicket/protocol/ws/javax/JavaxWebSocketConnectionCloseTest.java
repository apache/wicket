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
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;

import jakarta.websocket.CloseReason;
import jakarta.websocket.Session;

import org.apache.wicket.protocol.ws.api.AbstractWebSocketProcessor;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Tests that {@link JavaxWebSocketConnection#close(int, String)} sends a close frame that RFC 6455
 * allows.
 */
class JavaxWebSocketConnectionCloseTest
{
	@Test
	void codesThatMayBeSentAreKept() throws Exception
	{
		for (int code : new int[] { 1000, 1003, 1007, 1008, 1011, 1014, 3000, 4999 })
		{
			assertEquals(code, close(code, "reason").getCloseCode().getCode());
		}
	}

	@Test
	void codesThatMayNotBeSentAreReplacedByUnexpectedCondition() throws Exception
	{
		for (int code : new int[] { -1, 0, 999, 1004, 1006, 1015, 1016, 2999, 5000, 65535 })
		{
			CloseReason closeReason = close(code, "reason");

			assertEquals(1011, closeReason.getCloseCode().getCode());
			assertEquals("reason", closeReason.getReasonPhrase());
		}
	}

	@Test
	void codeOfAConnectionClosedWithoutOneIsReplacedByNormalClosure() throws Exception
	{
		assertEquals(1000, close(1005, null).getCloseCode().getCode());
	}

	@Test
	void reasonThatFitsIsKept() throws Exception
	{
		String reason = "r".repeat(123);

		assertEquals(reason, close(1008, reason).getReasonPhrase());
	}

	@Test
	void longReasonIsCutToTheBytesOfACloseFrame() throws Exception
	{
		assertEquals("r".repeat(123), close(1008, "r".repeat(124)).getReasonPhrase());
	}

	@Test
	void longReasonIsCutBetweenTwoCharacters() throws Exception
	{
		String twoBytes = close(1008, "\u00e9".repeat(62)).getReasonPhrase();
		assertEquals("\u00e9".repeat(61), twoBytes);

		String fourBytes = close(1008, "r" + "\ud83d\ude00".repeat(31)).getReasonPhrase();
		assertEquals("r" + "\ud83d\ude00".repeat(30), fourBytes);
		assertEquals(121, fourBytes.getBytes(StandardCharsets.UTF_8).length);
	}

	private static CloseReason close(int code, String reason) throws Exception
	{
		Session session = mock(Session.class);
		when(session.isOpen()).thenReturn(true);
		JavaxWebSocketConnection connection = new JavaxWebSocketConnection(session,
			mock(AbstractWebSocketProcessor.class, RETURNS_DEEP_STUBS));

		connection.close(code, reason);

		ArgumentCaptor<CloseReason> closeReason = ArgumentCaptor.forClass(CloseReason.class);
		verify(session).close(closeReason.capture());
		return closeReason.getValue();
	}
}
