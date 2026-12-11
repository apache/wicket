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
package org.apache.wicket.tus;

import java.io.IOException;
import java.io.InputStream;

/**
 * A request of the tus protocol, as the {@link TusHandler} reads it: a servlet request, a request of
 * a web framework or of a server that is no servlet container adapts to it.
 *
 * @since 12.0.0
 */
public interface TusRequest
{
	/**
	 * @return the HTTP method, {@code POST} for example
	 */
	String getMethod();

	/**
	 * @param name
	 *            the name of a header
	 * @return its first value, {@code null} without one
	 */
	String getHeader(String name);

	/**
	 * Reads a parameter of the query of the URL only: the body of a chunk is no form.
	 *
	 * @param name
	 *            the name of a parameter of the query
	 * @return its first value, {@code null} without one
	 */
	String getQueryParameter(String name);

	/**
	 * @return the path of the URL, without the query, which the address of a new upload is made
	 *         relative to
	 */
	String getPath();

	/**
	 * @return the content type of the body, {@code null} without one
	 */
	default String getContentType()
	{
		return getHeader("Content-Type");
	}

	/**
	 * @return the length of the body, -1 when it is not known
	 */
	long getContentLength();

	/**
	 * @return the body, a chunk of a file
	 * @throws IOException
	 *             when it cannot be read
	 */
	InputStream getBody() throws IOException;
}
