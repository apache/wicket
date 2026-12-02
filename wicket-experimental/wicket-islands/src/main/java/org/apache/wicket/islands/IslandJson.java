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
package org.apache.wicket.islands;

import org.apache.wicket.util.string.Strings;

/**
 * JSON helpers.
 */
final class IslandJson
{
	private IslandJson()
	{
	}

	/**
	 * Escapes JSON for the content of a <code>&lt;script&gt;</code> element. The characters
	 * replaced can only occur inside JSON strings, where their Unicode escapes mean the same.
	 * This makes <code>&lt;/script&gt;</code> and <code>&lt;!--</code> impossible in the output,
	 * and escapes the characters XML cannot carry, as {@link #escapeForXml(CharSequence)} does,
	 * since the element is part of the XML of an Ajax response when the island is re-rendered.
	 *
	 * @param json
	 *            the JSON text
	 * @return the escaped JSON text
	 */
	static String escapeForScript(CharSequence json)
	{
		return escape(json, true);
	}

	/**
	 * Escapes the characters XML 1.0 does not allow, such as the noncharacters U+FFFE and U+FFFF
	 * and unpaired surrogates, which JSON encoders may write as they are. They can only occur
	 * inside JSON strings, where their Unicode escapes mean the same, so the JSON can travel in
	 * the XML of an Ajax response, where they would make the whole response unparsable.
	 *
	 * @param json
	 *            the JSON text
	 * @return the escaped JSON text
	 */
	static String escapeForXml(CharSequence json)
	{
		return escape(json, false);
	}

	private static String escape(CharSequence json, boolean forScript)
	{
		StringBuilder escaped = new StringBuilder(json.length() + 16);
		for (int i = 0; i < json.length();)
		{
			int codePoint = Character.codePointAt(json, i);
			if (!Strings.isValidXmlChar(codePoint))
			{
				escaped.append(String.format("\\u%04x", (int)json.charAt(i)));
				i++;
				continue;
			}
			String replacement = forScript ? scriptReplacement(codePoint) : null;
			if (replacement != null)
			{
				escaped.append(replacement);
			}
			else
			{
				escaped.appendCodePoint(codePoint);
			}
			i += Character.charCount(codePoint);
		}
		return escaped.toString();
	}

	private static String scriptReplacement(int codePoint)
	{
		return switch (codePoint)
		{
			case '<' -> "\\u003c";
			case '>' -> "\\u003e";
			case '&' -> "\\u0026";
			case 0x2028 -> "\\u2028";
			case 0x2029 -> "\\u2029";
			default -> null;
		};
	}
}
