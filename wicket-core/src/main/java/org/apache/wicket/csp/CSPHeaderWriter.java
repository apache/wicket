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

import java.util.Objects;
import java.util.stream.Collectors;

import org.apache.wicket.request.cycle.RequestCycle;
import org.apache.wicket.request.http.WebResponse;

/**
 * Adds {@code Content-Security-Policy} and/or {@code Content-Security-Policy-Report-Only} headers
 * based on the supplied configuration, with the {@code Reporting-Endpoints} header they need.
 *
 * @author Sven Haster
 * @author Emond Papegaaij
 */
public class CSPHeaderWriter
{
	private final ContentSecurityPolicySettings<?> settings;

	public CSPHeaderWriter(ContentSecurityPolicySettings<?> settings)
	{
		this.settings = settings;
	}

	/**
	 * Writes the CSP headers for the given page
	 *
	 * @param webResponse
	 *            the response to write the headers to
	 * @param cycle
	 *            the current request cycle
	 */
	public void write(WebResponse webResponse, RequestCycle cycle)
	{
		settings.getConfiguration().entrySet().stream().filter(entry -> entry.getValue().isSet())
			.forEach(entry -> {
				CSPHeaderMode mode = entry.getKey();
				CSPHeaderConfiguration config = entry.getValue();
				String headerValue = config.renderHeaderValue(settings, cycle);
				webResponse.setHeader(mode.getHeader(), headerValue);
				if (config.isAddLegacyHeaders())
				{
					webResponse.setHeader(mode.getLegacyHeader(), headerValue);
				}
			});
		writeReportingEndpoints(webResponse, cycle);
	}

	private void writeReportingEndpoints(WebResponse webResponse, RequestCycle cycle)
	{
		String endpoints = settings.getConfiguration()
			.values()
			.stream()
			.map(CSPHeaderConfiguration::getReportingEndpoint)
			.filter(Objects::nonNull)
			.map(endpoint -> endpoint.renderDeclaration(settings, cycle))
			.distinct()
			.collect(Collectors.joining(", "));
		if (!endpoints.isEmpty())
		{
			// added, because the application may declare endpoints for other reports
			webResponse.addHeader(ReportingEndpoint.HEADER, endpoints);
		}
	}

}