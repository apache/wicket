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
import static org.apache.wicket.csp.CSPDirectiveSrcValue.NONE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.function.Consumer;

import org.apache.wicket.Page;
import org.apache.wicket.RuntimeConfigurationType;
import org.apache.wicket.mock.MockApplication;
import org.apache.wicket.protocol.http.WebApplication;
import org.apache.wicket.protocol.http.mock.MockHttpServletResponse;
import org.apache.wicket.request.Url;
import org.apache.wicket.request.resource.ByteArrayResource;
import org.apache.wicket.request.resource.IResource;
import org.apache.wicket.util.tester.DummyHomePage;
import org.apache.wicket.util.tester.WicketTestCase;
import org.apache.wicket.util.tester.WicketTester;
import org.junit.jupiter.api.Test;

class ResourceContentSecurityPolicyTest extends WicketTestCase
{
	private static final String HEADER = "Content-Security-Policy";

	private static final String REPORT_ONLY_HEADER = "Content-Security-Policy-Report-Only";

	@Override
	protected WebApplication newApplication()
	{
		return new MockApplication()
		{
			@Override
			protected void init()
			{
				super.init();
				getResourceCspSettings().blocking().add(DEFAULT_SRC, NONE).reportBack();
			}
		};
	}

	@Test
	void aResourceIsServedWithThePolicyOfTheResources()
	{
		assertEquals("default-src 'none'; report-uri cspviolation", headerOf(file()));
	}

	@Test
	void thePolicyOfThePagesDoesNotReachAResource()
	{
		tester.getApplication().getPageCspSettings().blocking().unsafeInline();

		assertTrue(headerOfAPage().contains("'unsafe-inline'"));
		assertEquals("default-src 'none'; report-uri cspviolation", headerOf(file()));
	}

	@Test
	void disablingThePolicyOfThePagesLeavesTheOneOfTheResources()
	{
		tester.getApplication().getPageCspSettings().blocking().disabled();

		assertNull(headerOfAPage());
		assertNotNull(headerOf(file()));
	}

	@Test
	void disablingThePolicyOfTheResourcesLeavesTheOneOfThePages()
	{
		tester.getApplication().getPageCspSettings().blocking().strict();
		tester.getApplication().getResourceCspSettings().blocking().disabled();

		assertNull(headerOf(file()));
		assertNotNull(headerOfAPage());
	}

	@Test
	void aPolicyThatIsOnlyReportedIsWrittenInTheReportOnlyHeader()
	{
		var settings = tester.getApplication().getResourceCspSettings();
		settings.blocking().disabled();
		settings.reporting().add(DEFAULT_SRC, NONE);

		tester.startResource(file());

		assertNull(tester.getLastResponse().getHeader(HEADER));
		assertEquals("default-src 'none'", tester.getLastResponse().getHeader(REPORT_ONLY_HEADER));
	}

	@Test
	void theFilterLeavesAResourceOut()
	{
		IResource authored = file();
		tester.getApplication()
			.getResourceCspSettings()
			.setProtectedFilter(resource -> resource != authored);

		assertNull(headerOf(authored));
		assertNotNull(headerOf(file()));
	}

	@Test
	void aHeaderTheResourceAddsItselfIsSentNextToTheOneOfTheApplication()
	{
		tester.startResource(new ByteArrayResource("text/html", new byte[0])
		{
			private static final long serialVersionUID = 1L;

			@Override
			protected void configureResponse(ResourceResponse response, Attributes attributes)
			{
				response.getHeaders().addHeader(HEADER, "sandbox");
			}
		});

		MockHttpServletResponse response = tester.getLastResponse();
		assertEquals("default-src 'none'; report-uri cspviolation", response.getHeader(HEADER));
		assertTrue(response.getHeaders(HEADER).toString().contains("sandbox"));
	}

	@Test
	void violationsAreReportedWhileThePolicyOfThePagesIsDisabled()
	{
		tester.getRequest().setMethod("POST");
		tester.getRequest().setUrl(Url.parse("cspviolation"));

		assertTrue(tester.processRequest());
	}

	@Test
	void aWebApplicationServesTheDocumentOfAResourceInASandboxThatOnlyItselfEmbeds()
	{
		assertEquals("default-src 'none'; frame-ancestors 'self'; base-uri 'none'; sandbox",
			headerOfAResourceIn(RuntimeConfigurationType.DEPLOYMENT));
	}

	@Test
	void developmentModeReportsTheViolationsOfResourcesBack()
	{
		assertEquals("default-src 'none'; frame-ancestors 'self'; base-uri 'none'; sandbox; "
			+ "report-uri cspviolation",
			headerOfAResourceIn(RuntimeConfigurationType.DEVELOPMENT));
	}

	@Test
	void scriptsAreAllowedInTheSandboxOfTheDefaultPolicy()
	{
		assertEquals("default-src 'none'; script-src 'unsafe-inline'; frame-ancestors 'self'; "
			+ "base-uri 'none'; sandbox allow-scripts",
			headerOfAResourceIn(RuntimeConfigurationType.DEPLOYMENT,
				settings -> settings.blocking()
					.sandbox(CSPDirectiveSandboxValue.ALLOW_SCRIPTS)
					.add(CSPDirective.SCRIPT_SRC, CSPDirectiveSrcValue.UNSAFE_INLINE)));
	}

	private static IResource file()
	{
		return new ByteArrayResource("text/html", new byte[0]);
	}

	private String headerOf(IResource resource)
	{
		tester.startResource(resource);
		return tester.getLastResponse().getHeader(HEADER);
	}

	private String headerOfAPage()
	{
		tester.startPage(DummyHomePage.class);
		return tester.getLastResponse().getHeader(HEADER);
	}

	private static String headerOfAResourceIn(RuntimeConfigurationType configurationType)
	{
		return headerOfAResourceIn(configurationType, settings -> {
		});
	}

	private static String headerOfAResourceIn(RuntimeConfigurationType configurationType,
		Consumer<ContentSecurityPolicySettings<IResource>> configuration)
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
		});
		try
		{
			configuration.accept(tester.getApplication().getResourceCspSettings());
			tester.startResource(file());
			return tester.getLastResponse().getHeader(HEADER);
		}
		finally
		{
			tester.destroy();
		}
	}
}
