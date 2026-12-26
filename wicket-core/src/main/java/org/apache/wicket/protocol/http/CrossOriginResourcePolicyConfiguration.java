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

import org.apache.wicket.util.lang.Args;

/**
 * Configures the {@code Cross-Origin-Resource-Policy} header. With it a browser does not hand a
 * response to a page of another site that loads it without CORS, for example with an
 * {@code <img>} or a {@code <script>}. Links, frames and CORS requests are not affected.
 * <p>
 * {@link org.apache.wicket.protocol.http.servlet.ServletWebResponse} sets the header on the same
 * responses as the one of {@link ContentTypeOptionsConfiguration}, except that it keeps a value
 * that the response already has when the request reaches Wicket. Spring Security by default adds
 * its headers later and only if they are missing, so a value that is configured there has no
 * effect while Wicket sets the header.
 * <p>
 * The mode is {@link CorpMode#SAME_SITE} by default and is read when a response is created. An
 * application whose images, scripts or stylesheets are used by other sites can change it in
 * {@link WebApplication#init()}:
 *
 * <pre>
 * &#064;Override
 * protected void init()
 * {
 * 	super.init();
 * 	getSecuritySettings().getCrossOriginResourcePolicyConfiguration()
 * 		.setMode(CorpMode.CROSS_ORIGIN);
 * }
 * </pre>
 *
 * A single {@link org.apache.wicket.request.resource.AbstractResource} replaces the header by
 * setting it on the headers of its {@code ResourceResponse}, any other resource with
 * {@link org.apache.wicket.request.http.WebResponse#setHeader(String, String)}.
 *
 * @see org.apache.wicket.settings.SecuritySettings#getCrossOriginResourcePolicyConfiguration()
 * @since 12.0.0
 */
public class CrossOriginResourcePolicyConfiguration
{
	/**
	 * The name of the header.
	 *
	 * @since 12.0.0
	 */
	public static final String HEADER_NAME = "Cross-Origin-Resource-Policy";

	/**
	 * Who may load a response without CORS.
	 *
	 * @since 12.0.0
	 */
	public enum CorpMode
	{
		/** Only pages of the same origin. */
		SAME_ORIGIN("same-origin"),
		/**
		 * Pages of the same site, which includes other subdomains and ports. A response that was
		 * sent over HTTPS is not for an HTTP page of the same site. Chromium does not count two
		 * ports of a plain IP address as the same site.
		 */
		SAME_SITE("same-site"),
		/** Every page, also one that requires the header with {@code require-corp}. */
		CROSS_ORIGIN("cross-origin"),
		/** Wicket does not set the header, for example because Spring Security or a proxy does. */
		DISABLED("");

		private final String keyword;

		CorpMode(String keyword)
		{
			this.keyword = keyword;
		}
	}

	private CorpMode mode = CorpMode.SAME_SITE;

	/**
	 * Sets who may load a response without CORS.
	 *
	 * @param mode
	 *            the mode, {@link CorpMode#DISABLED} if Wicket shall not set the header
	 * @return {@code this}, for chaining
	 * @since 12.0.0
	 */
	public CrossOriginResourcePolicyConfiguration setMode(CorpMode mode)
	{
		this.mode = Args.notNull(mode, "mode");
		return this;
	}

	/**
	 * @return who may load a response without CORS
	 * @since 12.0.0
	 */
	public CorpMode getMode()
	{
		return mode;
	}

	/**
	 * @return the value of the header, empty when the mode is {@link CorpMode#DISABLED}
	 * @since 12.0.0
	 */
	public String getHeaderValue()
	{
		return mode.keyword;
	}

	/**
	 * @return whether Wicket sets the header
	 * @since 12.0.0
	 */
	public boolean isEnabled()
	{
		return mode != CorpMode.DISABLED;
	}
}
