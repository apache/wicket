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
package org.apache.wicket.protocol.http.servlet;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.charset.UnsupportedCharsetException;
import java.util.function.UnaryOperator;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;

import org.apache.commons.fileupload2.core.DiskFileItemFactory;
import org.apache.wicket.protocol.http.mock.MockHttpServletRequest;
import org.apache.wicket.util.lang.Bytes;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.Test;

/**
 * Tests that a multipart request with a charset the platform cannot resolve does not fail the
 * parsing of its parts.
 */
class MultipartServletWebRequestCharsetTest extends WicketTestCase
{
	/**
	 * Parses the parts of a multipart request that declares the given character encoding and
	 * answers the value of its single form field.
	 */
	private String parseFieldValue(String characterEncoding, String fieldValue) throws Exception
	{
		return parseFieldValue(characterEncoding, fieldValue, UnaryOperator.identity());
	}

	private String parseFieldValue(String characterEncoding, String fieldValue,
		UnaryOperator<HttpServletRequest> container) throws Exception
	{
		MockHttpServletRequest request = tester.getRequest();
		request.setUseMultiPartContentType(true);
		request.getPostParameters().setParameterValue("field", fieldValue);
		request.setCharacterEncoding(characterEncoding);

		MultipartServletWebRequestImpl multipart = new MultipartServletWebRequestImpl(
			container.apply(request), "",
			Bytes.megabytes(1), "upload", DiskFileItemFactory.builder().get());

		multipart.parseFileParts();

		return multipart.getRequestParameters().getParameterValue("field").toString();
	}

	/**
	 * A charset name that no Charset answers to must fall back to the default, not fail the
	 * parsing with an exception.
	 */
	@Test
	void parseFilePartsWithAnUnsupportedCharset() throws Exception
	{
		assertEquals("value", parseFieldValue("unknown-charset", "value"));
	}

	/**
	 * A charset name that is not even legal must fall back to the default too, not fail the
	 * parsing with an exception.
	 */
	@Test
	void parseFilePartsWithAnIllegalCharset() throws Exception
	{
		assertEquals("value", parseFieldValue("!!invalid!!", "value"));
	}

	/**
	 * An unsupported charset must fall back to the default with upload progress updates too.
	 */
	@Test
	void parseFilePartsWithAnUnsupportedCharsetAndUploadProgressUpdates() throws Exception
	{
		tester.getApplication().getApplicationSettings().setUploadProgressUpdatesEnabled(true);

		assertEquals("value", parseFieldValue("unknown-charset", "value"));
	}

	/**
	 * Jetty throws an exception for the content type when it does not know the charset.
	 */
	@Test
	void parseFilePartsWithAnUnsupportedCharsetInAContainerThatResolvesIt() throws Exception
	{
		assertEquals("value", parseFieldValue("unknown-charset", "value",
			request -> new HttpServletRequestWrapper(request)
			{
				@Override
				public String getContentType()
				{
					throw new UnsupportedCharsetException("unknown-charset");
				}

				@Override
				public String getHeader(String name)
				{
					return "Content-Type".equalsIgnoreCase(name) ? super.getContentType()
						: super.getHeader(name);
				}
			}));
	}

	/**
	 * A non-ASCII field value pins the charset the fallback decodes with. The mock writes the
	 * parts of the request with the default charset of the platform, UTF-8, and the fallback
	 * decodes them with the application's request encoding, UTF-8 by default, so the value only
	 * round-trips when both stay UTF-8.
	 */
	@Test
	void parseFilePartsWithAnUnsupportedCharsetAndNonAsciiFieldValue() throws Exception
	{
		assertEquals("vàlüe-π", parseFieldValue("unknown-charset", "vàlüe-π"));
	}
}
