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

import org.apache.wicket.protocol.http.ResourceIsolationRequestCycleListener;
import org.apache.wicket.protocol.ws.api.WebSocketMessageBroadcastHandler;
import org.apache.wicket.protocol.ws.api.WebSocketRequestHandler;
import org.apache.wicket.request.IRequestHandler;

/**
 * A specialization of {@link ResourceIsolationRequestCycleListener} that should be
 * used when the application uses Web Sockets.
 *
 * <p>The HTTP upgrade request that opens a connection brings <em>Origin</em> and/or
 * <em>Fetch Metadata</em> in its headers, and it is checked when the connection to a page is
 * opened: the servlet container handles that request, so the
 * {@link org.apache.wicket.protocol.ws.api.AbstractWebSocketProcessor} asks
 * {@link #isListenerInvocationAllowed(jakarta.servlet.http.HttpServletRequest, org.apache.wicket.request.component.IRequestablePage)}
 * about it, and a refused connection is closed before any message reaches the page. The Web
 * socket frames that follow bring no headers of their own, so {@link WebSocketRequestHandler} and
 * {@link WebSocketMessageBroadcastHandler} are not checked again.</p>
 * <p>{@link ResourceIsolationRequestCycleListener} checks the connection in the same way.</p>
 *
 * @deprecated {@link ResourceIsolationRequestCycleListener} skips these handlers itself, because
 *             they are {@link org.apache.wicket.protocol.http.IResourceIsolationExempt}, and
 *             {@link org.apache.wicket.protocol.http.WebApplication} registers it by default. Use
 *             it, configured through
 *             {@link org.apache.wicket.settings.SecuritySettings#getResourceIsolationConfiguration()}.
 */
@Deprecated(since = "12.0.0", forRemoval = true)
@SuppressWarnings("removal")
public class WebSocketAwareResourceIsolationRequestCycleListener extends ResourceIsolationRequestCycleListener
{
	@Override
	protected boolean isChecked(IRequestHandler handler)
	{
		if (handler instanceof WebSocketRequestHandler || handler instanceof WebSocketMessageBroadcastHandler) {
			return false;
		}
		return super.isChecked(handler);
	}
}
