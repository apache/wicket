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

import org.apache.wicket.DefaultPageManagerProvider;
import org.apache.wicket.Page;
import org.apache.wicket.examples.WicketExampleApplication;
import org.apache.wicket.pageStore.IPageStore;
import org.apache.wicket.pageStore.SerializingPageStore;
import org.apache.wicket.protocol.http.WebApplication;
import org.apache.wicket.statepages.RecordStateCodec;
import org.apache.wicket.statepages.StatePages;

/**
 * Restores the page from the page store in every request. An application would rather leave the
 * latest page instance in the session, as Wicket does by default.
 */
public class StatePagesApplication extends WicketExampleApplication
{
	private final OrderRepository orders = new OrderRepository();

	/**
	 * @return the current application
	 */
	public static StatePagesApplication get()
	{
		return (StatePagesApplication)WebApplication.get();
	}

	OrderRepository getOrders()
	{
		return orders;
	}

	@Override
	public Class<? extends Page> getHomePage()
	{
		return OrdersPage.class;
	}

	@Override
	protected void init()
	{
		super.init();

		mountPage("/plain", PlainOrdersPage.class);
		mountPage("/measurements", MeasurementsPage.class);

		StatePages.setStateCodec(this, new ExternalStateCodec(new RecordStateCodec()));
		getRequestCycleListeners().add(new Measurements());
		setPageManagerProvider(new DefaultPageManagerProvider(this)
		{
			@Override
			protected IPageStore newCachingStore(IPageStore pageStore)
			{
				return pageStore;
			}

			@Override
			protected IPageStore newSerializingStore(IPageStore pageStore)
			{
				return new SerializingPageStore(pageStore,
					new Measurements.Serializer(getSerializer()));
			}
		});
	}
}
