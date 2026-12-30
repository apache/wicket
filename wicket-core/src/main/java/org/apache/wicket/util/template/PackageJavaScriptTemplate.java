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

import java.util.Locale;
import java.util.Map;

/**
 * A {@link PackageTextTemplate} that contains JavaScript, and that <b>escapes the variables it
 * interpolates</b>. How a value is written depends on where the variable is in the script:
 * <ul>
 * <li>in a string, a template literal or a comment, the value is escaped, so that it can't end
 * it;</li>
 * <li>anywhere else, the value is written as a JavaScript literal: a number or a boolean as is, a
 * {@link com.github.openjson.JSONObject} or {@link com.github.openjson.JSONArray} as JSON, and any
 * other value as a string, with its quotes.</li>
 * </ul>
 * With the template
 *
 * <pre>
 * show('${title}', ${text}, ${count});
 * </pre>
 *
 * the values {@code it's}, {@code </script>} and {@code 3} give
 *
 * <pre>
 * show('it\'s', "\u005Cu003C/script\u005Cu003E", 3);
 * </pre>
 * <p>
 * Don't escape a value before it is interpolated, because it is then escaped twice. A
 * {@link org.apache.wicket.ajax.json.JSONFunction} that is used outside of a string is <b>written
 * as is, without escaping</b>, so it must never contain data that is not trusted.
 * </p>
 * <p>
 * A variable is refused with an {@link IllegalArgumentException} when it is in a regular
 * expression, is part of a word such as {@code item${id}}, follows a backslash, or comes after code
 * that only a full JavaScript parser can tell apart, such as a slash after a closing brace or at the
 * start of a line. This depends on the template and not on the value, so it shows the first time the
 * template is used.
 * </p>
 * <p>
 * Escaping keeps a value from becoming code. It doesn't make a value safe for what the script does
 * with it: a value that the script assigns to {@code innerHTML} is still parsed as markup.
 * </p>
 *
 * @since 12.0.0
 */
public class PackageJavaScriptTemplate extends PackageTextTemplate
{
	private static final long serialVersionUID = 1L;

	/** The content type of the template */
	public static final String CONTENT_TYPE = "text/javascript";

	/**
	 * Constructor.
	 *
	 * @param clazz
	 *            the <code>Class</code> to be used for retrieving the classloader for loading the
	 *            template
	 * @param fileName
	 *            the name of the file, relative to the <code>clazz</code> position
	 */
	public PackageJavaScriptTemplate(final Class<?> clazz, final String fileName)
	{
		super(clazz, fileName, CONTENT_TYPE);
	}

	/**
	 * Constructor.
	 *
	 * @param clazz
	 *            the <code>Class</code> to be used for retrieving the classloader for loading the
	 *            template
	 * @param fileName
	 *            the name of the file, relative to the <code>clazz</code> position
	 * @param style
	 *            Any resource style, such as a skin style (see {@link org.apache.wicket.Session})
	 * @param variation
	 *            The template's variation (of the style)
	 * @param locale
	 *            The locale of the resource to load
	 * @param encoding
	 *            the file's encoding, for example, "<code>UTF-8</code>"
	 */
	public PackageJavaScriptTemplate(final Class<?> clazz, final String fileName, final String style,
		final String variation, final Locale locale, final String encoding)
	{
		super(clazz, fileName, style, variation, locale, CONTENT_TYPE, encoding);
	}

	@Override
	protected String interpolate(String content, Map<String, ?> variables)
	{
		return new JavaScriptInterpolator(content, variables).interpolate();
	}
}
