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

import static org.apache.wicket.protocol.http.ContentTypeOptionsConfiguration.HEADER_NAME;
import static org.apache.wicket.protocol.http.ContentTypeOptionsConfiguration.NOSNIFF;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.wicket.ajax.WicketAjaxJQueryResourceReference;
import org.apache.wicket.protocol.http.mock.MockHttpServletResponse;
import org.apache.wicket.util.tester.TagTester;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests the {@code X-Content-Type-Options} header that
 * {@link org.apache.wicket.protocol.http.servlet.ServletWebResponse} sets for a
 * {@link ContentTypeOptionsConfiguration}.
 */
class ContentTypeOptionsTest extends WicketTestCase
{
	@TempDir
	Path directory;

	private File file;

	@BeforeEach
	void startPage() throws Exception
	{
		file = Files.writeString(directory.resolve("a.txt"), "a").toFile();
		tester.startPage(new ContentTypeOptionsPage(file));
	}

	@Test
	void isOnByDefault()
	{
		assertTrue(tester.getApplication().getSecuritySettings()
			.getContentTypeOptionsConfiguration().isEnabled());
	}

	@Test
	void pageHasTheHeader()
	{
		assertNosniff();
	}

	@Test
	void redirectAndThePageRenderedAfterItHaveTheHeader()
	{
		tester.clickLink("redirect");

		assertEquals(HttpServletResponse.SC_OK, tester.getLastResponse().getStatus());
		assertNosniff();
		List<MockHttpServletResponse> previous = tester.getPreviousResponses();
		MockHttpServletResponse redirect = previous.get(previous.size() - 2);
		assertEquals(HttpServletResponse.SC_MOVED_TEMPORARILY, redirect.getStatus());
		assertNull(redirect.getContentType());
		assertNosniff(redirect);
	}

	@Test
	void ajaxResponseHasTheHeader()
	{
		tester.clickLink("ajax");

		assertTrue(tester.getLastResponseAsString().contains("<ajax-response>"));
		assertNosniff();
	}

	@Test
	void packageResourceHasTheHeader()
	{
		tester.startResourceReference(WicketAjaxJQueryResourceReference.get());

		assertNosniff();
	}

	@Test
	void resourceHasTheHeader()
	{
		tester.startResource(ContentTypeOptionsPage.TEXT);

		assertNosniff();
	}

	@Test
	void resourceRequestedThroughALinkHasTheHeader()
	{
		tester.clickLink("resource");

		assertEquals("a", tester.getLastResponseAsString());
		assertNosniff();
	}

	@Test
	void imageHasTheHeader()
	{
		TagTester image = tester.getTagByWicketId("image");
		tester.executeUrl(image.getAttribute("src"));

		assertEquals("image/png", tester.getLastResponse().getContentType());
		assertNosniff();
	}

	@Test
	void downloadHasTheHeader()
	{
		tester.clickLink("download");

		assertEquals("a", tester.getLastResponseAsString());
		assertNosniff();
	}

	@Test
	void textRequestHandlerHasTheHeader()
	{
		tester.clickLink("text");

		assertEquals("a", tester.getLastResponseAsString());
		assertNosniff();
	}

	@Test
	void resourceWithoutContentTypeHasTheHeader()
	{
		tester.startResource(ContentTypeOptionsPage.WITHOUT_TYPE);

		assertNull(tester.getLastResponse().getContentType());
		assertNosniff();
	}

	@Test
	void resourceWithoutContentTypeRequestedThroughALinkHasTheHeader()
	{
		tester.clickLink("withoutType");

		assertNull(tester.getLastResponse().getContentType());
		assertNosniff();
	}

	@Test
	void responseWithoutContentTypeHasTheHeader()
	{
		tester.clickLink("empty");

		assertEquals(HttpServletResponse.SC_OK, tester.getLastResponse().getStatus());
		assertNull(tester.getLastResponse().getContentType());
		assertNosniff();
	}

	@Test
	void responseResetByAnExceptionHasTheHeader()
	{
		tester.clickLink("reset");

		assertEquals(HttpServletResponse.SC_OK, tester.getLastResponse().getStatus());
		assertNull(tester.getLastResponse().getContentType());
		assertNosniff();
	}

	@Test
	void notModifiedResponseHasTheHeader()
	{
		Instant nextWeek = Instant.now().plus(7, ChronoUnit.DAYS);
		tester.getRequest().addDateHeader("If-Modified-Since", nextWeek.toEpochMilli());
		tester.startResourceReference(WicketAjaxJQueryResourceReference.get());

		assertEquals(HttpServletResponse.SC_NOT_MODIFIED, tester.getLastResponse().getStatus());
		assertNosniff();
	}

	@Test
	void errorSentWithSendErrorHasTheHeader()
	{
		tester.clickLink("notFound");

		assertEquals(HttpServletResponse.SC_NOT_FOUND, tester.getLastResponse().getStatus());
		assertNosniff();
	}

	@Test
	void resourceWithAnErrorHasTheHeader()
	{
		tester.startResource(ContentTypeOptionsPage.WITH_ERROR);

		assertEquals(HttpServletResponse.SC_NOT_FOUND, tester.getLastResponse().getStatus());
		assertNosniff();
	}

	@Test
	void errorPageHasTheHeader()
	{
		tester.setExposeExceptions(false);
		tester.clickLink("failure");

		assertEquals(HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
			tester.getLastResponse().getStatus());
		assertNosniff();
	}

	@Test
	void noResponseHasTheHeaderWhenTurnedOff()
	{
		tester.getApplication().getSecuritySettings().getContentTypeOptionsConfiguration()
			.setEnabled(false);

		tester.startPage(new ContentTypeOptionsPage(file));
		assertNoHeader();

		tester.clickLink("ajax");
		assertNoHeader();

		tester.startResource(ContentTypeOptionsPage.TEXT);
		assertNoHeader();

		tester.startResourceReference(WicketAjaxJQueryResourceReference.get());
		assertNoHeader();

		tester.startPage(new ContentTypeOptionsPage(file));
		tester.clickLink("notFound");
		assertNoHeader();

		tester.startPage(new ContentTypeOptionsPage(file));
		tester.clickLink("reset");
		assertNoHeader();

		tester.startResource(ContentTypeOptionsPage.WITHOUT_TYPE);
		assertNoHeader();
	}

	@Test
	void settingIsReadForEveryResponse()
	{
		ContentTypeOptionsConfiguration configuration = tester.getApplication()
			.getSecuritySettings().getContentTypeOptionsConfiguration();

		// WicketTester creates the response of a request when the request before it ends
		configuration.setEnabled(false);
		tester.startResource(ContentTypeOptionsPage.TEXT);
		tester.startResource(ContentTypeOptionsPage.TEXT);
		assertNoHeader();

		configuration.setEnabled(true);
		tester.startResource(ContentTypeOptionsPage.TEXT);
		tester.startResource(ContentTypeOptionsPage.TEXT);
		assertNosniff();
	}

	private void assertNosniff()
	{
		assertNosniff(tester.getLastResponse());
	}

	private static void assertNosniff(MockHttpServletResponse response)
	{
		assertEquals(NOSNIFF, response.getHeader(HEADER_NAME));
		assertEquals(1, response.getHeaders(HEADER_NAME).size());
	}

	private void assertNoHeader()
	{
		assertFalse(tester.getLastResponse().containsHeader(HEADER_NAME));
	}
}
