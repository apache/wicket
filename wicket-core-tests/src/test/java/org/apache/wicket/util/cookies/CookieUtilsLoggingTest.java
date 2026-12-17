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
package org.apache.wicket.util.cookies;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.Test;

/**
 * Tests that {@link CookieUtils#cookieToDebugString(Cookie)} omits cookie values.
 */
class CookieUtilsLoggingTest
{
	@Test
	void debugStringOmitsCookieValueAndFormatsMetadata()
	{
		Cookie cookie = new Cookie("authToken", "s3cr3t-session-value");
		cookie.setDomain("example.org");
		cookie.setPath("/app");
		cookie.setMaxAge(3600);
		cookie.setSecure(true);
		cookie.setHttpOnly(true);

		String debug = CookieUtils.cookieToDebugString(cookie);

		assertFalse(debug.contains("s3cr3t-session-value"), debug);
		assertFalse(debug.contains("value"), debug);
		assertTrue(debug.contains("name = authToken"), debug);
		assertTrue(debug.contains("domain = example.org"), debug);
		assertTrue(debug.contains("path = /app"), debug);
		assertTrue(debug.contains("maxAge = 3600"), debug);
		assertTrue(debug.contains("secure = true"), debug);
		assertTrue(debug.contains("httpOnly = true"), debug);
	}
}
