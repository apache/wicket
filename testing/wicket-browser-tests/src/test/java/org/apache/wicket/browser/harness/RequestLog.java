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
package org.apache.wicket.browser.harness;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import org.eclipse.jetty.http.HttpVersion;
import org.eclipse.jetty.server.Handler;
import org.eclipse.jetty.server.Request;
import org.eclipse.jetty.server.Response;
import org.eclipse.jetty.util.Callback;

/**
 * Records every request the test server receives as it arrived, so a test can tell which protocol
 * a browser actually used and what it sent, instead of trusting that it used what was offered.
 */
public final class RequestLog extends Handler.Wrapper
{
	private final List<Entry> entries = new CopyOnWriteArrayList<>();

	@Override
	public boolean handle(Request request, Response response, Callback callback) throws Exception
	{
		Entry entry = new Entry(request.getMethod(), request.getHttpURI().getHost(),
			request.getHttpURI().getPathQuery(), request.getConnectionMetaData().getHttpVersion(),
			request.getHeaders().get("Origin"), request.getHeaders().get("Sec-Fetch-Site"),
			request.getHeaders().get("Sec-Fetch-Mode"));
		entries.add(entry);
		return super.handle(request, response, new Callback.Nested(callback)
		{
			@Override
			public void succeeded()
			{
				entry.status = response.getStatus();
				super.succeeded();
			}

			@Override
			public void failed(Throwable x)
			{
				entry.status = response.getStatus();
				super.failed(x);
			}
		});
	}

	/**
	 * Forgets every request recorded so far.
	 */
	public void clear()
	{
		entries.clear();
	}

	/**
	 * @param filter
	 *            the requests to return
	 * @return the requests recorded so far that match {@code filter}, in the order they arrived
	 */
	public List<Entry> find(Predicate<Entry> filter)
	{
		return entries.stream().filter(filter).toList();
	}

	@Override
	public String toString()
	{
		return entries.stream().map(Entry::toString).collect(Collectors.joining("\n", "\n", ""));
	}

	/**
	 * A request as it arrived.
	 */
	public static final class Entry
	{
		private final String method;

		private final String host;

		private final String pathQuery;

		private final HttpVersion version;

		private final String origin;

		private final String fetchSite;

		private final String fetchMode;

		private volatile int status;

		Entry(String method, String host, String pathQuery, HttpVersion version, String origin,
			String fetchSite, String fetchMode)
		{
			this.method = method;
			this.host = host;
			this.pathQuery = pathQuery;
			this.version = version;
			this.origin = origin;
			this.fetchSite = fetchSite;
			this.fetchMode = fetchMode;
		}

		/**
		 * @return the request method; {@code CONNECT} for a WebSocket handshake over HTTP/2
		 */
		public String method()
		{
			return method;
		}

		/**
		 * @return the path and query string
		 */
		public String pathQuery()
		{
			return pathQuery;
		}

		/**
		 * @return the HTTP version of the connection the request arrived on
		 */
		public HttpVersion version()
		{
			return version;
		}

		/**
		 * @return the {@code Origin} header, or {@code null}
		 */
		public String origin()
		{
			return origin;
		}

		/**
		 * @return the {@code Sec-Fetch-Site} header, or {@code null}
		 */
		public String fetchSite()
		{
			return fetchSite;
		}

		/**
		 * @return the status of the response, or 0 while it has not completed
		 */
		public int status()
		{
			return status;
		}

		/**
		 * @return whether this is a WebSocket handshake to Wicket's endpoint
		 */
		public boolean isHandshake()
		{
			return pathQuery.contains("/wicket/websocket");
		}

		@Override
		public String toString()
		{
			return String.format("%s %s%s %s origin=%s site=%s mode=%s -> %d", method, host,
				pathQuery, version, origin, fetchSite, fetchMode, status);
		}
	}
}
