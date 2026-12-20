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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.apache.wicket.mock.MockApplication;
import org.apache.wicket.protocol.http.WebApplication;
import org.apache.wicket.protocol.ws.WebSocketSettings;
import org.apache.wicket.protocol.ws.api.WebSocketConnectionOriginFilter;
import org.apache.wicket.request.resource.ByteArrayResource;
import org.apache.wicket.util.tester.WicketTester;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * A connection that names a shared resource which is not a WebSocketResource is closed when it is
 * opened, instead of being accepted and answered with an error page.
 */
class WebSocketResourceNotFoundTest
{
	private static final String PLAIN = "plain";

	private final List<String> messages = new ArrayList<>();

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

				getSharedResources().add(PLAIN, new ByteArrayResource("text/plain", new byte[] { 1 }));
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
	void aResourceThatIsNotRegisteredIsRefused()
	{
		assertRefused(connect("missing"));
	}

	@Test
	void aSharedResourceThatIsNotAWebSocketResourceIsRefused()
	{
		assertRefused(connect(PLAIN));
	}

	private WebSocketTester connect(String resourceName)
	{
		return new WebSocketTester(tester, resourceName)
		{
			@Override
			protected void onOutMessage(String message)
			{
				messages.add(message);
			}
		};
	}

	private void assertRefused(WebSocketTester webSocketTester)
	{
		assertFalse(webSocketTester.isConnectionOpen());
		assertEquals(WebSocketConnectionOriginFilter.POLICY_VIOLATION_ERROR_CODE,
			webSocketTester.getCloseCode());
		assertEquals("Resource not found", webSocketTester.getCloseReason());
		assertTrue(messages.isEmpty());
		assertTrue(WebSocketSettings.Holder.get(tester.getApplication())
			.getConnectionRegistry()
			.getConnections(tester.getApplication())
			.isEmpty());
	}
}
