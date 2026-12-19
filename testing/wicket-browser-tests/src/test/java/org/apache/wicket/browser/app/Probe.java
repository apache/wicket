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
package org.apache.wicket.browser.app;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Counts what the application did, so a test can see on the server whether a listener ran. The
 * server runs in the JVM of the tests.
 */
public final class Probe
{
	/** A {@code StatelessLink} was clicked. */
	public static final String LINK = "link";

	/** A {@code StatelessForm} was submitted. */
	public static final String FORM = "form";

	/** An {@code AjaxLink} was clicked. */
	public static final String AJAX = "ajax";

	/** The link on the protected page was clicked. */
	public static final String SECURE_LINK = "secure-link";

	/** A WebSocket connection was accepted. */
	public static final String CONNECTED = "connected";

	private static final Map<String, AtomicInteger> COUNTS = new ConcurrentHashMap<>();

	private Probe()
	{
	}

	static void hit(String name)
	{
		COUNTS.computeIfAbsent(name, key -> new AtomicInteger()).incrementAndGet();
	}

	/**
	 * @param name
	 *            what was counted
	 * @return how often it happened since the last {@link #reset()}
	 */
	public static int count(String name)
	{
		AtomicInteger count = COUNTS.get(name);
		return count == null ? 0 : count.get();
	}

	/**
	 * Starts counting from zero.
	 */
	public static void reset()
	{
		COUNTS.clear();
	}
}
