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
package org.apache.wicket.core.util.template;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;

import org.apache.wicket.core.util.string.CssUtils;
import org.apache.wicket.util.template.CssTemplate;
import org.apache.wicket.util.template.TextTemplate;
import org.junit.jupiter.api.Test;


/**
 * Test of {@link CssTemplate}
 */
class CssTemplateTest
{

	/**
	 * Test that a {@link CssTemplate} can be constructed without problems.
	 * 
	 * @see <a href="https://issues.apache.org/jira/browse/WICKET-3187">WICKET-3187</a>
	 */
	@Test
    void simpleConstructor()
	{
		new CssTemplate(new TextTemplate()
		{
			private static final long serialVersionUID = 1L;

			@Override
			public TextTemplate interpolate(Map<String, ?> variables)
			{
				return this;
			}

			@Override
			public String getString()
			{
				return "";
			}
		});
	}

	@Test
	void endTagsInInterpolatedValuesCannotCloseTheStyleElement()
	{
		CssTemplate template = new CssTemplate(
			new StringTextTemplate("p::after { content: '${content}'; }"));

		assertEquals(CssUtils.INLINE_OPEN_TAG +
			"p::after { content: '<\\/style><script>alert(1)<\\/script>'; }" +
			CssUtils.INLINE_CLOSE_TAG,
			template.asString(Map.of("content", "</style><script>alert(1)</script>")));
	}

	@Test
	void endTagsInContentCannotCloseTheStyleElement()
	{
		CssTemplate template = new CssTemplate(
			new StringTextTemplate("p::after { content: '</style>'; }"));

		assertEquals(CssUtils.INLINE_OPEN_TAG + "p::after { content: '<\\/style>'; }" +
			CssUtils.INLINE_CLOSE_TAG, template.asString());
		assertEquals("p::after { content: '<\\/style>'; }", template.getString());
	}

	private static class StringTextTemplate extends TextTemplate
	{
		private static final long serialVersionUID = 1L;

		private final String content;

		StringTextTemplate(String content)
		{
			this.content = content;
		}

		@Override
		public TextTemplate interpolate(Map<String, ?> variables)
		{
			return this;
		}

		@Override
		public String getString()
		{
			return content;
		}
	}
}
