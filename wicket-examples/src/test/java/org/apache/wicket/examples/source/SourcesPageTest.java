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
package org.apache.wicket.examples.source;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.apache.wicket.Page;
import org.apache.wicket.examples.helloworld.HelloWorld;
import org.apache.wicket.examples.islands.taskboard.TaskBoardPage;
import org.apache.wicket.examples.islands.treasurehunt.TreasureHuntPage;
import org.apache.wicket.request.mapper.parameter.PageParameters;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.Test;

/**
 * Tests for {@link SourcesPage}.
 */
public class SourcesPageTest extends WicketTestCase
{
	private String render(String source)
	{
		return render(HelloWorld.class, source);
	}

	private String render(Class<? extends Page> page, String source)
	{
		PageParameters parameters = SourcesPage.generatePageParameters(page, source);
		tester.startPage(SourcesPage.class, parameters);
		return tester.getLastResponseAsString();
	}

	/**
	 * A resource of the package of the requested page is displayed.
	 */
	@Test
	public void sourceOfThePackageIsDisplayed()
	{
		assertFalse(render("HelloWorld.html").contains("Unable to read the source for"));
	}

	/**
	 * The island modules of the Treasure Hunt are listed and displayed with its Java source.
	 */
	@Test
	public void islandModuleIsDisplayed()
	{
		String response = render(TreasureHuntPage.class,
			"frontend/src/treasurehunt/TreasureBoard.tsx");
		assertTrue(response.contains("export default function TreasureBoard"));
		assertTrue(response.contains("frontend/src/treasurehunt/HighScoreList.tsx"));
	}

	/**
	 * The island modules of the task board are listed with its Java source.
	 */
	@Test
	public void taskBoardModulesAreDisplayed()
	{
		String response = render(TaskBoardPage.class, "frontend/src/taskboard/TaskBoard.tsx");
		assertTrue(response.contains("export default function TaskBoard"));
		assertTrue(response.contains("frontend/src/taskboard/RichTextField.tsx"));
	}

	/**
	 * An absolute class path resource outside of the package of the requested page is refused.
	 */
	@Test
	public void absoluteClassPathResourceIsRefused()
	{
		String response = render("/META-INF/NOTICE");
		assertFalse(response.contains("Apache Software Foundation (http"));
		assertTrue(response.contains("Unable to read the source for"));
	}

	/**
	 * A parent directory reference is refused.
	 */
	@Test
	public void parentDirectoryResourceIsRefused()
	{
		String response = render("../style.css");
		assertTrue(response.contains("Unable to read the source for"));
	}

	/**
	 * The close link does not need a {@code javascript:} URL, which the default Content Security
	 * Policy blocks.
	 */
	@Test
	public void closeLinkUsesAnEventHandler()
	{
		String response = render("HelloWorld.html");
		assertFalse(response.contains("javascript:"), response);
		assertTrue(response.contains("Wicket.Event.add('close', 'click'"), response);
	}
}
