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
import static org.apache.wicket.csp.CSPDirective.DEFAULT_SRC;
import static org.apache.wicket.csp.CSPDirective.FRAME_SRC;
import static org.apache.wicket.csp.CSPDirective.IMG_SRC;
import static org.apache.wicket.csp.CSPDirective.REPORT_URI;
import static org.apache.wicket.csp.CSPDirective.SANDBOX;
import static org.apache.wicket.csp.CSPDirective.WORKER_SRC;
import static org.apache.wicket.csp.CSPDirectiveSandboxValue.ALLOW_FORMS;
import static org.apache.wicket.csp.CSPDirectiveSandboxValue.EMPTY;
import static org.apache.wicket.csp.CSPDirectiveSrcValue.NONE;
import static org.apache.wicket.csp.CSPDirectiveSrcValue.SELF;
import static org.apache.wicket.csp.CSPDirectiveSrcValue.WILDCARD;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.net.URI;
import java.net.URISyntaxException;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.apache.wicket.mock.MockApplication;
import org.apache.wicket.protocol.http.WebApplication;
import org.apache.wicket.request.cycle.RequestCycle;
import org.apache.wicket.util.tester.DummyHomePage;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ContentSecurityPolicySettingsTest extends WicketTestCase
{
	@Override
	protected WebApplication newApplication()
	{
		return new MockApplication()
		{
			@Override
			protected void init()
			{
				setPageCspSettings(new ContentSecurityPolicySettings(this)
				{
					@Override
					public boolean isEnabled()
					{
						return true;
					}
				});
			}
		};
	}

	@Test
	void testNullSrcInputIsRejected()
	{
		ContentSecurityPolicySettings settings = tester.getApplication().getPageCspSettings();
		Assertions.assertThrows(IllegalArgumentException.class, () -> {
			settings.blocking().add(DEFAULT_SRC, (String) null);
		});
	}

	@Test
	void testEmptySrcInputIsRejected()
	{
		ContentSecurityPolicySettings settings = tester.getApplication().getPageCspSettings();
		Assertions.assertThrows(IllegalArgumentException.class, () -> {
			settings.blocking().add(DEFAULT_SRC, "");
		});
	}

	/**
	 * A value for any of the -src directives can be a number of predefined values (for most of them
	 * you can use {@link CSPDirectiveSrcValue}) or a correct URI.
	 */
	@Test
	void testInvalidSrcInputIsRejected()
	{
		ContentSecurityPolicySettings settings = tester.getApplication().getPageCspSettings();
		Assertions.assertThrows(IllegalArgumentException.class, () -> {
			settings.blocking().add(DEFAULT_SRC, "abc?^()-_\'xyz");
		});
	}

	/**
	 * If {@code 'none'} is used for any of the -src directives, it must be the only value for that
	 * directive.
	 */
	@Test
	void testMultipleSrcInputWithNoneIsRejected1()
	{
		ContentSecurityPolicySettings settings = tester.getApplication().getPageCspSettings();
		Assertions.assertThrows(IllegalArgumentException.class, () -> {
			settings.blocking().add(DEFAULT_SRC, SELF, NONE);
		});
	}

	/**
	 * If {@code 'none'} is used for any of the -src directives, it must be the only value for that
	 * directive.
	 */
	@Test
	void testMultipleSrcInputWithNoneIsRejected2()
	{
		ContentSecurityPolicySettings settings = tester.getApplication().getPageCspSettings();
		Assertions.assertThrows(IllegalArgumentException.class, () -> {
			settings.blocking().add(DEFAULT_SRC, NONE, SELF);
		});
	}

	/**
	 * If {@code *} (asterisk) is used for any of the -src directives, it must be the only value for
	 * that directive.
	 */
	@Test
	void testMultipleSrcInputWithStarIsRejected1()
	{
		ContentSecurityPolicySettings settings = tester.getApplication().getPageCspSettings();
		settings.blocking().add(DEFAULT_SRC, SELF);
		Assertions.assertThrows(IllegalArgumentException.class, () -> {
			settings.blocking().add(DEFAULT_SRC, WILDCARD);
		});
	}

	/**
	 * If {@code *} (asterisk) is used for any of the -src directives, it must be the only value for
	 * that directive.
	 */
	@Test
	void testMultipleSrcInputWithStarIsRejected2()
	{
		ContentSecurityPolicySettings settings = tester.getApplication().getPageCspSettings();
		settings.blocking().add(DEFAULT_SRC, WILDCARD);
		Assertions.assertThrows(IllegalArgumentException.class, () -> {
			settings.blocking().add(DEFAULT_SRC, SELF);
		});
	}

	@Test
	void testWrongSrcInputIsRejected()
	{
		ContentSecurityPolicySettings settings = tester.getApplication().getPageCspSettings();
		Assertions.assertThrows(IllegalArgumentException.class, () -> {
			settings.blocking().add(DEFAULT_SRC, ALLOW_FORMS);
		});
	}

	@Test
	void testWrongSandboxInputIsRejected()
	{
		ContentSecurityPolicySettings settings = tester.getApplication().getPageCspSettings();
		Assertions.assertThrows(IllegalArgumentException.class, () -> {
			settings.blocking().add(SANDBOX, SELF);
		});
	}

	@Test
	void testNullSandboxInputIsRejected()
	{
		ContentSecurityPolicySettings settings = tester.getApplication().getPageCspSettings();
		Assertions.assertThrows(IllegalArgumentException.class, () -> {
			settings.blocking().add(SANDBOX, (String) null);
		});
	}

	@Test
	void testEmptySandboxInputIsAccepted()
	{
		ContentSecurityPolicySettings settings = tester.getApplication().getPageCspSettings();
		settings.blocking().add(SANDBOX, CSPDirectiveSandboxValue.EMPTY);
	}

	@Test
	void testInvalidSandboxInputIsRejected()
	{
		ContentSecurityPolicySettings settings = tester.getApplication().getPageCspSettings();
		Assertions.assertThrows(IllegalArgumentException.class, () -> {
			settings.blocking().add(SANDBOX, "abcxyz");
		});
	}

	@Test
	void testMultipleSandboxInputWithEmptyStringIsRejected1()
	{
		ContentSecurityPolicySettings settings = tester.getApplication().getPageCspSettings();
		settings.blocking().add(SANDBOX, ALLOW_FORMS);
		Assertions.assertThrows(IllegalArgumentException.class, () -> {
			settings.blocking().add(SANDBOX, EMPTY);
		});
	}

	@Test
	void testMultipleSandboxInputWithEmptyStringIsRejected2()
	{
		ContentSecurityPolicySettings settings = tester.getApplication().getPageCspSettings();
		settings.blocking().add(SANDBOX, EMPTY);
		Assertions.assertThrows(IllegalArgumentException.class, () -> {
			settings.blocking().add(SANDBOX, ALLOW_FORMS);
		});
	}

	@Test
	void testNullReportUriInputIsRejected()
	{
		ContentSecurityPolicySettings settings = tester.getApplication().getPageCspSettings();
		Assertions.assertThrows(IllegalArgumentException.class, () -> {
			settings.blocking().add(REPORT_URI, (String) null);
		});
	}

	@Test
	void testEmptyReportUriInputIsRejected()
	{
		ContentSecurityPolicySettings settings = tester.getApplication().getPageCspSettings();
		Assertions.assertThrows(IllegalArgumentException.class, () -> {
			settings.blocking().add(REPORT_URI, "");
		});
	}

	@Test
	void testInvalidReportUriInputIsRejected()
	{
		ContentSecurityPolicySettings settings = tester.getApplication().getPageCspSettings();
		Assertions.assertThrows(IllegalArgumentException.class, () -> {
			settings.blocking().add(REPORT_URI, "abc?^()-_\'xyz");
		});
	}

	@Test
	void testAllCSPSrcDefaultEnumsAreSetCorrectly() throws NoSuchAlgorithmException
	{
		ContentSecurityPolicySettings settings = tester.getApplication().getPageCspSettings();

		final int cspDirectiveCount = CSPDirective.values().length;
		final int cspDirectiveSrcValueCount = CSPDirectiveSrcValue.values().length;
		for (int i = 0; i < Math.max(cspDirectiveCount, cspDirectiveSrcValueCount); i++)
		{
			final CSPDirective cspDirective = CSPDirective.values()[i % cspDirectiveCount];
			// FRAME-SRC wordt al gezet door de aanroep voor CHILD-SRC
			if (!FRAME_SRC.equals(cspDirective) && cspDirective.getValue().endsWith("-src"))
			{
				final CSPDirectiveSrcValue cspDirectiveValue =
					CSPDirectiveSrcValue.values()[i % cspDirectiveSrcValueCount];
				settings.blocking().add(cspDirective, cspDirectiveValue);

				settings.reporting().add(cspDirective, cspDirectiveValue);
			}
		}

		List<String> headerErrors = checkHeaders();

		if (!headerErrors.isEmpty())
		{
			Assertions.fail(headerErrors.toString());
		}
	}

	@Test
	void testCSPReportUriDirectiveSetCorrectly()
	{
		ContentSecurityPolicySettings settings = tester.getApplication().getPageCspSettings();
		settings.blocking().add(REPORT_URI, "http://report.example.com");
		settings.reporting().add(REPORT_URI, "/example-report-uri");

		List<String> headerErrors = checkHeaders();

		if (!headerErrors.isEmpty())
		{
			Assertions.fail(headerErrors.toString());
		}
	}

	@Test
	void testCSPSandboxDirectiveSetCorrectly()
	{
		ContentSecurityPolicySettings settings = tester.getApplication().getPageCspSettings();
		final int cspSandboxDirectiveValueCount = CSPDirectiveSandboxValue.values().length;
		for (int i = 0; i < cspSandboxDirectiveValueCount; i++)
		{
			final CSPDirectiveSandboxValue cspDirectiveValue = CSPDirectiveSandboxValue.values()[i];
			if (cspDirectiveValue.equals(CSPDirectiveSandboxValue.EMPTY))
				continue;

			settings.blocking().add(SANDBOX, cspDirectiveValue);
			settings.reporting().add(SANDBOX, cspDirectiveValue);
		}

		List<String> headerErrors = checkHeaders();

		if (!headerErrors.isEmpty())
		{
			Assertions.fail(headerErrors.toString());
		}
	}

	/**
	 * Not all browsers support child-src and still expect frame-src. This test asserts that
	 * frame-src is added when child-src is added.
	 */
	@Test
	void testChildSrcDirectiveAlsoSetsFrameSrcDirective()
	{
		ContentSecurityPolicySettings settings = tester.getApplication().getPageCspSettings();
		settings.blocking().add(CHILD_SRC, SELF);
		settings.reporting().add(CHILD_SRC, SELF);
		List<String> headerErrors = checkHeaders();

		if (!headerErrors.isEmpty())
		{
			Assertions.fail(headerErrors.toString());
		}
	}

	@Test
	void testChildIsClonedIntoFrame()
	{
		ContentSecurityPolicySettings settings = tester.getApplication().getPageCspSettings();
		settings.blocking().add(CHILD_SRC, SELF);

		tester.startPage(DummyHomePage.class);
		String childSrc = renderDirective(settings.blocking().getDirectives().get(CHILD_SRC),
			settings, tester.getRequestCycle());
		String frameSrc = renderDirective(settings.blocking().getDirectives().get(FRAME_SRC),
			settings, tester.getRequestCycle());
		assertEquals("'self'", childSrc);
		assertEquals(childSrc, frameSrc);

		settings.blocking().add(CHILD_SRC, "https://wicket.apache.org");
		childSrc = renderDirective(settings.blocking().getDirectives().get(CHILD_SRC), settings,
			tester.getRequestCycle());
		frameSrc = renderDirective(settings.blocking().getDirectives().get(FRAME_SRC), settings,
			tester.getRequestCycle());
		assertEquals("'self' https://wicket.apache.org", childSrc);
		assertEquals(childSrc, frameSrc);
	}

	@Test
	void testRemoveChildSrcAlsoRemovesTheFrameSrcCopy()
	{
		ContentSecurityPolicySettings settings = tester.getApplication().getPageCspSettings();
		settings.blocking().strict().remove(CHILD_SRC);

		String header = blockingHeader();
		assertNull(headerDirective(header, "child-src"));
		assertNull(headerDirective(header, "frame-src"));
		assertEquals("'self'", headerDirective(header, "img-src"));
	}

	@Test
	void testRemoveChildSrcKeepsFrameSrcValuesAddedAfterIt()
	{
		ContentSecurityPolicySettings settings = tester.getApplication().getPageCspSettings();
		settings.blocking().strict().add(FRAME_SRC, "https://wicket.apache.org").remove(CHILD_SRC);

		String header = blockingHeader();
		assertNull(headerDirective(header, "child-src"));
		assertEquals("https://wicket.apache.org", headerDirective(header, "frame-src"));
	}

	@Test
	void testRemoveChildSrcKeepsFrameSrcSetBeforeIt()
	{
		ContentSecurityPolicySettings settings = tester.getApplication().getPageCspSettings();
		settings.blocking()
			.clear()
			.add(FRAME_SRC, "https://wicket.apache.org")
			.add(CHILD_SRC, SELF)
			.remove(CHILD_SRC);

		String header = blockingHeader();
		assertNull(headerDirective(header, "child-src"));
		assertEquals("https://wicket.apache.org", headerDirective(header, "frame-src"));
	}

	@Test
	void testRemoveChildSrcWithoutFrameSrc()
	{
		ContentSecurityPolicySettings settings = tester.getApplication().getPageCspSettings();
		settings.blocking().strict().remove(FRAME_SRC).remove(CHILD_SRC);

		String header = blockingHeader();
		assertNull(headerDirective(header, "child-src"));
		assertNull(headerDirective(header, "frame-src"));
		assertEquals("'self'", headerDirective(header, "img-src"));
	}

	@Test
	void testRemoveChildSrcKeepsFrameSrcCopyOfAnotherDirective()
	{
		ContentSecurityPolicySettings settings = tester.getApplication().getPageCspSettings();
		CSPHeaderConfiguration blocking = settings.blocking();
		blocking.strict().add(IMG_SRC, "https://wicket.apache.org");
		blocking.add(FRAME_SRC, new ClonedCSPValue(blocking, IMG_SRC)).remove(CHILD_SRC);

		String header = blockingHeader();
		assertNull(headerDirective(header, "child-src"));
		assertEquals("'self' https://wicket.apache.org", headerDirective(header, "frame-src"));
	}

	@Test
	void testRemoveChildSrcKeepsFrameSrcCopyOfChildSrcOfAnotherConfiguration()
	{
		ContentSecurityPolicySettings settings = tester.getApplication().getPageCspSettings();
		CSPHeaderConfiguration other = new CSPHeaderConfiguration().add(CHILD_SRC,
			"https://wicket.apache.org");
		settings.blocking()
			.strict()
			.add(FRAME_SRC, new ClonedCSPValue(other, CHILD_SRC))
			.remove(CHILD_SRC);

		String header = blockingHeader();
		assertNull(headerDirective(header, "child-src"));
		assertEquals("https://wicket.apache.org", headerDirective(header, "frame-src"));
	}

	@Test
	void testRemoveFrameSrcLeavesChildSrc()
	{
		ContentSecurityPolicySettings settings = tester.getApplication().getPageCspSettings();
		settings.blocking().strict().remove(FRAME_SRC);

		String header = blockingHeader();
		assertEquals("'self'", headerDirective(header, "child-src"));
		assertNull(headerDirective(header, "frame-src"));
	}

	@Test
	void testChildSrcAddedAfterRemoveIsCopiedIntoFrameSrcAgain()
	{
		ContentSecurityPolicySettings settings = tester.getApplication().getPageCspSettings();
		settings.blocking().strict().remove(CHILD_SRC).add(CHILD_SRC, "https://wicket.apache.org");

		String header = blockingHeader();
		assertEquals("https://wicket.apache.org", headerDirective(header, "child-src"));
		assertEquals("https://wicket.apache.org", headerDirective(header, "frame-src"));
	}

	@Test
	void testChildSrcAddedAfterRemoveIsNotCopiedIntoExplicitFrameSrc()
	{
		ContentSecurityPolicySettings settings = tester.getApplication().getPageCspSettings();
		settings.blocking()
			.strict()
			.add(FRAME_SRC, "https://wicket.apache.org")
			.remove(CHILD_SRC)
			.add(CHILD_SRC, "https://www.apache.org");

		String header = blockingHeader();
		assertEquals("https://www.apache.org", headerDirective(header, "child-src"));
		assertEquals("https://wicket.apache.org", headerDirective(header, "frame-src"));
	}

	@Test
	void testRemoveDirectiveRemovesItsCopiesFromOtherDirectives()
	{
		ContentSecurityPolicySettings settings = tester.getApplication().getPageCspSettings();
		CSPHeaderConfiguration blocking = settings.blocking();
		blocking.strict().add(WORKER_SRC, new ClonedCSPValue(blocking, IMG_SRC)).remove(IMG_SRC);

		String header = blockingHeader();
		assertNull(headerDirective(header, "img-src"));
		assertNull(headerDirective(header, "worker-src"));
	}

	@ParameterizedTest
	@ValueSource(strings = {"blob", "data", "mediastream", "filesystem", "https"})
	void testConstantValues_whenValidConstant_acceptedByConfigurer(String source)
	{
	    // Arrange
	    final var settings = tester.getApplication().getPageCspSettings();
		settings.blocking().add(IMG_SRC, source + ":");

	    // Act
		tester.startPage(DummyHomePage.class);

	    //Assert
		final var imgSrc = renderDirective(settings.blocking().getDirectives().get(IMG_SRC),
				settings, tester.getRequestCycle());
		assertEquals(source + ":", imgSrc);
	}

	@ParameterizedTest
	@ValueSource(strings = {"foo", "datadata", "blob2", "random", "*"})
	void testConstantValues_whenInvalidConstant_acceptedByConfigurer(String source)
	{
	    // Arrange
	    final var settings = tester.getApplication().getPageCspSettings().blocking();
		// Act
		assertThrows(IllegalArgumentException.class, () -> settings.add(IMG_SRC, source + ":"));
	}


	private String blockingHeader()
	{
		tester.executeUrl("/");
		return tester.getLastResponse().getHeader(CSPHeaderMode.BLOCKING.getHeader());
	}

	private String headerDirective(String header, String name)
	{
		return Stream.of(header.split("; "))
			.filter(directive -> directive.startsWith(name + " "))
			.map(directive -> directive.substring(name.length() + 1))
			.findFirst()
			.orElse(null);
	}

	private String renderDirective(List<CSPRenderable> values,
		ContentSecurityPolicySettings settings, RequestCycle cycle)
	{
		return values.stream().map(r -> r.render(settings, cycle)).collect(Collectors.joining(" "));
	}

	private List<String> checkHeaders()
	{
		List<String> headerErrors = new ArrayList<>();
		tester.executeUrl("/");
		String cspHeaderValue =
			tester.getLastResponse().getHeader(CSPHeaderMode.BLOCKING.getHeader());
		String cspReportingHeaderValue =
			tester.getLastResponse().getHeader(CSPHeaderMode.REPORT_ONLY.getHeader());

		if (cspHeaderValue == null)
		{
			headerErrors.add(String.format("Header %s expected but either not present or empty",
				CSPHeaderMode.BLOCKING.getHeader()));
		}
		if (cspReportingHeaderValue == null)
		{
			headerErrors.add(String.format("Header %s expected but either not present or empty",
				CSPHeaderMode.REPORT_ONLY.getHeader()));
		}

		if (!headerErrors.isEmpty())
		{
			return headerErrors;
		}

		List<String> headerValueErrors = new ArrayList<>();
		List<String> blockingHeaderValueErrors = checkCSPHeaderValues(cspHeaderValue);
		List<String> reportingHeaderValueErrors = checkCSPHeaderValues(cspReportingHeaderValue);

		if (!blockingHeaderValueErrors.isEmpty())
		{
			headerValueErrors.add("Blocking-mode CSP header value issues: "
				+ blockingHeaderValueErrors.stream().collect(Collectors.joining("; ")) + ".");
		}
		if (!reportingHeaderValueErrors.isEmpty())
		{
			headerValueErrors.add("Reporting-mode CSP header value issues: "
				+ reportingHeaderValueErrors.stream().collect(Collectors.joining("; ")) + ".");
		}
		return headerValueErrors;
	}

	private List<String> checkCSPHeaderValues(String cspHeaderValue)
	{
		Set<String> directiveValues = Stream.of(CSPDirective.values())
			.map(CSPDirective::getValue)
			.collect(Collectors.toSet());
		Set<String> directiveSrcValues = Stream.of(CSPDirectiveSrcValue.values())
			.map(CSPDirectiveSrcValue::getValue)
			.collect(Collectors.toSet());
		Set<String> directiveSandboxValues = Stream.of(CSPDirectiveSandboxValue.values())
			.map(CSPDirectiveSandboxValue::getValue)
			.collect(Collectors.toSet());

		final List<String> errors = new ArrayList<>();
		String[] directives = cspHeaderValue.split(";");
		boolean hasChildSrc = false, hasFrameSrc = false;
		for (String directive : directives)
		{
			directive = directive.trim();
			String[] values = directive.split("\\s");
			String directiveName = values[0];
			if (!directiveValues.contains(directiveName))
			{
				errors.add(
					String.format("Directive %s is not a valid directive name", directiveName));
			}
			else
			{
				if (CSPDirective.fromValue(directiveName).equals(FRAME_SRC))
				{
					hasFrameSrc = true;
				}
				if (CSPDirective.fromValue(directiveName).equals(CHILD_SRC))
				{
					hasChildSrc = true;
				}
				for (int i = 1; i < values.length; i++)
				{
					final String trimmedValue = values[i].trim();
					final boolean isValidDefaultSrcValue =
						directiveSrcValues.contains(trimmedValue);
					final boolean isValidDefaultSandboxValue =
						directiveSandboxValues.contains(trimmedValue);
					if (!(isValidDefaultSrcValue || isValidDefaultSandboxValue
						|| isValidDirectiveValue(trimmedValue)))
					{
						errors.add(
							String.format("Value %s is not a valid directive value", trimmedValue));
					}
				}
			}
		}

		if (hasFrameSrc != hasChildSrc)
		{
			String presentDirective = hasFrameSrc ? FRAME_SRC.getValue() : CHILD_SRC.getValue();
			String notPresentDirective = !hasFrameSrc ? FRAME_SRC.getValue() : CHILD_SRC.getValue();
			errors.add(String.format("Directive %s present without directive %s for fallback",
				presentDirective, notPresentDirective));
		}

		return errors;
	}

	// @see: http://content-security-policy.com/#source_list
	private boolean isValidDirectiveValue(String directiveValue)
	{
		if ("*".equals(directiveValue))
			return true;
		else if ("data:".equals(directiveValue) || "https:".equals(directiveValue))
			return true;

		// strip off "*." for "*.example.com" so we can check "example.com" to be a valid
		// URI.
		if (directiveValue.startsWith("*."))
			directiveValue = directiveValue.substring(2);
		try
		{
			new URI(directiveValue);
			return true;
		}
		catch (URISyntaxException ignored)
		{
			// fall through
		}

		return false;
	}
}
