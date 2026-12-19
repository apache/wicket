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
package org.apache.wicket.examples.csp;

import org.apache.wicket.request.cycle.RequestCycle;
import org.apache.wicket.request.resource.AbstractResource;

/**
 * Serves a {@link SampleFile} inline with one content type. The request parameter {@value #NO_CSP}
 * serves it without the {@code Content-Security-Policy} of the resources, and {@value #NOSNIFF}
 * with {@code X-Content-Type-Options: nosniff}.
 */
class SampleFileResource extends AbstractResource
{
	private static final long serialVersionUID = 1L;

	/** The request parameter that asks for {@code X-Content-Type-Options: nosniff}. */
	static final String NOSNIFF = "nosniff";

	/** The request parameter that asks for no {@code Content-Security-Policy} header. */
	static final String NO_CSP = "nocsp";

	private final SampleFile file;

	private final String contentType;

	SampleFileResource(SampleFile file, String contentType)
	{
		this.file = file;
		this.contentType = contentType;
	}

	@Override
	protected ResourceResponse newResourceResponse(Attributes attributes)
	{
		ResourceResponse response = new ResourceResponse();
		response.setContentType(contentType.isEmpty() ? null : contentType);
		response.disableCaching();
		if (attributes.getParameters().get(NOSNIFF).toBoolean(false))
		{
			response.getHeaders().addHeader("X-Content-Type-Options", "nosniff");
		}
		response.setWriteCallback(new WriteCallback()
		{
			@Override
			public void writeData(Attributes attributes)
			{
				attributes.getResponse().write(file.content());
			}
		});
		return response;
	}

	/**
	 * @return whether the current request asks for the {@code Content-Security-Policy} header
	 */
	boolean isServedWithCsp()
	{
		return RequestCycle.get()
			.getRequest()
			.getQueryParameters()
			.getParameterValue(NO_CSP)
			.toBoolean(false) == false;
	}
}
