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
package org.apache.wicket.upload.resumable;

import java.io.IOException;
import java.io.InputStream;

import org.apache.wicket.request.IRequestParameters;
import org.apache.wicket.request.http.WebRequest;
import org.apache.wicket.request.http.WebResponse;
import org.apache.wicket.request.resource.IResource;
import org.apache.wicket.tus.TusAnswer;
import org.apache.wicket.tus.TusRequest;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Answers the requests of tus for the uploads of a {@link ResumableUploadResourceReference}: it
 * reads the servlet request as a {@link TusRequest}, lets the
 * {@link org.apache.wicket.tus.TusHandler} of the reference answer it for the owner and the session
 * of the request, and writes the answer.
 */
class ResumableUploadResource implements IResource
{
	private static final long serialVersionUID = 1L;

	private final ResumableUploadResourceReference reference;

	ResumableUploadResource(ResumableUploadResourceReference reference)
	{
		this.reference = reference;
	}

	@Override
	public void respond(Attributes attributes)
	{
		reference.listen();
		WebRequest webRequest = (WebRequest)attributes.getRequest();
		TusAnswer answer = reference.getHandler()
			.answer(new ServletTusRequest(webRequest),
				attributes.getParameters().get(0).toOptionalString(), reference.getCurrentOwner(),
				ResumableUploadResourceReference.currentSessionId());
		WebResponse response = (WebResponse)attributes.getResponse();
		response.setStatus(answer.getStatus());
		response.disableCaching();
		answer.getHeaders().forEach((name, value) -> response.setHeader(name,
			// a browser without cookies sends the session along in the URL
			"Location".equals(name) ? response.encodeURL(value).toString() : value));
		response.setContentLength(0);
	}

	/**
	 * The servlet request of a {@link WebRequest}, its parameters read from the query only.
	 */
	private static final class ServletTusRequest implements TusRequest
	{
		private final HttpServletRequest request;

		private final IRequestParameters query;

		ServletTusRequest(WebRequest webRequest)
		{
			request = (HttpServletRequest)webRequest.getContainerRequest();
			query = webRequest.getQueryParameters();
		}

		@Override
		public String getMethod()
		{
			return request.getMethod();
		}

		@Override
		public String getHeader(String name)
		{
			return request.getHeader(name);
		}

		@Override
		public String getQueryParameter(String name)
		{
			return query.getParameterValue(name).toOptionalString();
		}

		@Override
		public String getPath()
		{
			return request.getRequestURI();
		}

		@Override
		public String getContentType()
		{
			return request.getContentType();
		}

		@Override
		public long getContentLength()
		{
			return request.getContentLengthLong();
		}

		@Override
		public InputStream getBody() throws IOException
		{
			return request.getInputStream();
		}
	}
}
