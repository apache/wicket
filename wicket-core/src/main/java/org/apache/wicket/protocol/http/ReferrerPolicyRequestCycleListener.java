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

import org.apache.wicket.request.cycle.IRequestCycleListener;
import org.apache.wicket.request.cycle.RequestCycle;
import org.apache.wicket.request.http.WebResponse;
import org.apache.wicket.util.lang.Args;

/**
 * A request cycle listener that sets the {@code Referrer-Policy} header on the response,
 * based on the {@link ReferrerPolicyConfiguration} given to it.
 * <p>
 * The header is set in {@link #onBeginRequest(RequestCycle)}, before a request handler is
 * resolved, so that it is also present on responses that never resolve a handler, such as a
 * 404 for an unknown path. A handler that sets its own {@code Referrer-Policy} header
 * afterwards overrides the configured default.
 *
 * @see ReferrerPolicyConfiguration
 * @since 12.0.0
 */
public class ReferrerPolicyRequestCycleListener implements IRequestCycleListener
{
	private final ReferrerPolicyConfiguration config;

	/**
	 * Creates a listener with the given configuration.
	 *
	 * @param config
	 *            the configuration, must not be {@code null}
	 */
	public ReferrerPolicyRequestCycleListener(ReferrerPolicyConfiguration config)
	{
		this.config = Args.notNull(config, "config");
	}

	@Override
	public void onBeginRequest(RequestCycle cycle)
	{
		if (config.isEnabled() && cycle.getResponse() instanceof WebResponse webResponse
			&& webResponse.isHeaderSupported()            && !config.isExempted(cycle.getRequest().getUrl()))
		{
			webResponse.setHeader("Referrer-Policy", config.getMode().getKeyword());
		}
	}
}
