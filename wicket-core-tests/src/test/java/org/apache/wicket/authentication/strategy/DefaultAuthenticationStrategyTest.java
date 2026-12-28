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
package org.apache.wicket.authentication.strategy;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.ArrayList;
import java.util.List;

import jakarta.servlet.http.Cookie;

import org.apache.wicket.protocol.http.mock.MockHttpServletResponse;
import org.apache.wicket.protocol.http.servlet.ServletWebRequest;
import org.apache.wicket.protocol.http.servlet.ServletWebResponse;
import org.apache.wicket.request.cycle.RequestCycle;
import org.apache.wicket.util.crypt.NoCrypt;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.Test;

/**
 * Tests {@link DefaultAuthenticationStrategy}
 */
class DefaultAuthenticationStrategyTest extends WicketTestCase
{
	private static final String COOKIE = "LoggedIn";

	private final DefaultAuthenticationStrategy strategy = new DefaultAuthenticationStrategy(COOKIE,
		new NoCrypt());

	@Test
	void loadAfterRemoveInTheSameRequest()
	{
		tester.getRequest().addCookie(new Cookie(COOKIE, strategy.encode("user", "password")));
		assertArrayEquals(new String[] { "user", "password" }, strategy.load());

		strategy.remove();

		assertNull(strategy.load());
	}

	@Test
	void removeDoesNotSendTheCredentialsWithoutBuffer()
	{
		tester.getRequest().addCookie(new Cookie(COOKIE, strategy.encode("user", "password")));
		List<Cookie> sent = new ArrayList<>();
		MockHttpServletResponse servletResponse = new MockHttpServletResponse(tester.getRequest())
		{
			@Override
			public void addCookie(Cookie cookie)
			{
				sent.add((Cookie)cookie.clone());
			}
		};
		RequestCycle cycle = tester.getRequestCycle();
		cycle.setResponse(
			new ServletWebResponse((ServletWebRequest)cycle.getRequest(), servletResponse));

		strategy.remove();

		assertEquals(1, sent.size());
		assertEquals(COOKIE, sent.get(0).getName());
		assertNull(sent.get(0).getValue());
		assertEquals(0, sent.get(0).getMaxAge());
	}
}
