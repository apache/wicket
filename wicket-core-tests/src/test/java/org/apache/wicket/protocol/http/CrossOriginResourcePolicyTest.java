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
package org.apache.wicket.protocol.http;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.wicket.ajax.WicketAjaxJQueryResourceReference;
import org.apache.wicket.protocol.http.CrossOriginResourcePolicyConfiguration.CorpMode;
import org.apache.wicket.protocol.http.mock.MockHttpServletResponse;
import org.apache.wicket.protocol.http.servlet.ServletWebRequest;
import org.apache.wicket.protocol.http.servlet.ServletWebResponse;
import org.apache.wicket.request.http.WebResponse;
import org.apache.wicket.request.resource.ByteArrayResource;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests the {@code Cross-Origin-Resource-Policy} header that {@link ServletWebResponse} sets for a
 * {@link CrossOriginResourcePolicyConfiguration}, and the one of a resource that replaces it.
 */
class CrossOriginResourcePolicyTest extends WicketTestCase
{
	private static final String HEADER = "Cross-Origin-Resource-Policy";

	@TempDir
	Path directory;

	@BeforeEach
	void startPage() throws Exception
	{
		Path file = Files.writeString(directory.resolve("a.txt"), "a");
		tester.startPage(new ContentTypeOptionsPage(file.toFile()));
	}

	@Test
	void pageIsSameSiteByDefault()
	{
		assertPolicy("same-site");
	}

	@ParameterizedTest
	@ValueSource(strings = { "ajax", "resource", "withoutType", "download", "text", "empty",
			"reset", "notFound", "redirect" })
	void responseToALinkIsSameSiteByDefault(String link)
	{
		tester.clickLink(link);

		assertPolicy("same-site");
	}

	@Test
	void redirectIsSameSiteByDefault()
	{
		tester.clickLink("redirect");

		List<MockHttpServletResponse> previous = tester.getPreviousResponses();
		MockHttpServletResponse redirect = previous.get(previous.size() - 2);
		assertEquals(HttpServletResponse.SC_MOVED_TEMPORARILY, redirect.getStatus());
		assertEquals("same-site", redirect.getHeader(HEADER));
	}

	@Test
	void errorPageIsSameSiteByDefault()
	{
		tester.setExposeExceptions(false);
		tester.clickLink("failure");

		assertEquals(HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
			tester.getLastResponse().getStatus());
		assertPolicy("same-site");
	}

	@Test
	void notModifiedPackageResourceIsSameSiteByDefault()
	{
		Instant nextWeek = Instant.now().plus(7, ChronoUnit.DAYS);
		tester.getRequest().addDateHeader("If-Modified-Since", nextWeek.toEpochMilli());
		tester.startResourceReference(WicketAjaxJQueryResourceReference.get());

		assertEquals(HttpServletResponse.SC_NOT_MODIFIED, tester.getLastResponse().getStatus());
		assertPolicy("same-site");
	}

	@ParameterizedTest
	@CsvSource({ "SAME_ORIGIN,same-origin", "SAME_SITE,same-site", "CROSS_ORIGIN,cross-origin",
			"DISABLED," })
	void modeDecidesTheHeader(CorpMode mode, String value)
	{
		getConfiguration().setMode(mode);

		// WicketTester creates the response of a request when the request before it ends
		tester.startResource(ContentTypeOptionsPage.TEXT);
		tester.startResource(ContentTypeOptionsPage.TEXT);

		assertPolicy(value);
		assertEquals(ContentTypeOptionsConfiguration.NOSNIFF, tester.getLastResponse()
			.getHeader(ContentTypeOptionsConfiguration.HEADER_NAME));
	}

	@Test
	void isSetWithoutContentTypeOptions()
	{
		tester.getApplication().getSecuritySettings()
			.getContentTypeOptionsConfiguration().setEnabled(false);

		tester.startResource(ContentTypeOptionsPage.TEXT);
		tester.startResource(ContentTypeOptionsPage.TEXT);

		assertPolicy("same-site");
		assertNull(tester.getLastResponse()
			.getHeader(ContentTypeOptionsConfiguration.HEADER_NAME));

		MockHttpServletResponse servletResponse = new MockHttpServletResponse(tester.getRequest());
		newServletWebResponse(servletResponse).reset();
		assertEquals("same-site", servletResponse.getHeader(HEADER));
		assertNull(servletResponse.getHeader(ContentTypeOptionsConfiguration.HEADER_NAME));
	}

	@Test
	void modeIsRequired()
	{
		getConfiguration().setMode(CorpMode.SAME_ORIGIN);

		assertThrows(IllegalArgumentException.class, () -> getConfiguration().setMode(null));

		assertEquals(CorpMode.SAME_ORIGIN, getConfiguration().getMode());
		tester.startResource(ContentTypeOptionsPage.TEXT);
		tester.startResource(ContentTypeOptionsPage.TEXT);
		assertPolicy("same-origin");
	}

	@Test
	void resetRestoresTheValueOfTheMode()
	{
		MockHttpServletResponse servletResponse = new MockHttpServletResponse(tester.getRequest());
		ServletWebResponse response = newServletWebResponse(servletResponse);

		response.setHeader(HEADER, "cross-origin");
		response.reset();
		assertEquals("same-site", servletResponse.getHeader(HEADER));

		getConfiguration().setMode(CorpMode.DISABLED);
		response.reset();
		assertNull(servletResponse.getHeader(HEADER));
		assertEquals(ContentTypeOptionsConfiguration.NOSNIFF,
			servletResponse.getHeader(ContentTypeOptionsConfiguration.HEADER_NAME));
	}

	@Test
	void valueOfAFilterIsKeptAlsoAfterAReset()
	{
		MockHttpServletResponse servletResponse = new MockHttpServletResponse(tester.getRequest());
		servletResponse.setHeader(HEADER, "same-origin");

		ServletWebResponse response = newServletWebResponse(servletResponse);
		assertEquals("same-origin", servletResponse.getHeader(HEADER));

		response.setHeader(HEADER, "cross-origin");
		response.reset();
		assertEquals("same-origin", servletResponse.getHeader(HEADER));
	}

	@Test
	void valueOfAFilterIsKeptWhenWicketDoesNotSetTheHeader()
	{
		MockHttpServletResponse servletResponse = new MockHttpServletResponse(tester.getRequest());
		servletResponse.setHeader(HEADER, "same-origin");
		getConfiguration().setMode(CorpMode.DISABLED);

		ServletWebResponse response = newServletWebResponse(servletResponse);
		assertEquals("same-origin", servletResponse.getHeader(HEADER));

		response.reset();
		assertEquals("same-origin", servletResponse.getHeader(HEADER));
	}

	@ParameterizedTest
	@CsvSource({ HEADER + ",cross-origin", "cross-origin-resource-policy,same-origin" })
	void resourceReplacesTheHeader(String name, String value)
	{
		tester.startResource(new Image(name, value));

		assertEquals(HttpServletResponse.SC_OK, tester.getLastResponse().getStatus());
		assertOnlyPolicy(value);
	}

	@Test
	void resourceThatIsNotModifiedReplacesTheHeader()
	{
		Instant nextWeek = Instant.now().plus(7, ChronoUnit.DAYS);
		tester.getRequest().addDateHeader("If-Modified-Since", nextWeek.toEpochMilli());
		tester.startResource(new Image(HEADER, "cross-origin"));

		assertEquals(HttpServletResponse.SC_NOT_MODIFIED, tester.getLastResponse().getStatus());
		assertOnlyPolicy("cross-origin");
	}

	@Test
	void resourceWithAnErrorReplacesTheHeader()
	{
		tester.startResource(new Image(HEADER, "cross-origin")
		{
			private static final long serialVersionUID = 1L;

			@Override
			protected ResourceResponse newResourceResponse(Attributes attributes)
			{
				return super.newResourceResponse(attributes)
					.setError(HttpServletResponse.SC_NOT_FOUND);
			}
		});

		assertEquals(HttpServletResponse.SC_NOT_FOUND, tester.getLastResponse().getStatus());
		assertOnlyPolicy("cross-origin");
	}

	@Test
	void resourceThatWritesTheResponseItselfReplacesTheHeader()
	{
		tester.startResource(attributes ->
			((WebResponse)attributes.getResponse()).setHeader(HEADER, "cross-origin"));

		assertOnlyPolicy("cross-origin");
	}

	private CrossOriginResourcePolicyConfiguration getConfiguration()
	{
		return tester.getApplication().getSecuritySettings()
			.getCrossOriginResourcePolicyConfiguration();
	}

	private ServletWebResponse newServletWebResponse(HttpServletResponse response)
	{
		return new ServletWebResponse(new ServletWebRequest(tester.getRequest(), ""), response);
	}

	private void assertPolicy(String value)
	{
		assertEquals(value, tester.getLastResponse().getHeader(HEADER));
	}

	/**
	 * Asserts that the header has only this value: a browser ignores a header with two values.
	 */
	private void assertOnlyPolicy(String value)
	{
		// MockHttpServletResponse returns all values of a header as one string
		assertEquals(List.of("[" + value + "]"), tester.getLastResponse().getHeaders(HEADER));
	}

	/**
	 * An image that sets the header itself.
	 */
	private static class Image extends ByteArrayResource
	{
		private static final long serialVersionUID = 1L;

		private final String header;

		private final String value;

		Image(String header, String value)
		{
			super("image/png", new byte[] { 1 });
			this.header = header;
			this.value = value;
		}

		@Override
		protected ResourceResponse newResourceResponse(Attributes attributes)
		{
			ResourceResponse response = super.newResourceResponse(attributes);
			response.getHeaders().setHeader(header, value);
			return response;
		}
	}
}
