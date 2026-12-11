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

import java.util.Enumeration;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.wicket.protocol.http.IResourceIsolationPolicy;
import org.apache.wicket.request.component.IRequestablePage;
import org.apache.wicket.util.lang.Args;
import org.apache.wicket.util.string.Strings;

/**
 * Consults another {@link IResourceIsolationPolicy} only for a WebSocket handshake, and answers
 * {@link ResourceIsolationOutcome#UNKNOWN UNKNOWN} for every other request.
 * <p>
 * A request is a handshake when it is a {@code GET} that carries {@code Upgrade: websocket},
 * {@code Sec-WebSocket-Key} and {@code Sec-WebSocket-Version}, as RFC 6455 requires. A browser does
 * not let a page set any of these headers, so a page cannot make another request look like a
 * handshake to have it judged by the policy this one consults.
 * <p>
 * {@code wicket-native-websocket} adds one of these, consulting
 * {@link org.apache.wicket.protocol.http.OriginResourceIsolationPolicy}, as a
 * {@link org.apache.wicket.protocol.http.ResourceIsolationConfiguration#addFallbackPolicies(IResourceIsolationPolicy...)
 * fallback policy}: some browsers send no Fetch Metadata with a handshake, but every browser sends
 * {@code Origin}.
 *
 * @since 12.0.0
 */
public class WebSocketHandshakePolicy implements IResourceIsolationPolicy
{
	private final IResourceIsolationPolicy delegate;

	/**
	 * Creates a policy that consults {@code delegate} for WebSocket handshakes only.
	 *
	 * @param delegate
	 *            the policy that judges a handshake
	 */
	public WebSocketHandshakePolicy(IResourceIsolationPolicy delegate)
	{
		this.delegate = Args.notNull(delegate, "delegate");
	}

	@Override
	public ResourceIsolationOutcome isRequestAllowed(HttpServletRequest request,
		IRequestablePage targetPage)
	{
		return isHandshake(request) ? delegate.isRequestAllowed(request, targetPage)
			: ResourceIsolationOutcome.UNKNOWN;
	}

	@Override
	public ResourceIsolationOutcome isRequestAllowed(HttpServletRequest request,
		IRequestablePage targetPage, RequestType requestType)
	{
		return isHandshake(request) ? delegate.isRequestAllowed(request, targetPage, requestType)
			: ResourceIsolationOutcome.UNKNOWN;
	}

	/**
	 * @param request
	 *            the request
	 * @return whether {@code request} is a WebSocket handshake
	 */
	public static boolean isHandshake(HttpServletRequest request)
	{
		return "GET".equalsIgnoreCase(request.getMethod()) &&
			upgradesToWebSocket(request.getHeaders("Upgrade")) &&
			!Strings.isEmpty(request.getHeader("Sec-WebSocket-Key")) &&
			!Strings.isEmpty(request.getHeader("Sec-WebSocket-Version"));
	}

	private static boolean upgradesToWebSocket(Enumeration<String> upgrades)
	{
		while (upgrades != null && upgrades.hasMoreElements())
		{
			for (String protocol : Strings.split(upgrades.nextElement(), ','))
			{
				if ("websocket".equalsIgnoreCase(protocol.trim()))
				{
					return true;
				}
			}
		}
		return false;
	}
}
