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
package org.apache.wicket.protocol.http;

import java.io.Serializable;
import java.util.HashSet;
import java.util.Set;

import org.apache.wicket.request.Url;
import org.apache.wicket.util.lang.Args;

/**
 * Configuration for the {@code Referrer-Policy} response header, which controls how much
 * referrer information browsers include with requests made from a page.
 * <p>
 * By default Wicket sends {@code Referrer-Policy: same-origin}, so the full URL is only sent
 * as referrer to same-origin destinations and no referrer is sent cross-origin. This avoids
 * leaking page URLs (which may contain sensitive path or query data) to other origins, while
 * keeping referrer information available within the application itself.
 * <p>
 * The mode and the exempted paths can be changed in
 * {@link org.apache.wicket.settings.SecuritySettings#setReferrerPolicyConfiguration(ReferrerPolicyMode, String...)}
 * from {@code init()}; set the mode to {@link ReferrerPolicyMode#DISABLED} to not send the
 * header at all.
 *
 * @see <a href="https://developer.mozilla.org/en-US/docs/Web/HTTP/Headers/Referrer-Policy">Referrer-Policy</a>
 * @since 12.0.0
 */
public class ReferrerPolicyConfiguration implements Serializable
{
	private static final long serialVersionUID = 1L;

	/**
	 * The possible values of the {@code Referrer-Policy} header, plus {@link #DISABLED} to
	 * not send the header.
	 */
	public enum ReferrerPolicyMode
	{
		/** The {@code Referrer-Policy} header is not sent. */
		DISABLED(null),

		/** No referrer information is sent. */
		NO_REFERRER("no-referrer"),

		/** No referrer information is sent when navigating from HTTPS to HTTP. */
		NO_REFERRER_WHEN_DOWNGRADE("no-referrer-when-downgrade"),

		/** Only the origin is sent as referrer. */
		ORIGIN("origin"),

		/** The full URL is sent same-origin, only the origin cross-origin. */
		ORIGIN_WHEN_CROSS_ORIGIN("origin-when-cross-origin"),

		/** The full URL is sent same-origin, no referrer cross-origin. */
		SAME_ORIGIN("same-origin"),

		/** Only the origin is sent, and nothing when navigating from HTTPS to HTTP. */
		STRICT_ORIGIN("strict-origin"),

		/**
		 * The full URL is sent same-origin, only the origin cross-origin, and nothing when
		 * navigating from HTTPS to HTTP.
		 */
		STRICT_ORIGIN_WHEN_CROSS_ORIGIN("strict-origin-when-cross-origin"),

		/** The full URL is always sent, also cross-origin and on downgrade. */
		UNSAFE_URL("unsafe-url");

		private final String keyword;

		ReferrerPolicyMode(String keyword)
		{
			this.keyword = keyword;
		}

		/**
		 * @return the value of the {@code Referrer-Policy} header for this mode, or
		 *         {@code null} for {@link #DISABLED}
		 */
		public String getKeyword()
		{
			return keyword;
		}
	}

	private final ReferrerPolicyMode mode;

	private final Set<String> exemptions = new HashSet<>();

	/**
	 * Creates a configuration with the given mode and exempted paths.
	 *
	 * @param mode
	 *            the mode, must not be {@code null}
	 * @param exemptions
	 *            exempted paths, see {@link #addExemptedPath(String)}
	 */
	public ReferrerPolicyConfiguration(ReferrerPolicyMode mode, String... exemptions)
	{
		this.mode = Args.notNull(mode, "mode");
		for (String exemption : exemptions)
		{
			addExemptedPath(exemption);
		}
	}

	/**
	 * @return the configured mode
	 */
	public ReferrerPolicyMode getMode()
	{
		return mode;
	}

	/**
	 * @return whether the {@code Referrer-Policy} header is sent, i.e. the mode is not
	 *         {@link ReferrerPolicyMode#DISABLED}
	 */
	public boolean isEnabled()
	{
		return mode != ReferrerPolicyMode.DISABLED;
	}

	/**
	 * Adds a path for which the {@code Referrer-Policy} header is not sent. The path is
	 * matched against the request URL's path, without a leading slash: an exemption
	 * {@code "exempt"} matches the path {@code "exempt"}, and an exemption ending in
	 * {@code "/*"} such as {@code "exempt/*"} matches every path below {@code "exempt/"}.
	 *
	 * @param path
	 *            the exempted path, must not be {@code null}
	 */
	public void addExemptedPath(String path)
	{
		exemptions.add(Args.notNull(path, "path"));
	}

	/**
	 * @param url
	 *            the request URL
	 * @return whether the given URL is exempted from the {@code Referrer-Policy} header,
	 *         see {@link #addExemptedPath(String)}
	 */
	public boolean isExempted(Url url)
	{
		String path = url.getPath();
		for (String exemption : exemptions)
		{
			if (exemption.endsWith("/*"))
			{
				if (path.startsWith(exemption.substring(0, exemption.length() - 1)))
				{
					return true;
				}
			}
			else if (path.equals(exemption))
			{
				return true;
			}
		}
		return false;
	}
}
