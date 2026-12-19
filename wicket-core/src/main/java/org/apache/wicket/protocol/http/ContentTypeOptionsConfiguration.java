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

/**
 * Configures the {@code X-Content-Type-Options: nosniff} header. With it a browser takes the
 * content type of a response as it is: it does not guess a type from the content, and it refuses
 * a script or a stylesheet that does not have the type its context asks for.
 * <p>
 * {@link org.apache.wicket.protocol.http.servlet.ServletWebResponse} sets the header on every
 * response whose content type it sets, such as a page, an Ajax response or a resource, and on a
 * response sent with {@code sendError}. A response without a content type does not get it,
 * because a browser would refuse such a response as a script. That includes a 302 redirect and a
 * {@code 304 Not Modified}, for which the browser keeps the header of the response it has
 * stored. The header is also missing on a content type that application code sets with
 * {@code setHeader} or on the container response itself, on a static file, also one that
 * {@link WicketServlet} serves itself, and on the error page for a request that no mapper
 * handles.
 * <p>
 * The setting is read for every response. A deployment that sets the header in a proxy or a
 * filter can turn it off in {@link WebApplication#init()}:
 *
 * <pre>
 * &#064;Override
 * protected void init()
 * {
 * 	super.init();
 * 	getSecuritySettings().getContentTypeOptionsConfiguration().setEnabled(false);
 * }
 * </pre>
 *
 * @see org.apache.wicket.settings.SecuritySettings#getContentTypeOptionsConfiguration()
 * @since 12.0.0
 */
public class ContentTypeOptionsConfiguration
{
	/**
	 * The name of the header.
	 *
	 * @since 12.0.0
	 */
	public static final String HEADER_NAME = "X-Content-Type-Options";

	/**
	 * The value of the header.
	 *
	 * @since 12.0.0
	 */
	public static final String NOSNIFF = "nosniff";

	private boolean enabled = true;

	/**
	 * Sets whether the header is set. It is on by default.
	 *
	 * @param enabled
	 *            {@code false} to leave the header out of every response
	 * @return {@code this}, for chaining
	 * @since 12.0.0
	 */
	public ContentTypeOptionsConfiguration setEnabled(boolean enabled)
	{
		this.enabled = enabled;
		return this;
	}

	/**
	 * @return whether the header is set
	 * @since 12.0.0
	 */
	public boolean isEnabled()
	{
		return enabled;
	}
}
