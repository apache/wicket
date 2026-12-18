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

import static org.apache.wicket.csp.CSPDirective.DEFAULT_SRC;
import static org.apache.wicket.csp.CSPDirective.REPORT_URI;
import static org.apache.wicket.csp.CSPHeaderConfiguration.CSP_VIOLATION_REPORTING_URI;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import org.apache.wicket.Page;
import org.apache.wicket.RuntimeConfigurationType;
import org.apache.wicket.protocol.http.WebApplication;
import org.apache.wicket.util.tester.DummyHomePage;
import org.apache.wicket.util.tester.WicketTester;
import org.junit.jupiter.api.Test;

class CspReportUriTest
{
	private static final String COLLECTOR = "https://collector.example/report";

	@Test
	void developmentModeReportsViolationsBack()
	{
		Map<CSPDirective, List<CSPRenderable>> directives = blockingDirectives(
			RuntimeConfigurationType.DEVELOPMENT, blocking -> {
			});

		assertEquals(List.of(CSP_VIOLATION_REPORTING_URI), reportUris(directives));
		assertTrue(directives.containsKey(DEFAULT_SRC), directives.toString());
	}

	@Test
	void deploymentModeDoesNotReportViolationsBack()
	{
		Map<CSPDirective, List<CSPRenderable>> directives = blockingDirectives(
			RuntimeConfigurationType.DEPLOYMENT, blocking -> {
			});

		assertFalse(directives.containsKey(REPORT_URI), directives.toString());
		assertTrue(directives.containsKey(DEFAULT_SRC), directives.toString());
	}

	@Test
	void developmentModeKeepsReportingWhenInitSelectsPreset()
	{
		Map<CSPDirective, List<CSPRenderable>> directives = blockingDirectives(
			RuntimeConfigurationType.DEVELOPMENT, CSPHeaderConfiguration::unsafeInline);

		assertEquals(List.of(CSP_VIOLATION_REPORTING_URI), reportUris(directives));
	}

	@Test
	void developmentModeLetsInitReportBackElsewhere()
	{
		Map<CSPDirective, List<CSPRenderable>> directives = blockingDirectives(
			RuntimeConfigurationType.DEVELOPMENT,
			blocking -> blocking.strict().reportBackAt("my-endpoint"));

		assertEquals(List.of("my-endpoint"), reportUris(directives));
	}

	@Test
	void developmentModeLetsInitReportToCollector()
	{
		Map<CSPDirective, List<CSPRenderable>> directives = blockingDirectives(
			RuntimeConfigurationType.DEVELOPMENT, blocking -> blocking.add(REPORT_URI, COLLECTOR));

		assertEquals(List.of(COLLECTOR), reportUris(directives));
	}

	@Test
	void strictKeepsReportUri()
	{
		CSPHeaderConfiguration configuration = new CSPHeaderConfiguration().reportBack().strict();

		assertEquals(List.of(CSP_VIOLATION_REPORTING_URI), reportUris(configuration.getDirectives()));
		assertEquals(CSP_VIOLATION_REPORTING_URI, configuration.getReportUriMountPath());
	}

	@Test
	void unsafeInlineKeepsReportUri()
	{
		CSPHeaderConfiguration configuration = new CSPHeaderConfiguration().reportBack()
			.unsafeInline();

		assertEquals(List.of(CSP_VIOLATION_REPORTING_URI), reportUris(configuration.getDirectives()));
	}

	@Test
	void clearRemovesReportUri()
	{
		CSPHeaderConfiguration configuration = new CSPHeaderConfiguration().strict()
			.reportBack()
			.clear();

		assertFalse(configuration.isSet());
		assertNull(configuration.getReportUriMountPath());
	}

	@Test
	void disabledRemovesReportUri()
	{
		CSPHeaderConfiguration configuration = new CSPHeaderConfiguration().strict()
			.reportBack()
			.disabled();

		assertFalse(configuration.isSet());
		assertNull(configuration.getReportUriMountPath());
	}

	@Test
	void reportBackReplacesReportUri()
	{
		CSPHeaderConfiguration configuration = new CSPHeaderConfiguration()
			.add(REPORT_URI, COLLECTOR)
			.reportBack();

		assertEquals(List.of(CSP_VIOLATION_REPORTING_URI), reportUris(configuration.getDirectives()));
		assertEquals(CSP_VIOLATION_REPORTING_URI, configuration.getReportUriMountPath());
	}

	@Test
	void addReplacesReportUri()
	{
		CSPHeaderConfiguration configuration = new CSPHeaderConfiguration().reportBack()
			.add(REPORT_URI, COLLECTOR);

		assertEquals(List.of(COLLECTOR), reportUris(configuration.getDirectives()));
		assertNull(configuration.getReportUriMountPath());
	}

	@Test
	void addRejectsTwoReportUrisAtOnce()
	{
		CSPHeaderConfiguration configuration = new CSPHeaderConfiguration();

		assertThrows(IllegalArgumentException.class,
			() -> configuration.add(REPORT_URI, COLLECTOR, "https://other.example/report"));
	}

	private static List<String> reportUris(Map<CSPDirective, List<CSPRenderable>> directives)
	{
		return directives.getOrDefault(REPORT_URI, List.of())
			.stream()
			.map(Object::toString)
			.toList();
	}

	private static Map<CSPDirective, List<CSPRenderable>> blockingDirectives(
		RuntimeConfigurationType configurationType, Consumer<CSPHeaderConfiguration> configureInInit)
	{
		WicketTester tester = new WicketTester(new WebApplication()
		{
			@Override
			public Class<? extends Page> getHomePage()
			{
				return DummyHomePage.class;
			}

			@Override
			public RuntimeConfigurationType getConfigurationType()
			{
				return configurationType;
			}

			@Override
			protected void init()
			{
				super.init();
				configureInInit.accept(getPageCspSettings().blocking());
			}
		});
		try
		{
			return Map.copyOf(tester.getApplication().getPageCspSettings().blocking().getDirectives());
		}
		finally
		{
			tester.destroy();
		}
	}
}
