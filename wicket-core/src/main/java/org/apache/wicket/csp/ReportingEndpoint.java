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
package org.apache.wicket.csp;

import java.net.URI;
import java.net.URISyntaxException;

import org.apache.wicket.request.cycle.RequestCycle;
import org.apache.wicket.util.lang.Args;

/**
 * The value of a {@link CSPDirective#REPORT_TO} directive whose endpoint Wicket declares: the
 * directive holds the name, and {@link CSPHeaderWriter} writes the URI that belongs to it in the
 * {@value #HEADER} header.
 *
 * @see CSPHeaderConfiguration#reportTo(String, String)
 */
record ReportingEndpoint(String name, CSPRenderable uri) implements CSPRenderable
{
	static final String HEADER = "Reporting-Endpoints";

	static ReportingEndpoint of(String name, String uri)
	{
		Args.notEmpty(name, "name");
		Args.notEmpty(uri, "uri");

		CSPRenderable value = isAbsolute(uri)
			? new FixedCSPValue(uri)
			: new RelativeURICSPValue(uri);
		value.checkValidityForSrc();
		return new ReportingEndpoint(name, value);
	}

	private static boolean isAbsolute(String uri)
	{
		try
		{
			return new URI(uri).isAbsolute();
		}
		catch (URISyntaxException urise)
		{
			throw new IllegalArgumentException("Illegal URI for a reporting endpoint", urise);
		}
	}

	@Override
	public String render(ContentSecurityPolicySettings<?> settings, RequestCycle cycle)
	{
		return name;
	}

	/**
	 * Renders the member of the {@value #HEADER} header that declares this endpoint. A valid URI
	 * has no quote or backslash, so it needs no escaping in the quoted string.
	 */
	String renderDeclaration(ContentSecurityPolicySettings<?> settings, RequestCycle cycle)
	{
		return name + "=\"" + uri.render(settings, cycle) + '"';
	}

	/**
	 * @return the path inside the application, or {@code null} for an external collector.
	 */
	String getMountPath()
	{
		return uri instanceof RelativeURICSPValue ? uri.toString() : null;
	}

	@Override
	public String toString()
	{
		return name;
	}
}
