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
package org.apache.wicket.browser.app;

import org.apache.wicket.markup.head.IHeaderResponse;
import org.apache.wicket.markup.head.JavaScriptHeaderItem;
import org.apache.wicket.markup.html.WebPage;
import org.apache.wicket.protocol.ws.api.BaseWebSocketBehavior;
import org.apache.wicket.protocol.ws.api.WebSocketRequestHandler;
import org.apache.wicket.protocol.ws.api.WebSocketResource;
import org.apache.wicket.protocol.ws.api.message.TextMessage;

/**
 * A page with a WebSocket connection to a {@link WebSocketResource}, which answers a message with
 * two scripts: one that sets {@code window.prepended}, and one that sets {@code window.finished}.
 */
public class ResourceSocketPage extends WebPage
{
	private static final long serialVersionUID = 1L;

	static final String RESOURCE = "scripts";

	/**
	 * Construct.
	 */
	public ResourceSocketPage()
	{
		add(new BaseWebSocketBehavior(RESOURCE));
	}

	@Override
	public void renderHead(IHeaderResponse response)
	{
		super.renderHead(response);
		response.render(JavaScriptHeaderItem.forReference(SocketPage.EVENTS));
	}

	static class ScriptResource extends WebSocketResource
	{
		private static final long serialVersionUID = 1L;

		@Override
		protected void onMessage(WebSocketRequestHandler handler, TextMessage message)
		{
			handler.prependJavaScript("window.prepended = true;");
			handler.appendJavaScript("window.finished = true;");
		}
	}
}
