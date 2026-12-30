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
package org.apache.wicket.csp;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.apache.wicket.request.cycle.RequestCycle;
import org.apache.wicket.util.string.Strings;

/**
 * A simple CSP value that renders the string specified. Two of them are equal when they render
 * the same string.
 * <p>
 * In a {@code -src} directive the value can be a scheme alone, such as {@code wss:}. CSP Level 3
 * calls it a {@code scheme-source} and takes the syntax of the scheme from RFC 3986, section 3.1:
 * 
 * <pre>
 * scheme = ALPHA *( ALPHA / DIGIT / "+" / "-" / "." )
 * </pre>
 * 
 * @see <a href=
 *      "https://www.rfc-editor.org/rfc/rfc3986#section-3.1">https://www.rfc-editor.org/rfc/rfc3986#section-3.1</a>
 * @see <a href=
 *      "https://www.w3.org/TR/CSP3/#grammardef-scheme-source">https://www.w3.org/TR/CSP3/#grammardef-scheme-source</a>
 * @author papegaaij
 */
public class FixedCSPValue implements CSPRenderable
{
	private static final Pattern SCHEME_SOURCE = Pattern.compile("[A-Za-z][A-Za-z0-9+.\\-]*:");

	private final String value;

	/**
	 * Creates a new {@code FixedCSPValue} for the given value.
	 *
	 * @param value
	 *            the value to render;
	 */
	public FixedCSPValue(String value)
	{
		if (Strings.isEmpty(value))
		{
			throw new IllegalArgumentException("CSP directive cannot have empty or null values");
		}
		this.value = value;
	}

	static FixedCSPValue[] of(String... values)
	{
		return Stream.of(values).map(FixedCSPValue::new).toArray(FixedCSPValue[]::new);
	}

	@Override
	public String render(ContentSecurityPolicySettings<?> settings, RequestCycle cycle)
	{
		return value;
	}

	@Override
	public void checkValidityForSrc()
	{
		CSPDirective.checkValidDirectiveValue(value);

		String strValue = value;
		if (SCHEME_SOURCE.matcher(strValue).matches())
		{
			return;
		}

		// strip off "*." so "*.example.com" becomes "example.com" and we can check if
		// it is a valid uri
		if (strValue.startsWith("*."))
		{
			strValue = strValue.substring(2);
		}

		try
		{
			new URI(strValue);
		}
		catch (URISyntaxException urise)
		{
			throw new IllegalArgumentException("Illegal URI for -src directive", urise);
		}
	}

	@Override
	public boolean equals(Object obj)
	{
		return obj instanceof FixedCSPValue other && value.equals(other.value);
	}

	@Override
	public int hashCode()
	{
		return value.hashCode();
	}

	@Override
	public String toString()
	{
		return value;
	}
}
