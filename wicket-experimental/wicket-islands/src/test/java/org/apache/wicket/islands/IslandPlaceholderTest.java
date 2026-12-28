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
package org.apache.wicket.islands;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.apache.wicket.markup.MarkupException;
import org.junit.jupiter.api.Test;

/**
 * The body of an island's tag, which the root shows until the peer is mounted.
 */
class IslandPlaceholderTest extends IslandTestCase
{
	@Test
	void writesTheBodyOfTheTagIntoTheRoot()
	{
		tester.startPage(new MarkupIslandPage("<div wicket:id=\"island\">" +
			"<div class=\"skeleton\" aria-hidden=\"true\"><p>Loading &amp; more</p></div></div>",
			"island"));

		String response = tester.getLastResponseAsString();
		assertTrue(response.contains("<div " + Island.ATTR_ROOT + "><div class=\"skeleton\" " +
			"aria-hidden=\"true\"><p>Loading &amp; more</p></div></div></div>"), response);
	}

	@Test
	void leavesTheRootEmptyForAnEmptyBody()
	{
		tester.startPage(new MarkupIslandPage("<div wicket:id=\"island\"></div>", "island"));

		String response = tester.getLastResponseAsString();
		assertTrue(response.contains("<div " + Island.ATTR_ROOT + "></div></div>"), response);
	}

	@Test
	void refusesAComponentInTheBody()
	{
		MarkupException e = assertThrows(MarkupException.class,
			() -> tester.startPage(new MarkupIslandPage(
				"<div wicket:id=\"island\"><span wicket:id=\"label\"></span></div>", "island")));

		assertTrue(e.getMessage().contains("placeholder of plain HTML"), e.getMessage());
	}

	@Test
	void refusesAWicketTagInTheBody()
	{
		MarkupException e = assertThrows(MarkupException.class,
			() -> tester.startPage(new MarkupIslandPage(
				"<div wicket:id=\"island\"><wicket:message key=\"loading\"/></div>", "island")));

		assertTrue(e.getMessage().contains("placeholder of plain HTML"), e.getMessage());
	}
}
