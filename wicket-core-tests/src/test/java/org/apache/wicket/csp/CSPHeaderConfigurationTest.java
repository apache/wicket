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
package org.apache.wicket.csp;

import static org.apache.wicket.csp.CSPDirective.CHILD_SRC;
import static org.apache.wicket.csp.CSPDirective.FORM_ACTION;
import static org.apache.wicket.csp.CSPDirective.FRAME_ANCESTORS;
import static org.apache.wicket.csp.CSPDirective.FRAME_SRC;
import static org.apache.wicket.csp.CSPDirective.IMG_SRC;
import static org.apache.wicket.csp.CSPDirective.OBJECT_SRC;
import static org.apache.wicket.csp.CSPDirective.REPORT_URI;
import static org.apache.wicket.csp.CSPDirectiveSrcValue.NONCE;
import static org.apache.wicket.csp.CSPDirectiveSrcValue.NONE;
import static org.apache.wicket.csp.CSPDirectiveSrcValue.SELF;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

class CSPHeaderConfigurationTest
{
	private final CSPHeaderConfiguration configuration = new CSPHeaderConfiguration();

	@Test
	void setReplacesTheValuesOfStrict()
	{
		configuration.strict()
			.set(FRAME_ANCESTORS, NONE)
			.set(FORM_ACTION, NONE)
			.set(OBJECT_SRC, "https://plugins.example", "data:");

		assertEquals("'none'", render(FRAME_ANCESTORS));
		assertEquals("'none'", render(FORM_ACTION));
		assertEquals("https://plugins.example data:", render(OBJECT_SRC));
	}

	@Test
	void setAddsADirectiveThatIsNotConfigured()
	{
		configuration.set(IMG_SRC, "data:");

		assertEquals("data:", render(IMG_SRC));
	}

	@Test
	void setSkipsARepeatedValue()
	{
		configuration.set(IMG_SRC, "data:", "data:");

		assertEquals("data:", render(IMG_SRC));
	}

	@Test
	void setAcceptsTheValueTheDirectiveAlreadyHolds()
	{
		configuration.strict()
			.set(FRAME_ANCESTORS, SELF)
			.set(OBJECT_SRC, NONE);

		assertEquals("'self'", render(FRAME_ANCESTORS));
		assertEquals("'none'", render(OBJECT_SRC));
	}

	@Test
	void setWithInvalidValuesKeepsTheDirective()
	{
		configuration.strict();

		assertThrows(IllegalArgumentException.class,
			() -> configuration.set(FRAME_ANCESTORS, new String[0]));
		assertThrows(IllegalArgumentException.class,
			() -> configuration.set(FRAME_ANCESTORS, SELF, NONE));
		assertThrows(IllegalArgumentException.class,
			() -> configuration.set(FRAME_ANCESTORS, NONE, SELF));
		assertThrows(IllegalArgumentException.class,
			() -> configuration.set(FRAME_ANCESTORS, "https://portal.example", "ht tp:"));

		assertEquals("'self'", render(FRAME_ANCESTORS));
	}

	@Test
	void addWithAnInvalidValueKeepsTheConfiguration()
	{
		configuration.add(FRAME_ANCESTORS, SELF)
			.add(REPORT_URI, "https://report.example");

		assertThrows(IllegalArgumentException.class,
			() -> configuration.add(FRAME_ANCESTORS, "https://portal.example", "ht tp:"));
		assertThrows(IllegalArgumentException.class,
			() -> configuration.add(REPORT_URI, "ht tp:"));
		assertThrows(IllegalArgumentException.class,
			() -> configuration.add(CHILD_SRC, "https://child.example", "ht tp:"));

		assertEquals(Set.of(FRAME_ANCESTORS, REPORT_URI), configuration.getDirectives().keySet());
		assertEquals("'self'", render(FRAME_ANCESTORS));
		assertEquals("https://report.example", render(REPORT_URI));
	}

	@Test
	void addWithoutValuesChangesNothing()
	{
		configuration.add(REPORT_URI, "https://report.example")
			.add(REPORT_URI, new String[0])
			.add(CHILD_SRC, new String[0]);

		assertEquals(Set.of(REPORT_URI), configuration.getDirectives().keySet());
		assertEquals("https://report.example", render(REPORT_URI));
	}

	@Test
	void theValuesOfADirectiveCannotBeModified()
	{
		configuration.add(CHILD_SRC, SELF)
			.add(FRAME_SRC, "https://child.example")
			.set(IMG_SRC, SELF)
			.remove(CHILD_SRC);

		configuration.getDirectives().values().forEach(values -> assertThrows(
			UnsupportedOperationException.class, () -> values.add(NONCE)));
	}

	private String render(CSPDirective directive)
	{
		return configuration.getDirectives()
			.get(directive)
			.stream()
			.map(value -> value.render(null, null))
			.collect(Collectors.joining(" "));
	}
}
