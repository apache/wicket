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

import org.apache.wicket.core.util.string.JavaScriptUtils;
import org.apache.wicket.util.template.JavaScriptTemplate;
import org.apache.wicket.util.template.TextTemplate;
import org.junit.jupiter.api.Test;

/**
 * Test of {@link JavaScriptTemplate}
 */
class JavaScriptTemplateTest
{
	@Test
	void endTagsInInterpolatedValuesCannotCloseTheScriptElement()
	{
		JavaScriptTemplate template = new JavaScriptTemplate(
			new StringTextTemplate("var message = '${message}';"));

		assertEquals(JavaScriptUtils.SCRIPT_OPEN_TAG +
			"var message = '<\\/script><script>alert(1)<\\/script>';" +
			JavaScriptUtils.SCRIPT_CLOSE_TAG,
			template.asString(Map.of("message", "</script><script>alert(1)</script>")));
	}

	@Test
	void endTagsInContentCannotCloseTheScriptElement()
	{
		JavaScriptTemplate template = new JavaScriptTemplate(
			new StringTextTemplate("var message = '</script>';"));

		assertEquals(JavaScriptUtils.SCRIPT_OPEN_TAG + "var message = '<\\/script>';" +
			JavaScriptUtils.SCRIPT_CLOSE_TAG, template.asString());
		assertEquals("var message = '<\\/script>';", template.getString());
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
