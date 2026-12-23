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
package org.apache.wicket.extensions.ajax;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.wicket.MarkupContainer;
import org.apache.wicket.ajax.AjaxRequestTarget;
import org.apache.wicket.ajax.markup.html.AjaxLink;
import org.apache.wicket.markup.IMarkupResourceStreamProvider;
import org.apache.wicket.markup.html.WebPage;
import org.apache.wicket.request.handler.resource.ResourceReferenceRequestHandler;
import org.apache.wicket.request.mapper.parameter.PageParameters;
import org.apache.wicket.request.resource.IResource;
import org.apache.wicket.request.resource.ResourceReference;
import org.apache.wicket.util.cookies.CookieDefaults;
import org.apache.wicket.util.resource.IResourceStream;
import org.apache.wicket.util.resource.StringResourceStream;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The resource of an {@link AjaxDownloadBehavior} constructed from a {@link ResourceReference}
 * calls {@link AjaxDownloadBehavior#markCompleted(IResource.Attributes)} to set the cookie that
 * tells the browser the download finished. That cookie is named after a request parameter, so it
 * may only be set for a name the behavior handed out in the same session.
 */
class AjaxDownloadCompletionCookieTest extends WicketTestCase
{
	private static final String PARAMETER = "wicket-ajaxdownload";

	/**
	 * Initiates the download the way a click does and returns the name the behavior handed to the
	 * browser for it.
	 */
	private String initiate(DownloadPage page)
	{
		tester.startPage(page);
		tester.clickLink("initiate", true);

		String response = tester.getLastResponseAsString();
		Matcher name = Pattern.compile("\"name\":\"([^\"]+)\"").matcher(response);
		assertTrue(name.find(), "the download was not initiated");
		assertTrue(response.contains(PARAMETER + "=" + name.group(1)),
			"the download URL does not carry the name of the behavior");

		return name.group(1);
	}

	/**
	 * Requests the resource and returns the cookies of the response. Another parameter comes
	 * first, because a resource URL whose first parameter has no value is read as the locale,
	 * style and variation of the resource.
	 */
	private List<String> download(DownloadPage page, PageParameters parameters)
	{
		parameters.set("other", "1", 0);

		tester.executeUrl(
			tester.urlFor(new ResourceReferenceRequestHandler(page.reference, parameters))
				.toString());

		assertEquals(HttpServletResponse.SC_OK, tester.getLastResponse().getStatus());
		assertEquals("downloaded", tester.getLastResponseAsString(),
			"the resource did not respond");

		List<String> cookies = new ArrayList<>();
		for (Cookie cookie : tester.getLastResponse().getCookies())
		{
			cookies.add(cookie.getName() + "=" + cookie.getValue() + "; Path=" + cookie.getPath() +
				"; SameSite=" + cookie.getAttribute("SameSite"));
		}
		return cookies;
	}

	private static List<String> completed(String name, boolean strict)
	{
		return List.of(name + "=complete; Path=/; SameSite=" + (strict ? "Strict" : "Lax"));
	}

	@Test
	void pollingTimeoutIsAbsentByDefault()
	{
		DownloadPage page = new DownloadPage(false);
		page.getBehaviors(AjaxDownloadBehavior.class).getFirst()
			.setLocation(AjaxDownloadBehavior.Location.IFrame);

		initiate(page);

		assertFalse(tester.getLastResponseAsString().contains("\"pollingTimeoutMillis\""));
	}

	@Test
	void pollingTimeoutIsWrittenInMilliseconds()
	{
		DownloadPage page = new DownloadPage(false);
		page.getBehaviors(AjaxDownloadBehavior.class).getFirst()
			.setLocation(AjaxDownloadBehavior.Location.IFrame)
			.setPollingTimeout(Duration.ofSeconds(20));

		initiate(page);

		assertTrue(Pattern.compile("\"pollingTimeoutMillis\":20000(?=[,}])")
			.matcher(tester.getLastResponseAsString()).find());
	}

	@Test
	void zeroDisablesAnExistingPollingTimeout()
	{
		DownloadPage page = new DownloadPage(false);
		page.getBehaviors(AjaxDownloadBehavior.class).getFirst()
			.setLocation(AjaxDownloadBehavior.Location.IFrame)
			.setPollingTimeout(Duration.ofSeconds(20))
			.setPollingTimeout(Duration.ZERO);

		initiate(page);

		assertFalse(tester.getLastResponseAsString().contains("\"pollingTimeoutMillis\""));
	}

	@Test
	void negativePollingTimeoutIsRejected()
	{
		DownloadPage page = new DownloadPage(false);
		AjaxDownloadBehavior download = page.getBehaviors(AjaxDownloadBehavior.class)
			.getFirst();

		assertThrows(IllegalArgumentException.class,
			() -> download.setPollingTimeout(Duration.ofMillis(-1)));
	}

	@Test
	void positiveSubMillisecondPollingTimeoutIsLimitedToOneMillisecond()
	{
		DownloadPage page = new DownloadPage(false);
		page.getBehaviors(AjaxDownloadBehavior.class).getFirst()
			.setLocation(AjaxDownloadBehavior.Location.IFrame)
			.setPollingTimeout(Duration.ofNanos(1));

		initiate(page);

		assertTrue(Pattern.compile("\"pollingTimeoutMillis\":1(?=[,}])")
			.matcher(tester.getLastResponseAsString()).find());
	}

	@ParameterizedTest
	@ValueSource(booleans = { false, true })
	void anInitiatedDownloadIsMarkedCompleted(boolean strict)
	{
		DownloadPage page = new DownloadPage(strict);
		String name = initiate(page);

		assertEquals(completed(name, strict),
			download(page, new PageParameters().set(PARAMETER, name)));
	}

	@ParameterizedTest
	@ValueSource(booleans = { false, true })
	void aDownloadInitiatedAgainIsMarkedCompletedAgain(boolean strict)
	{
		DownloadPage page = new DownloadPage(strict);
		String name = initiate(page);
		download(page, new PageParameters().set(PARAMETER, name));

		assertEquals(name, initiate(page));
		assertEquals(completed(name, strict),
			download(page, new PageParameters().set(PARAMETER, name)));
	}

	@ParameterizedTest
	@ValueSource(strings = { "JSESSIONID", "wicket-ajaxdownload-other-1" })
	void aNameTheBehaviorDidNotHandOutIsNotMarkedCompleted(String other)
	{
		DownloadPage page = new DownloadPage(false);
		initiate(page);

		assertEquals(List.of(), download(page, new PageParameters().set(PARAMETER, other)));
	}

	@ParameterizedTest
	@ValueSource(booleans = { false, true })
	void aLongNameIsNotMarkedCompleted(boolean strict)
	{
		DownloadPage page = new DownloadPage(strict);
		String name = initiate(page);

		assertEquals(List.of(), download(page,
			new PageParameters().set(PARAMETER, name + "x".repeat(4000))));
	}

	@ParameterizedTest
	@ValueSource(booleans = { false, true })
	void aNameHandedOutInAnotherSessionIsNotMarkedCompleted(boolean strict)
	{
		DownloadPage page = new DownloadPage(strict);
		String name = initiate(page);

		tester.getSession().invalidateNow();

		assertEquals(List.of(), download(page, new PageParameters().set(PARAMETER, name)));
	}

	@ParameterizedTest
	@ValueSource(booleans = { false, true })
	void anEmptyNameIsNotMarkedCompleted(boolean strict)
	{
		DownloadPage page = new DownloadPage(strict);
		initiate(page);

		assertEquals(List.of(), download(page, new PageParameters().set(PARAMETER, "")));
	}

	@ParameterizedTest
	@ValueSource(booleans = { false, true })
	void aMissingNameIsNotMarkedCompleted(boolean strict)
	{
		DownloadPage page = new DownloadPage(strict);
		initiate(page);

		assertEquals(List.of(), download(page, new PageParameters()));
	}

	/**
	 * A page downloading a {@link ResourceReference}, whose resource marks the download completed
	 * with either overload.
	 */
	public static class DownloadPage extends WebPage implements IMarkupResourceStreamProvider
	{
		private static final long serialVersionUID = 1L;

		final ResourceReference reference;

		DownloadPage(final boolean strict)
		{
			reference = new ResourceReference(DownloadPage.class, "download")
			{
				private static final long serialVersionUID = 1L;

				@Override
				public IResource getResource()
				{
					return attributes -> {
						if (strict)
						{
							AjaxDownloadBehavior.markCompleted(attributes,
								CookieDefaults.SameSite.Strict);
						}
						else
						{
							AjaxDownloadBehavior.markCompleted(attributes);
						}
						attributes.getResponse().write("downloaded");
					};
				}
			};

			final AjaxDownloadBehavior download = new AjaxDownloadBehavior(reference);
			add(download);

			add(new AjaxLink<Void>("initiate")
			{
				private static final long serialVersionUID = 1L;

				@Override
				public void onClick(AjaxRequestTarget target)
				{
					download.initiate(target);
				}
			});
		}

		@Override
		public IResourceStream getMarkupResourceStream(MarkupContainer container,
			Class<?> containerClass)
		{
			return new StringResourceStream("<html><body>" //
				+ "<a wicket:id=\"initiate\">download</a>" //
				+ "</body></html>");
		}
	}
}
