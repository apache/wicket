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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import jakarta.websocket.CloseReason;
import jakarta.websocket.RemoteEndpoint;
import jakarta.websocket.SendHandler;
import jakarta.websocket.SendResult;
import jakarta.websocket.Session;

import org.apache.wicket.protocol.ws.api.AbstractWebSocketProcessor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Tests how {@link JavaxWebSocketConnection} sends messages over a remote endpoint that, like
 * Tomcat's, refuses to start a message while another one is being sent.
 */
class JavaxWebSocketConnectionTest
{
	private static final long CONTAINER_SEND_TIMEOUT = 4321;

	private Session session;

	private Remote remote;

	private JavaxWebSocketConnection connection;

	@BeforeEach
	void before() throws IOException
	{
		session = mock(Session.class, withSettings().stubOnly());
		remote = new Remote();
		when(session.isOpen()).thenAnswer(invocation -> remote.closed.isDone() == false);
		when(session.getAsyncRemote()).thenReturn(remote.async);
		when(session.getBasicRemote()).thenReturn(remote.basic);
		doAnswer(invocation -> {
			remote.close();
			return null;
		}).when(session).close(any(CloseReason.class));

		connection = connection(Duration.ofSeconds(10));
	}

	private JavaxWebSocketConnection connection(Duration maxWait)
	{
		return new JavaxWebSocketConnection(session,
			mock(AbstractWebSocketProcessor.class, RETURNS_DEEP_STUBS), maxWait);
	}

	@Test
	void asynchronousSendsAreMadeOneAfterTheOther() throws Exception
	{
		Future<Void> first = connection.sendMessageAsync("first");
		Future<Void> second = connection.sendMessageAsync("second", 1000);
		Future<Void> third = connection.sendMessageAsync(bytes("third"), 0, 5);

		assertEquals(List.of("first"), remote.sent());
		remote.complete(null);
		assertEquals(List.of("first", "second"), remote.sent());
		remote.complete(null);
		remote.complete(null);

		assertEquals(List.of("first", "second", "third"), remote.sent());
		first.get(0, TimeUnit.SECONDS);
		second.get(0, TimeUnit.SECONDS);
		third.get(0, TimeUnit.SECONDS);
	}

	@Test
	void blockingSendWaitsForTheAsynchronousSendBeforeIt() throws Exception
	{
		connection.sendMessageAsync("first");

		CompletableFuture<Void> blocking = new CompletableFuture<>();
		sendBlocking("second", blocking);
		assertEquals(List.of("first"), remote.sent());

		remote.complete(null);

		blocking.get(10, TimeUnit.SECONDS);
		assertEquals(List.of("first", "second"), remote.sent());
	}

	@Test
	void blockingSendFailsWhenTheSendBeforeItTakesTooLong() throws Exception
	{
		connection = connection(Duration.ofMillis(50));
		connection.sendMessageAsync("first");

		assertThrows(IOException.class, () -> connection.sendMessage("second"));

		connection.sendMessageAsync("third");
		remote.complete(null);
		assertEquals(List.of("first", "third"), remote.sent());
	}

	@Test
	void blockingSendCanBeInterruptedWhileItWaits() throws Exception
	{
		connection.sendMessageAsync("first");
		CompletableFuture<Void> blocking = new CompletableFuture<>();
		Thread thread = sendBlocking("second", blocking);

		thread.interrupt();

		assertInstanceOf(InterruptedIOException.class, failure(blocking));
		connection.sendMessageAsync("third");
		remote.complete(null);
		assertEquals(List.of("first", "third"), remote.sent());
	}

	/** Tomcat does not report the end of a long text when it is closed between two parts of it. */
	@Test
	void sendsEndWhenTheConnectionIsClosedDuringASend() throws Exception
	{
		Future<Void> first = connection.sendMessageAsync("first");
		CompletableFuture<Void> blocking = new CompletableFuture<>();
		sendBlocking("second", blocking);
		Future<Void> third = connection.sendMessageAsync("third");

		connection.closed();
		remote.close();

		assertInstanceOf(IOException.class, failure(first));
		assertInstanceOf(IOException.class, failure(blocking));
		assertInstanceOf(IOException.class, failure(third));
		assertEquals(List.of("first"), remote.sent());

		remote.complete(new IOException("reported after all"));
		assertInstanceOf(IOException.class, failure(first));
	}

	@Test
	void closesAfterTheMessagesThatWereSentBeforeIt() throws Exception
	{
		connection.sendMessageAsync("first");
		connection.sendMessageAsync("goodbye");

		connection.close(1000, "done");

		assertFalse(connection.isOpen());
		assertThrows(IllegalStateException.class, () -> connection.sendMessageAsync("late"));
		assertFalse(remote.closed.isDone());
		remote.complete(null);
		assertFalse(remote.closed.isDone());
		remote.complete(null);
		remote.closed.get(10, TimeUnit.SECONDS);
		assertEquals(List.of("first", "goodbye"), remote.sent());
	}

	@Test
	void closesWhenAMessageTakesTooLong() throws Exception
	{
		connection = connection(Duration.ofMillis(50));
		connection.sendMessageAsync("first");

		connection.close(1000, "done");

		remote.closed.get(10, TimeUnit.SECONDS);
	}

	@Test
	void closesImmediatelyWhenNothingIsBeingSent()
	{
		connection.close(1000, "done");

		assertTrue(remote.closed.isDone());
	}

	private Thread sendBlocking(String message, CompletableFuture<Void> result)
	{
		Thread thread = new Thread(() -> {
			try
			{
				connection.sendMessage(bytes(message), 0, message.length());
				result.complete(null);
			}
			catch (Throwable t)
			{
				result.completeExceptionally(t);
			}
		});
		thread.start();
		while (thread.getState() != Thread.State.TIMED_WAITING &&
			thread.getState() != Thread.State.TERMINATED)
		{
			Thread.onSpinWait();
		}
		return thread;
	}

	private static Throwable failure(Future<Void> future)
	{
		return assertThrows(ExecutionException.class, () -> future.get(10, TimeUnit.SECONDS))
			.getCause();
	}

	@Test
	void blockingSendFromTheCompletionOfAnAsynchronousSend() throws Exception
	{
		CompletableFuture<Void> first = (CompletableFuture<Void>)connection
			.sendMessageAsync("first");
		CompletableFuture<Void> blocking = first.thenRun(() -> {
			try
			{
				connection.sendMessage(bytes("second"), 0, 6);
			}
			catch (IOException e)
			{
				throw new UncheckedIOException(e);
			}
		});

		Thread thread = new Thread(() -> remote.complete(null));
		thread.setDaemon(true);
		thread.start();
		thread.join(10_000);

		assertEquals(Thread.State.TERMINATED, thread.getState());
		blocking.get(0, TimeUnit.SECONDS);
		assertEquals(List.of("first", "second"), remote.sent());
	}

	@Test
	void failedSendFailsItsFutureAndTheNextSendIsMade() throws Exception
	{
		Future<Void> first = connection.sendMessageAsync("first");
		Future<Void> second = connection.sendMessageAsync("second");

		IOException failure = new IOException("Broken pipe");
		remote.complete(failure);

		ExecutionException thrown = assertThrows(ExecutionException.class,
			() -> first.get(0, TimeUnit.SECONDS));
		assertSame(failure, thrown.getCause());
		assertEquals(List.of("first", "second"), remote.sent());
		remote.complete(null);
		second.get(0, TimeUnit.SECONDS);
	}

	@Test
	void timeoutIsSetForTheSendItIsGivenToOnly()
	{
		remote.completeInline = true;

		connection.sendMessageAsync("default");
		connection.sendMessageAsync("timed", 1000);
		connection.sendMessageAsync("negative", -1);
		connection.sendMessageAsync("none", 0);
		connection.sendMessageAsync(bytes("default"), 0, 7);

		assertEquals(List.of(CONTAINER_SEND_TIMEOUT, 1000L, CONTAINER_SEND_TIMEOUT, 0L,
			CONTAINER_SEND_TIMEOUT), remote.timeouts());
	}

	@Test
	void sendsThatCompleteBeforeTheyReturnDoNotNest()
	{
		connection.sendMessageAsync("first");
		List<Future<Void>> queued = new ArrayList<>();
		for (int i = 0; i < 100_000; i++)
		{
			queued.add(connection.sendMessageAsync("queued"));
		}

		remote.completeInline = true;
		remote.complete(null);

		assertEquals(100_001, remote.sent().size());
		assertTrue(queued.stream().allMatch(Future::isDone));
	}

	private static byte[] bytes(String text)
	{
		return text.getBytes(StandardCharsets.UTF_8);
	}

	private class Remote
	{
		private final List<String> sent = new ArrayList<>();

		private final List<Long> timeouts = new ArrayList<>();

		private Consumer<Throwable> inFlight;

		private volatile boolean completeInline;

		private long sendTimeout = CONTAINER_SEND_TIMEOUT;

		private final RemoteEndpoint.Async async = new Async();

		private final RemoteEndpoint.Basic basic = new Basic();

		private final CompletableFuture<Void> closed = new CompletableFuture<>();

		private void close()
		{
			closed.complete(null);
		}

		private synchronized List<String> sent()
		{
			return new ArrayList<>(sent);
		}

		private synchronized List<Long> timeouts()
		{
			return new ArrayList<>(timeouts);
		}

		private void start(String message, Consumer<Throwable> completion)
		{
			synchronized (this)
			{
				checkIdle();
				sent.add(message);
				timeouts.add(sendTimeout);
				inFlight = completion;
			}
			if (completeInline)
			{
				complete(null);
			}
		}

		private void checkIdle()
		{
			if (inFlight != null)
			{
				throw new IllegalStateException("The remote endpoint was in state " +
					"[TEXT_FULL_WRITING] which is an invalid state for called method");
			}
		}

		private void complete(Throwable failure)
		{
			Consumer<Throwable> completion;
			synchronized (this)
			{
				completion = inFlight;
				inFlight = null;
			}
			completion.accept(failure);
		}

		private SendResult result(Throwable failure)
		{
			return failure == null ? new SendResult(session) : new SendResult(session, failure);
		}

		private abstract class Endpoint implements RemoteEndpoint
		{
			@Override
			public void setBatchingAllowed(boolean allowed)
			{
				throw new UnsupportedOperationException();
			}

			@Override
			public boolean getBatchingAllowed()
			{
				return false;
			}

			@Override
			public void flushBatch()
			{
			}

			@Override
			public void sendPing(ByteBuffer applicationData)
			{
				throw new UnsupportedOperationException();
			}

			@Override
			public void sendPong(ByteBuffer applicationData)
			{
				throw new UnsupportedOperationException();
			}
		}

		private class Async extends Endpoint implements RemoteEndpoint.Async
		{
			@Override
			public long getSendTimeout()
			{
				synchronized (Remote.this)
				{
					return sendTimeout;
				}
			}

			@Override
			public void setSendTimeout(long timeout)
			{
				synchronized (Remote.this)
				{
					sendTimeout = timeout;
				}
			}

			@Override
			public void sendText(String text, SendHandler handler)
			{
				start(text, failure -> handler.onResult(result(failure)));
			}

			@Override
			public Future<Void> sendText(String text)
			{
				CompletableFuture<Void> future = new CompletableFuture<>();
				start(text, failure -> complete(future, failure));
				return future;
			}

			@Override
			public Future<Void> sendBinary(ByteBuffer data)
			{
				CompletableFuture<Void> future = new CompletableFuture<>();
				start(StandardCharsets.UTF_8.decode(data).toString(),
					failure -> complete(future, failure));
				return future;
			}

			@Override
			public void sendBinary(ByteBuffer data, SendHandler handler)
			{
				start(StandardCharsets.UTF_8.decode(data).toString(),
					failure -> handler.onResult(result(failure)));
			}

			@Override
			public Future<Void> sendObject(Object data)
			{
				throw new UnsupportedOperationException();
			}

			@Override
			public void sendObject(Object data, SendHandler handler)
			{
				throw new UnsupportedOperationException();
			}

			private void complete(CompletableFuture<Void> future, Throwable failure)
			{
				if (failure == null)
				{
					future.complete(null);
				}
				else
				{
					future.completeExceptionally(failure);
				}
			}
		}

		private class Basic extends Endpoint implements RemoteEndpoint.Basic
		{
			@Override
			public void sendText(String text)
			{
				synchronized (Remote.this)
				{
					checkIdle();
					sent.add(text);
				}
			}

			@Override
			public void sendBinary(ByteBuffer data)
			{
				sendText(StandardCharsets.UTF_8.decode(data).toString());
			}

			@Override
			public void sendText(String partialMessage, boolean isLast)
			{
				throw new UnsupportedOperationException();
			}

			@Override
			public void sendBinary(ByteBuffer partialByte, boolean isLast)
			{
				throw new UnsupportedOperationException();
			}

			@Override
			public OutputStream getSendStream()
			{
				throw new UnsupportedOperationException();
			}

			@Override
			public Writer getSendWriter()
			{
				throw new UnsupportedOperationException();
			}

			@Override
			public void sendObject(Object data)
			{
				throw new UnsupportedOperationException();
			}
		}
	}
}
