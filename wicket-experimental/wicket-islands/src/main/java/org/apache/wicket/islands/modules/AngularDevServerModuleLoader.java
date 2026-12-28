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
package org.apache.wicket.islands.modules;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;

import org.apache.wicket.markup.head.CssHeaderItem;
import org.apache.wicket.markup.head.IHeaderResponse;
import org.apache.wicket.markup.head.JavaScriptHeaderItem;
import org.apache.wicket.markup.head.JavaScriptReferenceType;
import org.apache.wicket.util.lang.Args;
import org.apache.wicket.util.string.Strings;

/**
 * Loads the islands of an Angular CLI build from its dev server, <code>ng serve</code>, so that a
 * change to a component shows at once. The dev server builds the application's entry,
 * <code>main.js</code>, with all its island types, and serves its polyfills and global style
 * sheets under fixed names, which this loader renders when the dev server has them. It asks the
 * dev server which ones it has at the first render, which waits for the answer, and again at most
 * every few seconds, in the background.
 * <p>
 * The page loads the modules from the dev server's origin, so the dev server has to allow that
 * origin, and the Content Security Policy has to allow connections to it, over HTTP and WebSocket.
 *
 * @since 12.0.0
 */
public class AngularDevServerModuleLoader implements IIslandModuleLoader
{
	private static final Duration RECHECK = Duration.ofSeconds(5);

	private static final Duration TIMEOUT = Duration.ofSeconds(2);

	private static final HttpClient CLIENT = HttpClient.newBuilder()
		.connectTimeout(TIMEOUT)
		.build();

	private final String devServerUrl;

	private volatile Check latest;

	private record Files(boolean polyfills, boolean styles)
	{
	}

	/**
	 * A question to the dev server, and the files known until it is answered.
	 */
	private record Check(CompletableFuture<Files> answer, Files previous, Instant started)
	{
		Files files()
		{
			return previous == null ? answer.join() : answer.getNow(previous);
		}
	}

	/**
	 * @param devServerUrl
	 *            the URL of the dev server
	 */
	public AngularDevServerModuleLoader(String devServerUrl)
	{
		this.devServerUrl = Strings.stripEnding(Args.notEmpty(devServerUrl, "devServerUrl"), "/");
	}

	/**
	 * @return the URL of the dev server, without a trailing slash
	 */
	public String getDevServerUrl()
	{
		return devServerUrl;
	}

	@Override
	public void renderHead(String islandType, IHeaderResponse response)
	{
		if (files().polyfills())
		{
			response.render(JavaScriptHeaderItem.forUrl(devServerUrl + "/polyfills.js")
				.setType(JavaScriptReferenceType.MODULE));
		}
		response.render(JavaScriptHeaderItem.forUrl(devServerUrl + "/main.js")
			.setType(JavaScriptReferenceType.MODULE));
	}

	@Override
	public void renderGlobalStyles(String islandType, IHeaderResponse response)
	{
		if (files().styles())
		{
			response.render(CssHeaderItem.forUrl(devServerUrl + "/styles.css"));
		}
	}

	@Override
	public boolean hasGlobalStyles(String islandType)
	{
		return files().styles();
	}

	@Override
	public CharSequence getBuildUrl(String islandType)
	{
		return devServerUrl + "/main.js";
	}

	private Files files()
	{
		Check check = latest;
		Instant now = Instant.now();
		if (check == null || check.started().plus(RECHECK).isBefore(now))
		{
			Files previous = check == null ? null : check.files();
			check = new Check(exists("polyfills.js").thenCombine(exists("styles.css"), Files::new),
				previous, now);
			latest = check;
		}
		return check.files();
	}

	/**
	 * Whether the dev server serves a file; {@code true} when it cannot be asked, so that the
	 * browser reports why the islands do not load.
	 */
	private CompletableFuture<Boolean> exists(String file)
	{
		HttpRequest request = HttpRequest.newBuilder(URI.create(devServerUrl + "/" + file))
			.method("HEAD", HttpRequest.BodyPublishers.noBody())
			.timeout(TIMEOUT)
			.build();
		return CLIENT.sendAsync(request, HttpResponse.BodyHandlers.discarding())
			.handle((response, failure) -> failure != null || response.statusCode() != 404);
	}
}
