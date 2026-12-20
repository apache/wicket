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
package org.apache.wicket.protocol.ws.tester;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.apache.wicket.mock.MockApplication;
import org.apache.wicket.protocol.http.WebApplication;
import org.apache.wicket.protocol.ws.api.WebSocketRequestHandler;
import org.apache.wicket.protocol.ws.api.WebSocketResource;
import org.apache.wicket.protocol.ws.api.message.TextMessage;
import org.apache.wicket.util.tester.WicketTester;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Tests that an empty or blank text message, which RFC 6455 allows, reaches the application and
 * leaves the connection open.
 */
class WebSocketEmptyTextMessageTest
{
	private static final String RESOURCE_NAME = "echo";

	private final List<String> received = new ArrayList<>();

	private WicketTester tester;

	@BeforeEach
	void before()
	{
		WebApplication application = new MockApplication()
		{
			@Override
			protected void init()
			{
				super.init();

				getSharedResources().add(RESOURCE_NAME, new WebSocketResource()
				{
					@Override
					protected void onMessage(WebSocketRequestHandler handler, TextMessage message)
					{
						received.add(message.getText());
					}
				});
			}
		};
		tester = new WicketTester(application);
	}

	@AfterEach
	void after()
	{
		tester.destroy();
	}

	@Test
	void emptyAndBlankTextMessagesAreDelivered()
	{
		WebSocketTester webSocketTester = new WebSocketTester(tester, RESOURCE_NAME);

		webSocketTester.sendMessage("");
		webSocketTester.sendMessage("   ");

		assertEquals(List.of("", "   "), received);
		assertTrue(webSocketTester.isConnectionOpen());

		webSocketTester.destroy();
	}
}
