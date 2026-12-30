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
package org.apache.wicket.browser.harness;

/**
 * The client-side Ajax engine of an application. The test server runs an application for each,
 * under the path {@link #path()}.
 */
public enum Engine
{
	/** {@code wicket-ajax-jquery.js}, the default. */
	JQUERY("jquery"),

	/** {@code wicket-ajax.js}, which needs no jQuery. */
	VANILLA("vanilla");

	private final String path;

	Engine(String path)
	{
		this.path = path;
	}

	/**
	 * @return the path the application with this engine is mapped to
	 */
	public String path()
	{
		return path;
	}
}
