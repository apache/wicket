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
package org.apache.wicket.examples.statepages;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.apache.wicket.Component;
import org.apache.wicket.IPageManagerProvider;
import org.apache.wicket.MarkupContainer;
import org.apache.wicket.Page;
import org.apache.wicket.util.tester.FormTester;
import org.apache.wicket.util.tester.WicketTester;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * Uses the state page and the ordinary page with orders in the same way.
 */
class OrdersPageTest
{
	private final WicketTester tester = new WicketTester(new StatePagesApplication())
	{
		@Override
		protected IPageManagerProvider newTestPageManagerProvider()
		{
			return null;
		}
	};

	@AfterEach
	void destroy()
	{
		tester.destroy();
	}

	@Test
	void bothPagesDoTheSame()
	{
		List<Measurement> ordinary = useOrders(PlainOrdersPage.class);
		List<Measurement> state = useOrders(OrdersPage.class);

		assertEquals(events(ordinary), events(state));
		for (int i = 0; i < state.size(); i++)
		{
			Measurement measurement = state.get(i);
			int additional = measurement.event.equals("render") ? 0
				: measurement.event.contains(":rows:") ? 3 : 1;
			assertEquals(ordinary.get(i).queries + additional, measurement.queries,
				"queries of " + measurement.event);
			assertTrue(measurement.storedBytes < ordinary.get(i).storedBytes / 4,
				measurement.event + " stores " + measurement.storedBytes + " bytes instead of " +
					ordinary.get(i).storedBytes);
		}
	}

	private static List<String> events(List<Measurement> measurements)
	{
		return measurements.stream().map(measurement -> measurement.event).toList();
	}

	/**
	 * @return the measurements of the requests, the first one first
	 */
	private List<Measurement> useOrders(Class<? extends Page> page)
	{
		int before = Measurements.latest().size();
		tester.startPage(page);
		tester.assertContains("Showing 1 to 10 of 200");

		click("table:topToolbars:toolbars:2:headers:3:header:orderByLink");
		click("table:topToolbars:toolbars:1:span:navigator:navigation:1:pageLink");
		tester.assertContains("Showing 11 to 20 of 200");
		MarkupContainer rows = (MarkupContainer)tester
			.getComponentFromLastRenderedPage("orders:table:body:rows");
		Component row = rows.iterator().next();
		int order = ((Order)row.getDefaultModelObject()).id();
		String rowPath = "table:body:rows:" + row.getId() + ":cells:";

		tester.getRequest()
			.getPostParameters()
			.setParameterValue("orders:" + rowPath + "1:cell:checked", "on");
		event(rowPath + "1:cell:checked");
		tester.assertLabel("orders:ship:count", "1");
		event("ship");

		rows = (MarkupContainer)tester
			.getComponentFromLastRenderedPage("orders:table:body:rows");
		rowPath = "table:body:rows:" + rows.iterator().next().getId() + ":cells:";
		click(rowPath + "7:cell:link");
		tester.assertLabel("orders:details:id", String.valueOf(order));
		tester.assertLabel("orders:details:status", "SHIPPED");
		click("details:tabs:tabs-container:tabs:1:link");
		tester.assertVisible("orders:details:tabs:panel:city");

		click("details:edit");
		FormTester form = tester.newFormTester("orders:dialog:overlay:dialog:content:form");
		form.setValue("note", "Call first");
		event("dialog:overlay:dialog:content:form:save");
		tester.assertInvisible("orders:dialog:overlay");
		tester.assertLabel("orders:details:note", "Call first");

		List<Measurement> measurements = Measurements.latest();
		return measurements.subList(0, measurements.size() - before).reversed();
	}

	private void click(String path)
	{
		tester.clickLink("orders:" + path, true);
		reload();
	}

	private void event(String path)
	{
		tester.executeAjaxEvent("orders:" + path, "click");
		reload();
	}

	/**
	 * Each request restores another instance, and the tester doesn't take over the one of an Ajax
	 * request.
	 */
	private void reload()
	{
		Page page = tester.getLastRenderedPage();
		tester.executeUrl((page instanceof PlainOrdersPage ? "plain?" : "?") + page.getPageId());
	}
}
