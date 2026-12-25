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
package org.apache.wicket.core.util.string;

import java.math.BigDecimal;

import org.apache.wicket.ajax.json.JSONFunction;
import org.apache.wicket.request.Response;
import org.apache.wicket.util.lang.Args;
import org.apache.wicket.util.string.Strings;
import org.apache.wicket.util.value.AttributeMap;

import com.github.openjson.JSONArray;
import com.github.openjson.JSONObject;

/**
 * Provide some helpers to write javascript related tags to the response object.
 * 
 * @author Juergen Donnerstag
 */
public class JavaScriptUtils
{
	/**
	 * Prefix for JavaScript CDATA content. If this is changed, also update
	 * Wicket.Head.Contributor.processScript() function from wicket-ajax-jquery.js
	 */
	public final static String SCRIPT_CONTENT_PREFIX = "\n/*<![CDATA[*/\n";

	/**
	 * Suffix for JavaScript CDATA content. If this is changed, also update
	 * Wicket.Head.Contributor.processScript() function from wicket-ajax-jquery.js
	 */
	public final static String SCRIPT_CONTENT_SUFFIX = "\n/*]]>*/\n";

	/** Script open tag including content prefix */
	public final static String SCRIPT_OPEN_TAG = "<script type=\"text/javascript\">" +
		SCRIPT_CONTENT_PREFIX;

	/** Script close tag including content suffix */
	public final static String SCRIPT_CLOSE_TAG = SCRIPT_CONTENT_SUFFIX + "</script>\n";

	public static final String ATTR_ID = "id";
	public static final String ATTR_TYPE = "type";
	public static final String ATTR_SCRIPT_SRC = "src";
	public static final String ATTR_SCRIPT_DEFER = "defer";
	public static final String ATTR_SCRIPT_ASYNC = "async";
	public static final String ATTR_CSP_NONCE = "nonce";
	public static final String ATTR_CROSS_ORIGIN = "crossOrigin";
	public static final String ATTR_INTEGRITY = "integrity";

	/**
	 * Escape the backslash and both quote characters, so that the value can be placed inside a
	 * JavaScript string literal, e.g. the argument of an alert call.
	 * <p>
	 * The backslash has to be escaped, and has to be escaped first. A value that already carries a
	 * backslash immediately before a quote would otherwise end up with two backslashes in front of
	 * that quote: the first escapes the second, the quote itself is left unescaped and closes the
	 * literal, and whatever the value carries after that point is no longer text but script.
	 * <p>
	 * Note: this method used to leave the backslash untouched. A caller that escaped the backslash
	 * itself before calling this method now escapes it twice, and has to drop its own replacement.
	 * <p>
	 * Note: JSON values need to escape only the double quote, so this method wont help.
	 * <p>
	 * Prefer {@link #format(String, Object...)} or {@link #toLiteral(Object)}, which write the
	 * quotes around the value as well.
	 *
	 * @param input
	 *            the value which needs to be escaped
	 * @return Escaped version of the input
	 */
	public static CharSequence escapeQuotes(final CharSequence input)
	{
		CharSequence s = input;
		if (s != null)
		{
			s = Strings.replaceAll(s, "\\", "\\\\");
			s = Strings.replaceAll(s, "'", "\\'");
			s = Strings.replaceAll(s, "\"", "\\\"");
		}
		return s;
	}

	/**
	 * Escape the backslash and both quote characters, so that the value can be placed inside a
	 * JavaScript string literal, e.g. the argument of an alert call.
	 *
	 * @param input
	 *            the value which needs to be escaped
	 * @return Escaped version of the input
	 * @deprecated use {@link #escapeQuotes(CharSequence)}, which escapes the backslash as well
	 */
	@Deprecated(forRemoval = true)
	public static CharSequence escapeQuotesAndBackslash(final CharSequence input)
	{
		return escapeQuotes(input);
	}

	/**
	 * Fills values into a script, each written as a JavaScript literal by
	 * {@link #toLiteral(Object)}. Every <code>%s</code> in the script takes the next value, and
	 * <code>%%</code> writes a percent sign.
	 * <p>
	 * The script supplies no quotes around a <code>%s</code>, because a text is written with its
	 * quotes:
	 *
	 * <pre>
	 * format("Wicket.DOM.toggleClass(%s, %s, %s);", component.getMarkupId(), cssClass, true)
	 * </pre>
	 *
	 * A <code>%s</code> inside a string of the script is refused. So are a template literal, a
	 * comment, a regular expression and a division anywhere in the script, because a value could
	 * end up as code in or after them. Such code belongs in a JavaScript file, or in a
	 * {@link JSONFunction} passed as a value.
	 * <p>
	 * <b>The script itself is written as is.</b> It has to be authored by the developer; anything
	 * that is not a constant is passed as a value.
	 *
	 * @param script
	 *            the script, with a <code>%s</code> for each value
	 * @param values
	 *            the values, as many as the script has <code>%s</code>; a single <code>null</code>
	 *            has to be passed as <code>(Object)null</code>
	 * @return the script with the values filled in
	 * @throws IllegalArgumentException
	 *             when the number of values does not match, when the script has a construct that is
	 *             refused, or when {@link #toLiteral(Object)} does not support a value
	 * @since 12.0.0
	 */
	public static String format(final String script, final Object... values)
	{
		Args.notNull(script, "script");
		Args.notNull(values, "values");

		StringBuilder result = new StringBuilder(script.length() + 16 * values.length);
		int next = 0;
		char openQuote = 0;
		for (int i = 0; i < script.length(); i++)
		{
			char c = script.charAt(i);
			if (c == '%')
			{
				i++;
				char conversion = i < script.length() ? script.charAt(i) : 0;
				if (conversion == '%')
				{
					result.append('%');
				}
				else if (conversion != 's')
				{
					throw new IllegalArgumentException(
						"Only %s and %% are supported in a script: " + script);
				}
				else if (openQuote != 0)
				{
					throw new IllegalArgumentException(
						"A text is written with its quotes, %s must not be inside a string: " +
							script);
				}
				else if (next == values.length)
				{
					throw new IllegalArgumentException("Too few values for the script: " + script);
				}
				else
				{
					result.append(toLiteral(values[next++]));
				}
				continue;
			}

			if (openQuote == 0 && (c == '`' || c == '/' || script.startsWith("<!--", i) ||
				script.startsWith("-->", i) || script.startsWith("#!", i)))
			{
				throw new IllegalArgumentException(
					"Template literals, comments, regular expressions and divisions are not " +
						"supported in a script: " + script);
			}

			result.append(c);
			if (openQuote != 0 && c == '\\' && i + 1 < script.length() &&
				script.charAt(i + 1) != '%')
			{
				result.append(script.charAt(++i));
			}
			else if (c == openQuote)
			{
				openQuote = 0;
			}
			else if (openQuote == 0 && (c == '\'' || c == '"'))
			{
				openQuote = c;
			}
		}
		if (openQuote != 0)
		{
			throw new IllegalArgumentException("Unbalanced quote in the script: " + script);
		}
		if (next != values.length)
		{
			throw new IllegalArgumentException("Too many values for the script: " + script);
		}
		return result.toString();
	}

	/**
	 * Writes a value as a JavaScript literal, to be placed in a script where an expression is
	 * expected:
	 * <ul>
	 * <li>a text becomes a string literal, including its quotes, and is escaped such that it cannot
	 * end that literal, nor the &lt;script&gt; element or the CDATA section around it</li>
	 * <li>a number, a boolean and <code>null</code> are written as such</li>
	 * <li>a {@link JSONObject} and a {@link JSONArray} are written as the JSON they produce. <b>A
	 * text in it is not escaped for the element or the CDATA section around the script</b>, so a
	 * <code>&lt;!--</code> or <code>]]&gt;</code> in it can still break the page</li>
	 * <li>a {@link JSONFunction} is JavaScript already, and <b>is written as is, without
	 * escaping</b></li>
	 * </ul>
	 *
	 * @param value
	 *            the value
	 * @return the JavaScript literal
	 * @throws IllegalArgumentException
	 *             when the value is of another type, or is a number that is not written as one
	 * @since 12.0.0
	 */
	public static String toLiteral(final Object value)
	{
		if (value == null || value instanceof Boolean || value instanceof Double ||
			value instanceof Float || value instanceof JSONFunction ||
			value instanceof JSONObject || value instanceof JSONArray)
		{
			return String.valueOf(value);
		}
		if (value instanceof Number)
		{
			// a Number of a library can return any text, e.g. one that is parsed lazily
			return new BigDecimal(value.toString()).toString();
		}
		if (value instanceof CharSequence || value instanceof Character)
		{
			return quote(value.toString());
		}
		throw new IllegalArgumentException(
			"Cannot write a " + value.getClass().getName() + " as a JavaScript literal");
	}

	private static String quote(final String text)
	{
		StringBuilder literal = new StringBuilder(text.length() + 16);
		literal.append('\'');
		for (int i = 0; i < text.length();)
		{
			int codePoint = text.codePointAt(i);
			if (codePoint == '\\' || codePoint == '\'' || codePoint == '"')
			{
				literal.append('\\').append((char)codePoint);
			}
			else if (codePoint == '\n')
			{
				literal.append("\\n");
			}
			else if (codePoint == '\r')
			{
				literal.append("\\r");
			}
			else if (isWrittenAsIs(text, i, codePoint))
			{
				literal.appendCodePoint(codePoint);
			}
			else
			{
				literal.append(String.format("\\u%04x", codePoint));
			}
			i += Character.charCount(codePoint);
		}
		return literal.append('\'').toString();
	}

	private static boolean isWrittenAsIs(final String text, final int index, final int codePoint)
	{
		if (codePoint == '<')
		{
			// "</script" ends the element, "<!--" changes how its content is read
			return !text.startsWith("/", index + 1) && !text.startsWith("!", index + 1);
		}
		if (codePoint == '>')
		{
			// "]]>" ends a CDATA section
			return !text.startsWith("]]", index - 2);
		}
		// U+2028 and U+2029 are line terminators in older versions of JavaScript
		return codePoint != 0x2028 && codePoint != 0x2029 && Strings.isValidXmlChar(codePoint);
	}

	/**
	 * Removes the surrounding single quotes from a string after trimming
	 * leading and trailing whitespace.
	 *
	 * <p>Examples:</p>
	 * <pre>
	 * unquoteSingleQuoted(" 'url'   ") -> "url"
	 * unquoteSingleQuoted("'url'")     -> "url"
	 * unquoteSingleQuoted("''")        -> ""
	 * </pre>
	 *
	 * @param s the single-quoted string
	 * @return the contents between the outer single quotes
	 * @deprecated no longer used:
	 *             {@link org.apache.wicket.markup.html.link.PopupSettings#getPopupJavaScript()}
	 *             writes its target as given
	 */
	@Deprecated(forRemoval = true)
	public static String unquoteSingleQuoted(String s)
	{
		if (s != null)
		{
			var trimmed = s.trim();
			if (trimmed.length() > 1 && trimmed.startsWith("'") && trimmed.endsWith("'"))
			{
				s = trimmed.substring(1, trimmed.length() - 1);
			}
		}
		return s;
	}

	/**
	 * Write a reference to a javascript file to the response object
	 *
	 * @param response
	 *            The HTTP response
	 * @param attributes
	 *            Extra tag attributes
	 */
	public static void writeScript(final Response response, AttributeMap attributes)
	{
		response.write("<script");
		response.write(attributes.toCharSequence());
		response.write("></script>");
		response.write("\n");
	}

	/**
	 * Write the simple text to the response object surrounded by a script tag.
	 *
	 * @param response
	 * 		The HTTP: response
	 * @param text
	 * 		The text to added in between the script tags
	 * @param attributes
	 * 		Extra tag attributes
	 */
	public static void writeInlineScript(final Response response, final CharSequence text, AttributeMap attributes)
	{
		writeOpenTag(response, attributes);
		response.write(Strings.replaceAll(text, "</", "<\\/"));
		writeCloseTag(response);
	}

	/**
	 * Write the simple text to the response object surrounded by a script tag.
	 * 
	 * @param response
	 *            The HTTP: response
	 * @param text
	 *            The text to added in between the script tags
	 */
	public static void writeJavaScript(final Response response, final CharSequence text)
	{
		AttributeMap attributes = new AttributeMap();
		attributes.putAttribute(ATTR_TYPE, "text/javascript");
		writeInlineScript(response, text, attributes);
	}

	/**
	 * Write open script tag for inline script.
	 * Content is prefixed with {@link #SCRIPT_CONTENT_PREFIX}.
	 *
	 * @param response
	 * 		the response to write to
	 * @param attributes
	 * 		Tag attributes map
	 */
	public static void writeOpenTag(final Response response, AttributeMap attributes)
	{
		response.write("<script");
		response.write(attributes.toCharSequence());
		response.write(">");
		response.write(SCRIPT_CONTENT_PREFIX);
	}

	/**
	 * Write close script tag for inline script. The close tag is prefixed with {@link #SCRIPT_CONTENT_SUFFIX}
	 *
	 * @param response
	 * 		the response to write to
	 */
	public static void writeCloseTag(final Response response)
	{
		response.write(SCRIPT_CONTENT_SUFFIX);
		response.write("</script>\n");
	}
}