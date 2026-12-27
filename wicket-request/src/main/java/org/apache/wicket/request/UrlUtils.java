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
package org.apache.wicket.request;

import java.util.Locale;

import org.apache.wicket.util.string.Strings;

/**
 * Various url utilities
 *
 * @author igor.vaynberg
 */
public class UrlUtils
{
	/**
	 * Constructor
	 */
	// TODO make it private in Wicket 7.0
	protected UrlUtils()
	{

	}

	/**
	 * Checks if the url is relative or absolute
	 *
	 * @param url
	 * @return <code>true</code> if url is relative, <code>false</code> otherwise
	 */
	public static boolean isRelative(final String url)
	{
		// the regex means "doesn't start with 'scheme://'"
		if ((url != null) && (url.startsWith("/") == false) && (!url.matches("^\\w+\\:\\/\\/.*")) &&
			!(url.startsWith("#")))
		{
			return true;
		}
		else
		{
			return false;
		}
	}

	/**
	 * Returns the scheme of a url the way a browser reads it. As the
	 * <a href="https://url.spec.whatwg.org/#concept-basic-url-parser">URL Standard</a> prescribes,
	 * control characters and spaces before the url and tabs and newlines anywhere in it are ignored,
	 * so the scheme of <code>" java\tscript:alert(1)"</code> is <code>javascript</code>.
	 *
	 * @param url
	 *            the url, may be <code>null</code>
	 * @return the scheme in lower case and without the colon, or <code>null</code> if the url has
	 *         none and is resolved against the url of the page
	 * @since 12.0.0
	 */
	public static String getScheme(final String url)
	{
		if (url == null)
		{
			return null;
		}

		int start = 0;
		while (start < url.length() && url.charAt(start) <= ' ')
		{
			start++;
		}

		StringBuilder scheme = new StringBuilder();
		for (int i = start; i < url.length(); i++)
		{
			char c = url.charAt(i);
			if (c == ':')
			{
				return scheme.isEmpty() ? null : scheme.toString().toLowerCase(Locale.ROOT);
			}
			else if (isAsciiLetter(c) || (!scheme.isEmpty() && isSchemeSymbol(c)))
			{
				scheme.append(c);
			}
			else if (c != '\t' && c != '\n' && c != '\r')
			{
				return null;
			}
		}
		return null;
	}

	private static boolean isAsciiLetter(char c)
	{
		return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
	}

	private static boolean isSchemeSymbol(char c)
	{
		return (c >= '0' && c <= '9') || c == '+' || c == '-' || c == '.';
	}

	/**
	 * Rewrites a relative url to be context relative, leaves absolute urls same.
	 *
	 * @param url
	 * @param requestCycle
	 * @return rewritten url
	 */
	public static String rewriteToContextRelative(String url, IRequestCycle requestCycle)
	{
		if (isRelative(url))
		{
			return requestCycle.getUrlRenderer().renderContextRelativeUrl(url);
		}
		else
		{
			return url;
		}
	}

	/**
	 * Makes sure the path starts with a slash and does not end with a slash. Empty or null paths
	 * are normalized into an empty string.
	 *
	 * @param path
	 *            path to normalize
	 * @return normalized path
	 */
	public static String normalizePath(String path)
	{
		if (Strings.isEmpty(path))
		{
			return "";
		}
		path = path.trim();
		if (!path.startsWith("/"))
		{
			path = "/" + path;
		}
		if (path.endsWith("/"))
		{
			path = path.substring(0, path.length() - 1);
		}
		return path;
	}
}