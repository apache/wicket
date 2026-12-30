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

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.concurrent.Future;

import jakarta.websocket.CloseReason;
import jakarta.websocket.RemoteEndpoint;
import jakarta.websocket.Session;

import org.apache.wicket.protocol.ws.api.AbstractWebSocketConnection;
import org.apache.wicket.protocol.ws.api.AbstractWebSocketProcessor;
import org.apache.wicket.protocol.ws.api.IWebSocketConnection;
import org.apache.wicket.util.lang.Args;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A wrapper around JSR 356's native Session.
 *
 * @since 7.0.0
 */
public class JavaxWebSocketConnection extends AbstractWebSocketConnection
{
	private static final Logger LOG = LoggerFactory.getLogger(JavaxWebSocketConnection.class);

	private static final int MAX_REASON_BYTES = 123;

	private final Session session;

	/**
	 * Constructor.
	 *
	 * @param session
	 *            the WebSocket session
	 */
	public JavaxWebSocketConnection(Session session, AbstractWebSocketProcessor webSocketProcessor)
	{
		super(webSocketProcessor);
		this.session = Args.notNull(session, "session");
	}

	@Override
	public boolean isOpen()
	{
		return session.isOpen();
	}

	/**
	 * {@inheritDoc}
	 * <p>
	 * A code that RFC 6455 does not let an endpoint send - 1004, 1006, 1015, one that is not
	 * assigned between 1000 and 2999, or one outside 1000 to 4999 - is logged and replaced by 1011,
	 * unexpected condition. 1005, which reports a connection that the other side closed without a
	 * code, is replaced by 1000, normal closure. A reason longer than the 123 bytes of UTF-8 that a
	 * close frame has room for is cut to them, between two characters.
	 */
	@Override
	public synchronized void close(int code, String reason)
	{
		if (isOpen())
		{
			try
			{
				CloseCode closeCode = new CloseCode(sendableCode(code));
				session.close(new CloseReason(closeCode, fittingReason(reason)));
			} catch (IOException iox)
			{
				LOG.error("An error occurred while closing WebSocket session", iox);
			}
		}
	}

	private static int sendableCode(int code)
	{
		if ((code >= 1000 && code <= 1003) || (code >= 1007 && code <= 1014) ||
			(code >= 3000 && code <= 4999))
		{
			return code;
		}
		if (code == CloseReason.CloseCodes.NO_STATUS_CODE.getCode())
		{
			return CloseReason.CloseCodes.NORMAL_CLOSURE.getCode();
		}
		int replacement = CloseReason.CloseCodes.UNEXPECTED_CONDITION.getCode();
		LOG.warn("The close code {} may not be sent, closing the WebSocket connection with {}",
			code, replacement);
		return replacement;
	}

	private static String fittingReason(String reason)
	{
		if (reason == null)
		{
			return null;
		}
		int bytes = 0;
		int end = 0;
		while (end < reason.length())
		{
			int codePoint = reason.codePointAt(end);
			bytes += codePoint < 0x80 ? 1 : codePoint < 0x800 ? 2 : codePoint < 0x10000 ? 3 : 4;
			if (bytes > MAX_REASON_BYTES)
			{
				break;
			}
			end += Character.charCount(codePoint);
		}
		return reason.substring(0, end);
	}

	@Override
	public synchronized IWebSocketConnection sendMessage(String message) throws IOException
	{
		checkClosed();

		session.getBasicRemote().sendText(message);
		return this;
	}

    @Override
    public Future<Void> sendMessageAsync(String message)
    {
        checkClosed();

        return session.getAsyncRemote().sendText(message);
    }

    @Override
    public Future<Void> sendMessageAsync(String message, long timeOut)
    {
        checkClosed();

        RemoteEndpoint.Async remoteEndpoint  = session.getAsyncRemote();
        remoteEndpoint.setSendTimeout(timeOut);
        return remoteEndpoint.sendText(message);
    }

    @Override
	public synchronized IWebSocketConnection sendMessage(byte[] message, int offset, int length)
		throws IOException
	{
		checkClosed();

		ByteBuffer buf = ByteBuffer.wrap(message, offset, length);
		session.getBasicRemote().sendBinary(buf);
		return this;
	}

    @Override
    public Future<Void> sendMessageAsync(byte[] message, int offset, int length)
    {
        checkClosed();

        ByteBuffer buf = ByteBuffer.wrap(message, offset, length);
        return session.getAsyncRemote().sendBinary(buf);
    }

    @Override

    public Future<Void> sendMessageAsync(byte[] message, int offset, int length, long timeOut)
    {
        checkClosed();

        RemoteEndpoint.Async remoteEndpoint  = session.getAsyncRemote();
        remoteEndpoint.setSendTimeout(timeOut);
        ByteBuffer buf = ByteBuffer.wrap(message, offset, length);
        return remoteEndpoint.sendBinary(buf);
    }

    private void checkClosed()
	{
		if (!isOpen())
		{
			throw new IllegalStateException("The connection is closed.");
		}
	}

	private static class CloseCode implements CloseReason.CloseCode
	{
		private final int code;

		private CloseCode(int code)
		{
			this.code = code;
		}

		@Override
		public int getCode()
		{
			return code;
		}
	}
}
