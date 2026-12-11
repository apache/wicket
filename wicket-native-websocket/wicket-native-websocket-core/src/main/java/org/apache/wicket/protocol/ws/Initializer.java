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
package org.apache.wicket.protocol.ws;

import org.apache.wicket.Application;
import org.apache.wicket.IInitializer;
import org.apache.wicket.protocol.http.OriginResourceIsolationPolicy;

/**
 * Initializer of the native WebSocket support. It adds a
 * {@link org.apache.wicket.protocol.http.ResourceIsolationConfiguration#addFallbackPolicies(org.apache.wicket.protocol.http.IResourceIsolationPolicy...)
 * fallback policy} that judges a WebSocket handshake by its {@code Origin} when it carries no Fetch
 * Metadata, as Chromium's handshakes do not.
 *
 * @see WebSocketHandshakePolicy
 * @since 12.0.0
 */
public class Initializer implements IInitializer
{
	@Override
	public void init(Application application)
	{
		application.getSecuritySettings()
			.getResourceIsolationConfiguration()
			.addFallbackPolicies(new WebSocketHandshakePolicy(new OriginResourceIsolationPolicy()));
	}

	@Override
	public void destroy(Application application)
	{
	}

	@Override
	public String toString()
	{
		return "Wicket native WebSocket initializer";
	}
}
