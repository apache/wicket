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
package org.apache.wicket.extensions.ajax.markup.html.autocomplete;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.apache.wicket.request.cycle.RequestCycle;
import org.junit.jupiter.api.Test;

/**
 * Tests for {@link AbstractAutoCompleteBehavior}.
 */
class AbstractAutoCompleteBehaviorTest
{
	private static class TestBehavior extends AbstractAutoCompleteBehavior
	{
		private static final long serialVersionUID = 1L;

		TestBehavior(AutoCompleteSettings settings)
		{
			super(settings);
		}

		@Override
		protected void onRequest(String input, RequestCycle requestCycle)
		{
		}
	}

	@Test
	void defaultSettingsKeepLiteralOutput()
	{
		String js = new TestBehavior(new AutoCompleteSettings()).constructSettingsJS();

		assertTrue(js.contains(",parameterName: 'q'"), js);
		assertFalse(js.contains(",className: "), js);
	}

	@Test
	void settingsValuesAreEscapedAsJavaScriptLiterals()
	{
		AutoCompleteSettings settings = new AutoCompleteSettings()
			.setParameterName("q'</script>\n\\")
			.setCssClassName("x'</script>");

		String js = new TestBehavior(settings).constructSettingsJS();

		assertFalse(js.contains("</script>"), js);
		assertFalse(js.contains("\n"), js);
		assertTrue(js.contains(",parameterName: 'q\\'\\u003c/script\\u003e\\n\\\\'"), js);
		assertTrue(js.contains(",className: 'x\\'\\u003c/script\\u003e'"), js);
	}
}
