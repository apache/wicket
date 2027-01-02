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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.io.StringReader;
import java.util.Locale;

import org.apache.wicket.csp.ReportCSPViolationMapper;
import org.apache.wicket.markup.html.form.upload.resource.AbstractFileUploadResource;
import org.apache.wicket.markup.html.form.upload.resource.FileUploadResourceReference;
import org.apache.wicket.markup.html.form.upload.resource.FolderUploadsFileManager;
import org.apache.wicket.protocol.http.mock.MockHttpServletRequest;
import org.apache.wicket.request.http.WebRequest;
import org.apache.wicket.request.resource.PackageResource;
import org.apache.wicket.request.resource.ResourceReferenceRegistry;
import org.apache.wicket.resource.ResourceUtil;
import org.apache.wicket.util.encoding.UrlDecoder;
import org.apache.wicket.util.file.File;
import org.apache.wicket.util.tester.DummyHomePage;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests that a value sent by a client does not start a new line in the log.
 */
class ClientInputInLogTest extends WicketTestCase
{
	private static final String PAGE_URL = "wicket/bookmarkable/" + DummyHomePage.class.getName();

	/** simplelogger.properties sends the log to System.out */
	private static String logOf(Runnable request)
	{
		ByteArrayOutputStream log = new ByteArrayOutputStream();
		PrintStream out = System.out;
		System.setOut(new PrintStream(log, true, UTF_8));
		try
		{
			request.run();
		}
		finally
		{
			System.setOut(out);
		}
		return log.toString(UTF_8);
	}

	private static void assertEveryLineIsAnEntry(String log, Class<?> logger, String text)
	{
		assertThat(log.lines()).isNotEmpty()
			.allSatisfy(line -> assertThat(line).contains(logger.getName() + " - ", text));
	}

	@ParameterizedTest
	@ValueSource(strings = { "a%2F%0D%0Ab", "-a%2F%0D%0Ab", "--a%2F%0D%0Ab" })
	void localeStyleAndVariationOfResource(String attributes)
	{
		String url = "wicket/resource/" + DummyHomePage.class.getName() + "/a.txt?" + attributes;

		assertEveryLineIsAnEntry(logOf(() -> tester.executeUrl(url)), ResourceUtil.class,
			"because it contains a path separator or NUL: a/??b");
	}

	@Test
	void baseUrlOfAjaxRequest()
	{
		String url = PAGE_URL + "?" + WebRequest.PARAM_AJAX + "=true&" +
			WebRequest.PARAM_AJAX_BASE_URL + "=a%0D%0Ab%25";

		assertEveryLineIsAnEntry(logOf(() -> tester.executeUrl(url)), UrlDecoder.class,
			"pattern in 'a??b%'. ");
	}

	@Test
	void idOfRefusedUpload()
	{
		tester.getApplication().mountResource("upload", new UploadReference());

		String url = "upload?" + AbstractFileUploadResource.UPLOAD_ID + "=a%0D%0Ab";

		assertEveryLineIsAnEntry(logOf(() -> tester.executeUrl(url)),
			AbstractFileUploadResource.class, "Rejected upload for 'a??b' ");
	}

	@Test
	void reportOfCspViolation()
	{
		WebApplication application = tester.getApplication();
		application.getPageCspSettings().blocking().strict().reportBackAt("csp-report");
		application.mount(new ReportCSPViolationMapper(application.getPageCspSettings()));
		MockHttpServletRequest report = new MockHttpServletRequest(application,
			tester.getHttpSession(), tester.getServletContext())
		{
			@Override
			public BufferedReader getReader()
			{
				return new BufferedReader(new StringReader("{\"csp-report\":\r\n{}}"));
			}
		};
		report.setMethod("POST");
		report.setURL("csp-report");

		assertEveryLineIsAnEntry(logOf(() -> tester.processRequest(report)),
			ReportCSPViolationMapper.class, "{\"csp-report\":  {}}");
	}

	@Test
	void pageParametersInRequestLog()
	{
		tester.getApplication().getRequestLoggerSettings().setRequestLoggerEnabled(true);

		String log = logOf(() -> tester.executeUrl(PAGE_URL + "?a=b%0D%0Ac&d=%C3%A9%E2%80%A8"));

		assertEveryLineIsAnEntry(log, RequestLogger.class, "startTime=");
		assertThat(log).contains("a=[b??c], d=[\u00e9?]");
	}

	@Test
	void missingResourceKey()
	{
		tester.getApplication().getResourceSettings().setUrlSanitizer(null);
		String url = "wicket/resource/" + DummyHomePage.class.getName() +
			"/missing%0D%0AERROR%20forged?a%1B[31m-b%E2%80%A8";

		String log = logOf(() -> tester.executeUrl(url));

		assertEveryLineIsAnEntry(log, ResourceReferenceRegistry.class,
			"because it cannot be located.");
		assertThat(log).contains("missing??ERROR forged").doesNotContain("\u001b", "\u2028");
	}

	@Test
	void packageResourceError()
	{
		PackageResource resource = new PackageResource(DummyHomePage.class, "missing.txt",
			Locale.ENGLISH, "a\r\nb", "c\u001b\u2028d")
		{
			private static final long serialVersionUID = 1L;
		};

		String log = logOf(() -> tester.startResource(resource));

		assertEveryLineIsAnEntry(log, PackageResource.class, "status=404");
		assertThat(log).contains("style = a??b, variation = c??d")
			.doesNotContain("\u001b", "\u2028");
	}

	private static class UploadReference extends FileUploadResourceReference
	{
		private static final long serialVersionUID = 1L;

		private UploadReference()
		{
			super(new FolderUploadsFileManager(new File(System.getProperty("java.io.tmpdir"))));
		}
	}
}
