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

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What the {@link TusHandler} answers a request: a status and headers, never a body. The adapter
 * writes them to its response, and a length of zero.
 *
 * @since 12.0.0
 */
public final class TusAnswer
{
	private final Map<String, String> headers = new LinkedHashMap<>();

	private int status;

	TusAnswer()
	{
		header("Tus-Resumable", TusHandler.VERSION);
	}

	/**
	 * @return the status
	 */
	public int getStatus()
	{
		return status;
	}

	/**
	 * @return the headers, in the order they were set
	 */
	public Map<String, String> getHeaders()
	{
		return Collections.unmodifiableMap(headers);
	}

	/**
	 * @param name
	 *            the name of a header
	 * @return its value, {@code null} without one
	 */
	public String getHeader(String name)
	{
		return headers.get(name);
	}

	TusAnswer header(String name, String value)
	{
		headers.put(name, value);
		return this;
	}

	TusAnswer withoutHeader(String name)
	{
		headers.remove(name);
		return this;
	}

	TusAnswer status(int status)
	{
		this.status = status;
		return this;
	}

	TusAnswer refuse(int status, String error)
	{
		return header(TusHandler.ERROR_HEADER, error).status(status);
	}

	@Override
	public String toString()
	{
		return "TusAnswer [status=" + status + ", headers=" + headers + "]";
	}
}
