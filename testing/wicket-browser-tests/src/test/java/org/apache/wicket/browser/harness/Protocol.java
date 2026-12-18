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

/**
 * How the browser reaches the test server. Each protocol has a connector of its own.
 * <p>
 * Browsers send Fetch Metadata only to potentially trustworthy origins, so over {@link #HTTP} to a
 * host other than {@code localhost} they send none, and resource isolation falls back on its other
 * policies.
 */
public enum Protocol {
	/** Plain HTTP/1.1. */
	HTTP("http"),

	/** HTTP/1.1 over TLS, with nothing else offered through ALPN. */
	H1("https"),

	/** HTTP/2 over TLS, with HTTP/1.1 offered as well through ALPN. */
	H2("https");

	private final String scheme;

	Protocol(String scheme)
	{
		this.scheme = scheme;
	}

	/**
	 * @return the scheme of a URL on this protocol's connector
	 */
	public String scheme()
	{
		return scheme;
	}
}
