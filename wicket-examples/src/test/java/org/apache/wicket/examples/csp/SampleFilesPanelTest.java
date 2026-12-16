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
package org.apache.wicket.examples.csp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.wicket.protocol.http.WebApplication;
import org.apache.wicket.util.tester.FormTester;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.Test;

/**
 * Tests the check box of {@link SampleFilesPanel} that serves the files with
 * {@code X-Content-Type-Options: nosniff}.
 */
class SampleFilesPanelTest extends WicketTestCase
{
	private static final Pattern FIRST_LINK = Pattern.compile("href=\"(?:\\./)*([^\"]*files/[^\"]*)\"");

	@Override
	protected WebApplication newApplication()
	{
		return new CspApplication();
	}

	@Test
	void filesAreServedWithoutNosniffByDefault()
	{
		tester.startPage(NonceDemoPage.class);
		String url = linkUrl();
		assertFalse(url.contains(SampleFileResource.NOSNIFF), url);

		tester.executeUrl(url);

		assertNull(tester.getLastResponse().getHeader("X-Content-Type-Options"));
	}

	@Test
	void theCheckBoxServesTheFilesWithNosniff()
	{
		tester.startPage(NonceDemoPage.class);
		FormTester form = tester.newFormTester("files:options");
		form.setValue("nosniff", true);
		tester.executeAjaxEvent("files:options:nosniff", "click");
		tester.assertComponentOnAjaxResponse("files:table");

		String url = linkUrl();
		assertTrue(url.contains(SampleFileResource.NOSNIFF + "=true"), url);

		tester.executeUrl(url);

		assertEquals("nosniff", tester.getLastResponse().getHeader("X-Content-Type-Options"));
	}

	@Test
	void theCheckBoxOfTheHeaderServesTheFilesWithoutTheCsp()
	{
		tester.startPage(NonceDemoPage.class);
		tester.executeUrl(linkUrl());
		assertTrue(tester.getLastResponse()
			.getHeader("Content-Security-Policy")
			.startsWith("default-src 'none'; frame-ancestors 'self'"));

		tester.startPage(NonceDemoPage.class);
		FormTester form = tester.newFormTester("files:options");
		form.setValue("csp", false);
		tester.executeAjaxEvent("files:options:csp", "click");
		String url = linkUrl();
		assertTrue(url.contains(SampleFileResource.NO_CSP + "=true"), url);

		tester.executeUrl(url);

		assertNull(tester.getLastResponse().getHeader("Content-Security-Policy"));
	}

	@Test
	void theAudioAndTheVideoAreServed()
	{
		tester.startPage(NonceDemoPage.class);
		for (String file : new String[] { "audio-mpeg/sample.mp3", "video-mp4/sample.mp4" })
		{
			assertTrue(tester.getLastResponseAsString().contains(file), file);
		}
	}

	private String linkUrl()
	{
		Matcher link = FIRST_LINK.matcher(tester.getLastResponseAsString());
		assertTrue(link.find(), "no link to a file");
		return link.group(1).replace("&amp;", "&");
	}
}
