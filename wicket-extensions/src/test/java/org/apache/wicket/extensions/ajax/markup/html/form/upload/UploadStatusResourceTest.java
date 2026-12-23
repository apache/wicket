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
package org.apache.wicket.extensions.ajax.markup.html.form.upload;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Locale;

import org.apache.wicket.Component;
import org.apache.wicket.protocol.http.mock.MockHttpServletRequest;
import org.apache.wicket.protocol.http.servlet.MultipartServletWebRequestImpl;
import org.apache.wicket.protocol.http.servlet.UploadInfo;
import org.apache.wicket.request.mapper.parameter.PageParameters;
import org.apache.wicket.request.resource.IResource.Attributes;
import org.apache.wicket.resource.loader.IStringResourceLoader;
import org.apache.wicket.response.StringResponse;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.Test;

/**
 * Tests for {@link UploadStatusResource}.
 */
class UploadStatusResourceTest extends WicketTestCase
{
	/**
	 * The status text from the resource bundle is written into the response as HTML text.
	 */
	@Test
	void statusTextIsEscapedForHtml()
	{
		tester.getApplication().getResourceSettings().getStringResourceLoaders().add(0,
			new IStringResourceLoader()
			{
				@Override
				public String loadStringResource(Class<?> clazz, String key, Locale locale,
					String style, String variation)
				{
					return UploadStatusResource.RESOURCE_STATUS.equals(key)
						? "<img src=x onerror=alert(1)> & 'quoted'" : null;
				}

				@Override
				public String loadStringResource(Component component, String key, Locale locale,
					String style, String variation)
				{
					return loadStringResource((Class<?>)null, key, locale, style, variation);
				}
			});

		MockHttpServletRequest containerRequest = tester.getRequest();
		MultipartServletWebRequestImpl.setUploadInfo(containerRequest, "upload",
			new UploadInfo(100));

		StringResponse response = new StringResponse();
		Attributes attributes = new Attributes(tester.getRequestCycle().getRequest(), response,
			new PageParameters().add("upload", "upload"));
		new UploadStatusResource().respond(attributes);

		assertEquals(
			"<html><body>|0|&lt;img src=x onerror=alert(1)&gt; &amp; &#039;quoted&#039;"
				+ "|</body></html>",
			response.getBuffer().toString());
	}
}
