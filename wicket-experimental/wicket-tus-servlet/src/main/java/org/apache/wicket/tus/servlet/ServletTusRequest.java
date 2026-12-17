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

import java.io.IOException;
import java.io.InputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

import jakarta.servlet.http.HttpServletRequest;
import org.apache.wicket.tus.TusRequest;

/**
 * Adapts a Jakarta Servlet request for a single call to
 * {@link org.apache.wicket.tus.TusHandler#answer}. The servlet supplies the upload id, owner and
 * session id and copies the status and headers of the returned answer to its response.
 * <p>
 * Only the URL query supplies grant parameters. Reading servlet form parameters could consume
 * the body before the handler reads the chunk.
 *
 * @since 12.0.0
 */
public final class ServletTusRequest implements TusRequest
{
	private final HttpServletRequest request;

	private final Map<String, String> parameters = new HashMap<>();

	/**
	 * Decodes the first value of each query parameter as UTF-8. A malformed percent escape
	 * invalidates the entire query.
	 *
	 * @param request
	 *            the current servlet request
	 */
	public ServletTusRequest(HttpServletRequest request)
	{
		this.request = Objects.requireNonNull(request);
		String query = request.getQueryString();
		if (query != null)
		{
			try
			{
				for (String pair : query.split("&"))
				{
					if (!pair.isEmpty())
					{
						String[] parts = pair.split("=", 2);
						String name = URLDecoder.decode(parts[0], StandardCharsets.UTF_8);
						String value = parts.length == 1 ? "" :
							URLDecoder.decode(parts[1], StandardCharsets.UTF_8);
						parameters.putIfAbsent(name, value);
					}
				}
			}
			catch (IllegalArgumentException malformed)
			{
				parameters.clear();
			}
		}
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
		return parameters.get(name);
	}

	@Override
	public String getPath()
	{
		return request.getRequestURI();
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
