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
package org.apache.wicket.statepages;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.apache.wicket.Component;
import org.apache.wicket.markup.repeater.AbstractRepeater;
import org.apache.wicket.util.visit.IVisit;

/**
 * Compares a page with a copy that was restored from its state.
 */
final class RestoreCheck
{
	private RestoreCheck()
	{
	}

	/**
	 * @param page
	 *            the page as the request left it
	 * @param restored
	 *            the copy
	 * @param configured
	 *            whether all components of the page were configured in this request, and not only
	 *            those that an Ajax request rendered. If not, only what is in rendered components is
	 *            compared, as others may lack what they add for a render.
	 * @return a description of each difference
	 */
	static List<String> differences(StatePage<?> page, StatePage<?> restored, boolean configured)
	{
		List<String> differences = new ArrayList<>();
		Map<String, Component> expected = components(page);
		Map<String, Component> actual = components(restored);

		expected.forEach((path, component) -> {
			Component other = actual.remove(path);
			if (!configured && !component.getParent().hasBeenRendered())
			{
				return;
			}
			if (other == null)
			{
				differences.add(path + " was added");
			}
			else if (component.getClass() != other.getClass())
			{
				differences.add(path + " was replaced");
			}
			else if (configured && isParentVisible(component) && isParentVisible(other))
			{
				if (component.isVisible() != other.isVisible())
				{
					differences.add(path + (component.isVisible() ? " was shown" : " was hidden"));
				}
				else if (component.isEnabled() != other.isEnabled())
				{
					differences
						.add(path + (component.isEnabled() ? " was enabled" : " was disabled"));
				}
			}
		});
		actual.forEach((path, component) -> {
			Component parent = component.getParent() == restored ? page
				: expected.get(component.getParent().getPageRelativePath());
			if (parent != null && (configured || parent.hasBeenRendered()))
			{
				differences.add(path + " was removed");
			}
		});
		return differences;
	}

	private static boolean isParentVisible(Component component)
	{
		return component.getParent().isVisibleInHierarchy();
	}

	private static Map<String, Component> components(StatePage<?> page)
	{
		Map<String, Component> components = new LinkedHashMap<>();
		page.visitChildren(Component.class, (Component component, IVisit<Void> visit) -> {
			if (!component.isAuto())
			{
				components.put(component.getPageRelativePath(), component);
			}
			if (component instanceof AbstractRepeater)
			{
				visit.dontGoDeeper();
			}
		});
		return components;
	}
}
