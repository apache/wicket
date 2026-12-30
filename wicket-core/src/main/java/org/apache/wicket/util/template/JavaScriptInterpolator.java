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
package org.apache.wicket.util.template;

import java.util.Map;
import java.util.Objects;

import org.apache.wicket.ajax.json.JSONFunction;
import org.apache.wicket.util.string.Strings;
import org.apache.wicket.util.string.interpolator.MapVariableInterpolator;
import org.apache.wicket.util.template.JavaScriptScanner.State;

import com.github.openjson.JSONArray;
import com.github.openjson.JSONObject;

/**
 * Interpolates variables into JavaScript, and writes each value for the place it ends up in. The
 * syntax of the variables is the one of {@link MapVariableInterpolator}.
 *
 * @see PackageJavaScriptTemplate
 */
final class JavaScriptInterpolator
{
	private final String template;
	private final Map<String, ?> variables;
	private final StringBuilder output = new StringBuilder();
	private final JavaScriptScanner scanner = new JavaScriptScanner();

	JavaScriptInterpolator(String template, Map<String, ?> variables)
	{
		this.template = template;
		this.variables = variables;
	}

	String interpolate()
	{
		int position = 0;
		while (position < template.length())
		{
			if (template.startsWith("$$", position))
			{
				write("$");
				position += 2;
				continue;
			}

			int end = template.startsWith("${", position) ? template.indexOf('}', position) : -1;
			if (end == -1)
			{
				write(template.substring(position, position + 1));
				position++;
				continue;
			}

			String name = template.substring(position + 2, end);
			Object value = variables.get(name);
			if (value == null)
			{
				write(template.substring(position, end + 1));
			}
			else
			{
				writeValue(name, value, position);
			}
			position = end + 1;
		}
		return output.toString();
	}

	private void write(String script)
	{
		output.append(script);
		script.chars().forEach(c -> scanner.read((char)c));
	}

	private void writeValue(String name, Object value, int position)
	{
		switch (scanner.state())
		{
			case CODE -> writeLiteral(name, value, position);
			case SINGLE_QUOTED, DOUBLE_QUOTED, TEMPLATE_LITERAL -> {
				if (scanner.isEscaped())
				{
					throw refuse(name, position, "it is right after a backslash");
				}
				escape(value, false);
			}
			case LINE_COMMENT, BLOCK_COMMENT -> escape(value, true);
			case REGULAR_EXPRESSION -> throw refuse(name, position, "it is in a regular expression");
			case UNKNOWN -> throw refuse(name, position, "the script before it is ambiguous or " +
				"incomplete, for example because of a slash after a closing brace or at the start " +
				"of a line");
		}
	}

	private void writeLiteral(String name, Object value, int position)
	{
		if (value instanceof JSONFunction)
		{
			write(value.toString());
			return;
		}
		if (scanner.isInWord())
		{
			throw refuse(name, position, "it is part of a word");
		}

		if (value instanceof JSONObject || value instanceof JSONArray)
		{
			writeJson(value.toString());
			return;
		}

		if (value instanceof Boolean || isNumber(value))
		{
			String literal = value.toString();
			if (literal.startsWith("-") && endsWith('-'))
			{
				output.append(' ');
			}
			output.append(literal);
		}
		else
		{
			output.append('"');
			escape(value, false);
			output.append('"');
		}
		scanner.skipLiteral();
	}

	private static boolean isNumber(Object value)
	{
		return value instanceof Number && value.getClass().getName().startsWith("java.");
	}

	private void writeJson(String json)
	{
		for (int i = 0; i < json.length(); i++)
		{
			char c = json.charAt(i);
			boolean inString = scanner.state() == State.DOUBLE_QUOTED && scanner.isEscaped() == false;
			boolean escape = inString && (c == '<' || c == '>' || isUnsafe(json, i));
			write(escape ? unicodeEscape(c) : String.valueOf(c));
		}
		if (scanner.state() == State.CODE)
		{
			scanner.skipLiteral();
		}
	}

	private void escape(Object value, boolean comment)
	{
		String text = Objects.toString(Strings.toString(value), "");
		for (int i = 0; i < text.length(); i++)
		{
			char c = text.charAt(i);
			switch (c)
			{
				case '\\', '\'', '"', '`' -> output.append('\\').append(c);
				case '\n' -> output.append("\\n");
				case '\r' -> output.append("\\r");
				case '\t' -> output.append("\\t");
				default -> {
					if (c == '<' || c == '>' || c == '$' || (c == '{' && endsWith('$')) ||
						(comment && (c == '*' || c == '/')) || isUnsafe(text, i))
					{
						output.append(unicodeEscape(c));
					}
					else
					{
						output.append(c);
					}
				}
			}
		}
		if (text.isEmpty() == false)
		{
			scanner.skipText();
		}
	}

	private static String unicodeEscape(char c)
	{
		return String.format("\\u%04X", (int)c);
	}

	/** Whether the character can end a line, can't be seen, or is not allowed in XML. */
	private static boolean isUnsafe(String text, int index)
	{
		char c = text.charAt(index);
		if (Character.isSurrogate(c))
		{
			int first = Character.isLowSurrogate(c) ? index - 1 : index;
			return first < 0 || Character.charCount(text.codePointAt(first)) == 1;
		}
		return Character.isISOControl(c) || JavaScriptScanner.isLineTerminator(c) || c == '\uFEFF' ||
			c >= '\uFFFE';
	}

	private boolean endsWith(char c)
	{
		return output.length() > 0 && output.charAt(output.length() - 1) == c;
	}

	private IllegalArgumentException refuse(String name, int position, String reason)
	{
		long line = 1 + template.substring(0, position).chars().filter(c -> c == '\n').count();
		return new IllegalArgumentException("The value of ${" + name + "} on line " + line +
			" of the JavaScript template can't be escaped, because " + reason + ".");
	}
}
