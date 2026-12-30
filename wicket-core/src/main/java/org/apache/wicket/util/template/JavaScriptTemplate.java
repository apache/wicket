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

import org.apache.wicket.Application;
import org.apache.wicket.resource.ITextResourceCompressor;
import org.apache.wicket.core.util.string.JavaScriptUtils;
import org.apache.wicket.util.string.Strings;


/**
 * Decorates a <code>TextTemplate</code> with JavaScript tags.
 * <p>
 * <b>The result is a &lt;script&gt; element that is meant to be written to the markup as is,
 * without escaping.</b> The values interpolated into the decorated template must be escaped for
 * JavaScript by the code that supplies them, unless it is a {@link PackageJavaScriptTemplate}, which
 * escapes them itself.
 * </p>
 * <p>
 * Every {@code </} in the filled-in template is written as {@code <\/}, so that the content
 * cannot close the &lt;script&gt; element.
 * </p>
 * <p>
 * The element gets no nonce, so the browser blocks it under the default Content Security Policy.
 * Use a {@link org.apache.wicket.markup.head.JavaScriptContentHeaderItem} to write the content
 * with one.
 * </p>
 * 
 * @author Eelco Hillenius
 * @since 1.2.6
 */
public final class JavaScriptTemplate extends TextTemplateDecorator
{
	private static final long serialVersionUID = 1L;

	/**
	 * Constructor.
	 * 
	 * @param textTemplate
	 *            a <code>TextTemplate</code> to decorate
	 */
	public JavaScriptTemplate(TextTemplate textTemplate)
	{
		super(textTemplate);
	}

	/**
	 * @see org.apache.wicket.util.template.TextTemplateDecorator#getBeforeTemplateContents()
	 */
	@Override
	public String getBeforeTemplateContents()
	{
		return JavaScriptUtils.SCRIPT_OPEN_TAG;
	}

	/**
	 * @see org.apache.wicket.util.template.TextTemplateDecorator#getAfterTemplateContents()
	 */
	@Override
	public String getAfterTemplateContents()
	{
		return JavaScriptUtils.SCRIPT_CLOSE_TAG;
	}

	/**
	 * This class decorates another <code>TextTemplate</code> class and so does not allow
	 * interpolation.
	 * 
	 * @param variables
	 *            ignored
	 * @return <code>this</code>, for chaining purposes
	 */
	@Override
	public TextTemplate interpolate(final Map<String, ?> variables)
	{
		return this;
	}

	@Override
	public String asString(Map<String, ?> variables)
	{
		return getBeforeTemplateContents() + neutraliseEndTags(decorated.asString(variables)) +
			getAfterTemplateContents();
	}

	@Override
	public String getString()
	{
		String nonCompressed = neutraliseEndTags(super.getString());

		ITextResourceCompressor compressor = null;
		if (Application.exists())
		{
			compressor = Application.get().getResourceSettings().getJavaScriptCompressor();
		}

		if (compressor != null)
		{
			return compressor.compress(nonCompressed);
		}
		else
		{
			// don't strip the comments
			return nonCompressed;
		}
	}

	private static String neutraliseEndTags(String content)
	{
		return Objects.toString(Strings.replaceAll(content, "</", "<\\/"), null);
	}
}