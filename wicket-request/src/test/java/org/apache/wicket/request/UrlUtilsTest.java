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
package org.apache.wicket.request;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Tests for {@link UrlUtils}
 */
class UrlUtilsTest
{

	/**	 */
	@Test
	void isRelative()
	{
		assertTrue(UrlUtils.isRelative("./mypage?return=http://example.com"));
		assertTrue(UrlUtils.isRelative("./path/path2?param1=value1"));
		assertFalse(UrlUtils.isRelative("http://example.com"));
		assertFalse(UrlUtils.isRelative("https://example.com"));
		assertFalse(UrlUtils.isRelative("ftp://example.com"));
	}

	@Test
	void getScheme()
	{
		assertEquals("http", UrlUtils.getScheme("http://example.com"));
		assertEquals("https", UrlUtils.getScheme("HTTPS://example.com"));
		assertEquals("mailto", UrlUtils.getScheme("mailto:user@example.com"));
		assertEquals("svn+ssh", UrlUtils.getScheme("svn+ssh://example.com"));
		assertEquals("javascript", UrlUtils.getScheme("javascript:alert(1)"));
	}

	@Test
	void getSchemeIgnoresWhatABrowserIgnores()
	{
		assertEquals("javascript", UrlUtils.getScheme(" \u0001\n javascript:alert(1)"));
		assertEquals("javascript", UrlUtils.getScheme("java\tscr\r\nipt\n:alert(1)"));
		assertEquals("javascript", UrlUtils.getScheme("JavaScript:alert(1)"));
	}

	@Test
	void getSchemeOfUrlWithoutScheme()
	{
		assertNull(UrlUtils.getScheme(null));
		assertNull(UrlUtils.getScheme(""));
		assertNull(UrlUtils.getScheme("path"));
		assertNull(UrlUtils.getScheme("/path:1"));
		assertNull(UrlUtils.getScheme("./path:1"));
		assertNull(UrlUtils.getScheme("path/a:b"));
		assertNull(UrlUtils.getScheme("?time=10:30"));
		assertNull(UrlUtils.getScheme("#a:b"));
		assertNull(UrlUtils.getScheme("//example.com:8080/"));
		assertNull(UrlUtils.getScheme(":path"));
		assertNull(UrlUtils.getScheme("1a:b"));
		assertNull(UrlUtils.getScheme("java script:alert(1)"));
		assertNull(UrlUtils.getScheme("java\u00a0script:alert(1)"));
	}

	/**	 */
	@Test
	void normalizePath()
	{
		// test basic normalization
		assertEquals("/foo/bar", UrlUtils.normalizePath("foo/bar"));
		assertEquals("/foo/bar", UrlUtils.normalizePath("foo/bar/"));
		assertEquals("/foo/bar", UrlUtils.normalizePath("/foo/bar"));
		assertEquals("/foo/bar", UrlUtils.normalizePath("/foo/bar/"));

		// test empty string normalization
		assertEquals("", UrlUtils.normalizePath(null));
		assertEquals("", UrlUtils.normalizePath(""));
		assertEquals("", UrlUtils.normalizePath("/"));

		// test trimming
		assertEquals("", UrlUtils.normalizePath(" / "));
		assertEquals("/foo/bar", UrlUtils.normalizePath("  foo/bar/  "));
	}
}
