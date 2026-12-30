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
import java.util.ArrayDeque;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;

import jakarta.websocket.CloseReason;
import jakarta.websocket.RemoteEndpoint;
import jakarta.websocket.SendHandler;
import jakarta.websocket.Session;

import org.apache.wicket.protocol.ws.api.AbstractWebSocketConnection;
import org.apache.wicket.protocol.ws.api.AbstractWebSocketProcessor;
import org.apache.wicket.protocol.ws.api.IWebSocketConnection;
import org.apache.wicket.util.lang.Args;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A wrapper around JSR 356's native Session.
 * <p>
 * Messages are sent one at a time, in the order they were given: an asynchronous send waits in a
 * queue until the sends before it have completed, and a blocking send waits for them before it
 * starts.
 *
 * @since 7.0.0
 */
public class JavaxWebSocketConnection extends AbstractWebSocketConnection
{
	private static final Logger LOG = LoggerFactory.getLogger(JavaxWebSocketConnection.class);

	private static final int MAX_REASON_BYTES = 123;

	private final Session session;

	private final Queue<Send> sends = new ArrayDeque<>();

	private Long containerSendTimeout;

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
	public IWebSocketConnection sendMessage(String message) throws IOException
	{
		checkClosed();

		Send turn = awaitTurn();
		try
		{
			session.getBasicRemote().sendText(message);
		}
		finally
		{
			turn.end();
		}
		return this;
	}

	@Override
	public Future<Void> sendMessageAsync(String message)
	{
		return sendMessageAsync(message, -1);
	}

	@Override
	public Future<Void> sendMessageAsync(String message, long timeout)
	{
		return sendAsync(timeout, (remote, handler) -> remote.sendText(message, handler));
	}

	@Override
	public IWebSocketConnection sendMessage(byte[] message, int offset, int length)
		throws IOException
	{
		checkClosed();

		ByteBuffer buf = ByteBuffer.wrap(message, offset, length);
		Send turn = awaitTurn();
		try
		{
			session.getBasicRemote().sendBinary(buf);
		}
		finally
		{
			turn.end();
		}
		return this;
	}

	@Override
	public Future<Void> sendMessageAsync(byte[] message, int offset, int length)
	{
		return sendMessageAsync(message, offset, length, -1);
	}

	@Override
	public Future<Void> sendMessageAsync(byte[] message, int offset, int length, long timeout)
	{
		ByteBuffer buf = ByteBuffer.wrap(message, offset, length);
		return sendAsync(timeout, (remote, handler) -> remote.sendBinary(buf, handler));
	}

	private Future<Void> sendAsync(long timeout,
		BiConsumer<RemoteEndpoint.Async, SendHandler> sender)
	{
		checkClosed();

		AsyncSend send = new AsyncSend(timeout, sender);
		enqueue(send);
		return send.future;
	}

	private Send awaitTurn()
	{
		Turn turn = new Turn();
		enqueue(turn);
		turn.started.join();
		return turn;
	}

	private void enqueue(Send send)
	{
		boolean idle;
		synchronized (sends)
		{
			idle = sends.isEmpty();
			sends.add(send);
		}
		if (idle)
		{
			startFrom(send);
		}
	}

	private void startFrom(Send send)
	{
		while (send != null && send.start())
		{
			send = next();
		}
	}

	private Send next()
	{
		synchronized (sends)
		{
			sends.remove();
			return sends.peek();
		}
	}

	private void checkClosed()
	{
		if (!isOpen())
		{
			throw new IllegalStateException("The connection is closed.");
		}
	}

	private abstract class Send
	{
		private final AtomicBoolean handedOver = new AtomicBoolean();

		/**
		 * @return {@code true} when the send has already ended, so that the caller starts the next
		 */
		final boolean start()
		{
			begin();
			// whichever of start and end comes second starts the next send, so none recurses
			return handedOver.compareAndSet(false, true) == false;
		}

		final void end()
		{
			if (handedOver.compareAndSet(false, true) == false)
			{
				startFrom(next());
			}
		}

		protected abstract void begin();
	}

	private class Turn extends Send
	{
		private final CompletableFuture<Void> started = new CompletableFuture<>();

		@Override
		protected void begin()
		{
			started.complete(null);
		}
	}

	private class AsyncSend extends Send
	{
		private final CompletableFuture<Void> future = new CompletableFuture<>();

		private final long timeout;

		private final BiConsumer<RemoteEndpoint.Async, SendHandler> sender;

		private AsyncSend(long timeout, BiConsumer<RemoteEndpoint.Async, SendHandler> sender)
		{
			this.timeout = timeout;
			this.sender = sender;
		}

		@Override
		protected void begin()
		{
			try
			{
				RemoteEndpoint.Async remote = session.getAsyncRemote();
				if (containerSendTimeout == null)
				{
					containerSendTimeout = remote.getSendTimeout();
				}
				remote.setSendTimeout(timeout >= 0 ? timeout : containerSendTimeout);
				sender.accept(remote, result -> ended(result.getException()));
			}
			catch (RuntimeException e)
			{
				ended(e);
			}
		}

		private void ended(Throwable failure)
		{
			end();
			if (failure == null)
			{
				future.complete(null);
			}
			else
			{
				LOG.error("An error occurred while sending a message to the WebSocket client",
					failure);
				future.completeExceptionally(failure);
			}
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
