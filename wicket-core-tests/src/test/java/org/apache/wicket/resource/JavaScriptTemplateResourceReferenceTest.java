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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;

import org.apache.wicket.mock.MockHomePage;
import org.apache.wicket.model.Model;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.Test;

/**
 * Test of {@link JavaScriptTemplateResourceReference}
 */
class JavaScriptTemplateResourceReferenceTest extends WicketTestCase
{
	@Test
	void servesScriptWithEscapedValues()
	{
		Map<String, Object> variables = new HashMap<>();
		variables.put("name", "'); alert(1); ('");
		JavaScriptTemplateResourceReference reference = new JavaScriptTemplateResourceReference(
			getClass(), "JavaScriptTemplateResourceReferenceTest.js.tmpl", Model.ofMap(variables));
		tester.startPage(MockHomePage.class);

		String url = tester.getRequestCycle().urlFor(reference, null).toString();
		tester.executeUrl(url);

		assertEquals("greet('\\'); alert(1); (\\'');", tester.getLastResponseAsString().trim());
		assertTrue(tester.getLastResponse().getContentType().startsWith("text/javascript"));

		variables.put("name", "O'Hara");
		tester.executeUrl(url);

		assertEquals("greet('O\\'Hara');", tester.getLastResponseAsString().trim());
	}
}
