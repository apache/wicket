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
package org.apache.wicket.resource;

import java.util.Locale;
import java.util.Map;

import org.apache.wicket.model.IModel;
import org.apache.wicket.util.template.PackageJavaScriptTemplate;
import org.apache.wicket.util.template.PackageTextTemplate;

/**
 * A {@link TextTemplateResourceReference} to a {@link PackageJavaScriptTemplate}: it serves a
 * script and escapes the variables in it.
 *
 * @since 12.0.0
 */
public class JavaScriptTemplateResourceReference extends TextTemplateResourceReference
{
	private static final long serialVersionUID = 1L;

	/**
	 * Creates a resource reference to a {@link PackageJavaScriptTemplate}.
	 *
	 * @param scope
	 *            the <code>Class</code> to be used for retrieving the classloader for loading the
	 *            template
	 * @param fileName
	 *            the file name
	 * @param variablesModel
	 *            the template variables as a model
	 */
	public JavaScriptTemplateResourceReference(final Class<?> scope, final String fileName,
		IModel<Map<String, Object>> variablesModel)
	{
		this(scope, fileName, PackageTextTemplate.DEFAULT_ENCODING, variablesModel, null, null, null);
	}

	/**
	 * Creates a resource reference to a {@link PackageJavaScriptTemplate}.
	 *
	 * @param scope
	 *            the <code>Class</code> to be used for retrieving the classloader for loading the
	 *            template
	 * @param fileName
	 *            the file name
	 * @param encoding
	 *            the file's encoding, for example, "<code>UTF-8</code>"
	 * @param variablesModel
	 *            the template variables as a model
	 * @param locale
	 *            Preferred locale for the resource
	 * @param style
	 *            Preferred style for the resource
	 * @param variation
	 *            Preferred variation for the resource
	 */
	public JavaScriptTemplateResourceReference(final Class<?> scope, final String fileName,
		final String encoding, IModel<Map<String, Object>> variablesModel, Locale locale,
		String style, String variation)
	{
		super(scope, fileName,
			new PackageJavaScriptTemplate(scope, fileName, style, variation, locale, encoding),
			variablesModel, locale, style, variation);
	}
}
