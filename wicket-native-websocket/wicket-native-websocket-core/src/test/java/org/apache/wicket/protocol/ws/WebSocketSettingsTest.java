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

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.apache.wicket.request.Url;
import org.apache.wicket.util.tester.WicketTester;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Tests for {@link WebSocketSettings}
 */
class WebSocketSettingsTest
{
	private WicketTester tester;

	@BeforeEach
	void before()
	{
		tester = new WicketTester();
	}

	@AfterEach
	void after()
	{
		tester.destroy();
	}

	/**
	 * The base url is written into a script, where the browser does not decode character entities.
	 */
	@Test
	void baseUrlIsNotEscapedAsMarkup()
	{
		tester.getRequestCycle().getUrlRenderer().setBaseUrl(Url.parse("page?0&first=1&second=2"));

		assertEquals("page?0&first=1&second=2",
			new WebSocketSettings().getBaseUrl().toString());
	}
}
