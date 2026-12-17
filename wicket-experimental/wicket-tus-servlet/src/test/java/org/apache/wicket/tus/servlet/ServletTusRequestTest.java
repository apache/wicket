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
package org.apache.wicket.tus.servlet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.file.Path;

import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.wicket.tus.TusAnswer;
import org.apache.wicket.tus.TusHandler;
import org.apache.wicket.tus.UploadRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ServletTusRequestTest
{
	@Test
	void readsOnlyTheQueryAndLeavesTheBodyForTheHandler() throws IOException
	{
		HttpServletRequest request = mock(HttpServletRequest.class);
		when(request.getQueryString()).thenReturn("a%2Bb=one+two%3Dthree&a%2Bb=second&empty");
		when(request.getContentLengthLong()).thenReturn(3000000000L);
		ServletInputStream body = mock(ServletInputStream.class);
		when(request.getInputStream()).thenReturn(body);

		ServletTusRequest adapter = new ServletTusRequest(request);
		assertEquals("one two=three", adapter.getQueryParameter("a+b"));
		assertEquals("", adapter.getQueryParameter("empty"));
		assertNull(adapter.getQueryParameter("missing"));
		assertEquals(3000000000L, adapter.getContentLength());
		verify(request, never()).getInputStream();
		assertSame(body, adapter.getBody());
	}

	@Test
	void absentOrMalformedQuerySuppliesNoGrant()
	{
		HttpServletRequest request = mock(HttpServletRequest.class);
		assertNull(new ServletTusRequest(request).getQueryParameter("field"));
		when(request.getQueryString()).thenReturn("field=first&other=%");
		assertNull(new ServletTusRequest(request).getQueryParameter("field"));
	}

	@Test
	void createsAnUploadUsingTheEncodedServletPath(@TempDir Path folder)
	{
		UploadRegistry registry = new UploadRegistry(folder, (upload, field) -> upload.getClientFileName());
		try
		{
			HttpServletRequest request = mock(HttpServletRequest.class);
			when(request.getMethod()).thenReturn("POST");
			when(request.getRequestURI()).thenReturn("/app/my%20uploads;jsessionid=abc");
			when(request.getQueryString()).thenReturn(registry.newQuery("field", null, 100, "owner"));
			when(request.getHeader("Tus-Resumable")).thenReturn(TusHandler.VERSION);
			when(request.getHeader("Upload-Length")).thenReturn("10");
			TusAnswer answer = new TusHandler(registry).answer(new ServletTusRequest(request), null,
				"owner", "owner");
			assertEquals(201, answer.getStatus());
			assertTrue(answer.getHeader("Location").startsWith("my%20uploads/"));
		}
		finally
		{
			registry.destroy();
		}
	}
}
