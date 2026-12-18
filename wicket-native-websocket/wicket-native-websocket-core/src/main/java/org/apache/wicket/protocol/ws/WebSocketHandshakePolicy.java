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
import org.apache.wicket.request.http.WebRequest;
import org.apache.wicket.util.lang.Args;
import org.apache.wicket.util.string.Strings;

/**
 * Consults another {@link IResourceIsolationPolicy} only for a WebSocket handshake, and answers
 * {@link ResourceIsolationOutcome#UNKNOWN UNKNOWN} for every other request.
 * <p>
 * A request is a handshake when it carries the {@link #CONFIRMED_HANDSHAKE_ATTRIBUTE} attribute, or
 * when it is a {@code GET} that carries {@code Upgrade: websocket}, {@code Sec-WebSocket-Key} and
 * {@code Sec-WebSocket-Version}, as RFC 6455 requires. A browser does not let a page set any of
 * these headers, and a client cannot set a request attribute, so a page cannot make another
 * request look like a handshake to have it judged by the policy this one consults.
 * <p>
 * {@code wicket-native-websocket} adds one of these, consulting
 * {@link org.apache.wicket.protocol.http.OriginResourceIsolationPolicy}, as a
 * {@link org.apache.wicket.protocol.http.ResourceIsolationConfiguration#addFallbackPolicies(IResourceIsolationPolicy...)
 * fallback policy}: some browsers send no Fetch Metadata with a handshake, but every browser sends
 * {@code Origin}.
 * <p>
 * That fallback accepts only the origin the handshake was sent to. An application that accepts
 * other origins, for example with
 * {@link org.apache.wicket.protocol.http.FetchMetadataResourceIsolationPolicy#setSameSiteAllowed(boolean)},
 * accepts them on a handshake without Fetch Metadata by adding a policy of its own, which is
 * consulted before the fallback:
 *
 * <pre>
 * getSecuritySettings().getResourceIsolationConfiguration().setPolicies(
 * 	new FetchMetadataResourceIsolationPolicy().setSameSiteAllowed(true),
 * 	new WebSocketHandshakePolicy(
 * 		new OriginResourceIsolationPolicy().addAcceptedOrigin("example.com")));
 * </pre>
 * <p>
 * A handshake whose {@code Origin} is {@code null} comes from an opaque origin, such as a sandboxed
 * frame, and is {@link ResourceIsolationOutcome#DISALLOWED DISALLOWED} without consulting the
 * other policy, so that it is refused even when the application lets requests with an
 * {@code UNKNOWN} outcome through.
 *
 * @since 12.0.0
 */
public class WebSocketHandshakePolicy implements IResourceIsolationPolicy
{
	/**
	 * The name of the request attribute that marks a request as a WebSocket handshake the container
	 * has accepted. The native WebSocket support sets it on the handshake it asks the
	 * {@link org.apache.wicket.protocol.http.ResourceIsolationRequestCycleListener} about, because a
	 * handshake over HTTP/2 (RFC 8441) carries neither {@code Upgrade} nor
	 * {@code Sec-WebSocket-Key}.
	 * <p>
	 * It is public only because the WebSocket processor and this policy live in different
	 * packages. An application must not set it: a request that carries it is judged as a handshake
	 * whatever its headers say.
	 */
	public static final String CONFIRMED_HANDSHAKE_ATTRIBUTE = WebSocketHandshakePolicy.class
		.getName() + ".confirmedHandshake";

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
		if (!isHandshake(request))
		{
			return ResourceIsolationOutcome.UNKNOWN;
		}
		return hasOpaqueOrigin(request) ? ResourceIsolationOutcome.DISALLOWED
			: delegate.isRequestAllowed(request, targetPage);
	}

	@Override
	public ResourceIsolationOutcome isRequestAllowed(HttpServletRequest request,
		IRequestablePage targetPage, RequestType requestType)
	{
		if (!isHandshake(request))
		{
			return ResourceIsolationOutcome.UNKNOWN;
		}
		return hasOpaqueOrigin(request) ? ResourceIsolationOutcome.DISALLOWED
			: delegate.isRequestAllowed(request, targetPage, requestType);
	}

	private static boolean hasOpaqueOrigin(HttpServletRequest request)
	{
		return "null".equals(request.getHeader(WebRequest.HEADER_ORIGIN));
	}

	/**
	 * @param request
	 *            the request
	 * @return whether {@code request} is a WebSocket handshake
	 */
	public static boolean isHandshake(HttpServletRequest request)
	{
		if (Boolean.TRUE.equals(request.getAttribute(CONFIRMED_HANDSHAKE_ATTRIBUTE)))
		{
			return true;
		}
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
