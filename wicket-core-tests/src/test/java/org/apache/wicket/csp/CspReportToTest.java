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

import static org.apache.wicket.csp.CSPDirective.REPORT_TO;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.apache.wicket.protocol.http.mock.MockHttpServletRequest;
import org.apache.wicket.protocol.http.servlet.ServletWebRequest;
import org.apache.wicket.request.IRequestHandler;
import org.apache.wicket.request.cycle.IRequestCycleListener;
import org.apache.wicket.request.cycle.RequestCycle;
import org.apache.wicket.request.http.WebResponse;
import org.apache.wicket.util.tester.DummyHomePage;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class CspReportToTest extends WicketTestCase
{
	private static final String COLLECTOR = "https://collector.example/reports";

	private ContentSecurityPolicySettings<?> settings;

	@BeforeEach
	void mountPage()
	{
		settings = tester.getApplication().getPageCspSettings();
		tester.getApplication().mountPage("some/page", DummyHomePage.class);
	}

	@Test
	void declaresExternalEndpoint()
	{
		settings.blocking().strict().reportTo("csp", COLLECTOR);

		tester.executeUrl("some/page");

		assertThat(header(CSPHeaderMode.BLOCKING.getHeader())).endsWith("; report-to csp");
		assertEquals("csp=\"https://collector.example/reports\"", header(ReportingEndpoint.HEADER));
	}

	@Test
	void declaresEndpointInsideApplicationRelativeToPage()
	{
		settings.blocking().strict().reportTo("csp", "/reports");

		tester.executeUrl("some/page");

		assertEquals("csp=\"../reports\"", header(ReportingEndpoint.HEADER));
	}

	@Test
	void declaresEndpointsOfBothPolicies()
	{
		settings.blocking().strict().reportTo("csp", COLLECTOR);
		settings.reporting().strict().reportTo("csp", COLLECTOR);

		tester.executeUrl("some/page");
		assertEquals("csp=\"https://collector.example/reports\"", header(ReportingEndpoint.HEADER));

		settings.reporting().reportTo("csp-next", "reports");

		tester.executeUrl("some/page");
		assertEquals("csp=\"https://collector.example/reports\", csp-next=\"../reports\"",
			header(ReportingEndpoint.HEADER));
	}

	@Test
	void keepsEndpointsOfApplication()
	{
		tester.getApplication().getRequestCycleListeners().add(new IRequestCycleListener()
		{
			@Override
			public void onRequestHandlerResolved(RequestCycle cycle, IRequestHandler handler)
			{
				((WebResponse)cycle.getResponse()).setHeader(ReportingEndpoint.HEADER,
					"default=\"https://other.example\"");
			}
		});
		settings.blocking().strict().reportTo("csp", COLLECTOR);

		tester.executeUrl("some/page");

		assertThat(tester.getLastResponse().getHeaders(ReportingEndpoint.HEADER)).containsExactly(
			"default=\"https://other.example\"", "csp=\"https://collector.example/reports\"");
	}

	@Test
	void leavesDeclarationOfNameToApplication()
	{
		settings.blocking().strict().add(REPORT_TO, "default");

		tester.executeUrl("some/page");

		assertThat(header(CSPHeaderMode.BLOCKING.getHeader())).endsWith("; report-to default");
		assertNull(header(ReportingEndpoint.HEADER));
	}

	@Test
	void acceptsReportsToEndpointInsideApplication()
	{
		ReportCSPViolationMapper mapper = new ReportCSPViolationMapper(settings);
		MockHttpServletRequest request = tester.getRequest();
		request.setMethod("POST");
		request.setURL("reports");
		ServletWebRequest report = new ServletWebRequest(request, request.getFilterPrefix());

		settings.blocking().strict().reportTo("csp", "reports");
		assertNotNull(mapper.mapRequest(report));

		settings.blocking().reportTo("csp", COLLECTOR);
		assertNull(mapper.mapRequest(report));
	}

	@Test
	void presetsKeepReportTo()
	{
		CSPHeaderConfiguration configuration = new CSPHeaderConfiguration()
			.reportTo("csp", COLLECTOR);

		assertNotNull(configuration.strict().getReportingEndpoint());
		assertNotNull(configuration.unsafeInline().getReportingEndpoint());
		assertNull(configuration.disabled().getReportingEndpoint());
		assertFalse(configuration.isSet());
	}

	@ParameterizedTest
	@ValueSource(strings = { "", "Csp", "1csp", "csp one", "csp;", "csp=", "\"csp\"", "'none'" })
	void rejectsInvalidName(String name)
	{
		CSPHeaderConfiguration configuration = new CSPHeaderConfiguration();

		assertThrows(IllegalArgumentException.class, () -> configuration.reportTo(name, COLLECTOR));
		assertThrows(IllegalArgumentException.class, () -> configuration.add(REPORT_TO, name));
	}

	@ParameterizedTest
	@ValueSource(strings = { "", "//collector.example", "https://collector.example/\"", "a\\b",
			"https://collector.example/\r\nX: y", "https://collector.example/\u00e9" })
	void rejectsInvalidUri(String uri)
	{
		CSPHeaderConfiguration configuration = new CSPHeaderConfiguration();

		assertThrows(IllegalArgumentException.class, () -> configuration.reportTo("csp", uri));
	}

	private String header(String name)
	{
		return tester.getLastResponse().getHeader(name);
	}
}
