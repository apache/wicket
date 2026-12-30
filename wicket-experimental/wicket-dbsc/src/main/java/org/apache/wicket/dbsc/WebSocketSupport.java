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
package org.apache.wicket.dbsc;

import org.apache.wicket.protocol.ws.api.IWebSocketConnection;
import org.apache.wicket.protocol.ws.api.WebSocketConnectionOriginFilter;
import org.apache.wicket.protocol.ws.api.WebSocketResponse;
import org.apache.wicket.request.Response;

/**
 * Closes a {@link WebSocketResponse}'s connection when {@code wicket-native-websocket-core} is on
 * the classpath, without requiring it at runtime otherwise.
 */
final class WebSocketSupport
{
	private WebSocketSupport()
	{
	}

	static boolean closeIfWebSocket(Response response)
	{
		if (response instanceof WebSocketResponse webSocketResponse)
		{
			IWebSocketConnection connection = webSocketResponse.getContainerResponse();
			if (connection != null && connection.isOpen())
			{
				connection.close(WebSocketConnectionOriginFilter.POLICY_VIOLATION_ERROR_CODE,
					"Missing bound credential");
			}
			return true;
		}
		return false;
	}
}
