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

import org.apache.wicket.examples.WicketExamplePage;
import org.apache.wicket.markup.html.basic.Label;
import org.apache.wicket.markup.html.link.BookmarkablePageLink;
import org.apache.wicket.markup.html.list.ListItem;
import org.apache.wicket.markup.html.list.ListView;

/**
 * Compares what the requests to the {@link OrdersPage} and the {@link PlainOrdersPage} cost.
 */
public class MeasurementsPage extends WicketExamplePage
{
	private static final long serialVersionUID = 1L;

	public MeasurementsPage()
	{
		add(new BookmarkablePageLink<Void>("statePage", OrdersPage.class));
		add(new BookmarkablePageLink<Void>("plain", PlainOrdersPage.class));
		add(new ListView<>("requests", Measurements::latest)
		{
			private static final long serialVersionUID = 1L;

			@Override
			protected void populateItem(ListItem<Measurement> item)
			{
				Measurement measurement = item.getModelObject();
				item.add(new Label("page", measurement.page));
				item.add(new Label("event", measurement.event));
				item.add(new Label("queries", measurement.queries));
				item.add(new Label("storedBytes", measurement.storedBytes));
				item.add(new Label("externalBytes", measurement.externalBytes));
				item.add(new Label("restoreMicros", measurement.restoreMicros));
				item.add(new Label("requestMicros", measurement.requestMicros));
				item.add(new Label("storeMicros", measurement.storeMicros));
			}
		});
	}
}
