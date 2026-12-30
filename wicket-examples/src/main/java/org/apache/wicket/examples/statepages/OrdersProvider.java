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

import java.util.Iterator;

import org.apache.wicket.extensions.markup.html.repeater.data.sort.ISortState;
import org.apache.wicket.extensions.markup.html.repeater.data.sort.SortOrder;
import org.apache.wicket.extensions.markup.html.repeater.data.table.ISortableDataProvider;
import org.apache.wicket.model.IModel;
import org.apache.wicket.model.LoadableDetachableModel;

/**
 * Finds the orders for the table. It keeps the sorting in the state of the page, unlike a
 * <code>SortableDataProvider</code>, which has a field for it.
 */
class OrdersProvider implements ISortableDataProvider<Order, String>
{
	private static final long serialVersionUID = 1L;

	private final IModel<OrdersState> state;

	OrdersProvider(IModel<OrdersState> state)
	{
		this.state = state;
	}

	private static OrderRepository repository()
	{
		return StatePagesApplication.get().getOrders();
	}

	@Override
	public Iterator<Order> iterator(long first, long count)
	{
		OrdersState current = state.getObject();
		return repository()
			.find(current.customer(), current.status(), current.sort(), current.ascending(), first,
				count)
			.iterator();
	}

	@Override
	public long size()
	{
		return repository().count(state.getObject().customer(), state.getObject().status());
	}

	@Override
	public IModel<Order> model(Order order)
	{
		int id = order.id();
		return new LoadableDetachableModel<>(order)
		{
			private static final long serialVersionUID = 1L;

			@Override
			protected Order load()
			{
				return repository().get(id);
			}
		};
	}

	@Override
	public ISortState<String> getSortState()
	{
		return new ISortState<>()
		{
			private static final long serialVersionUID = 1L;

			@Override
			public void setPropertySortOrder(String property, SortOrder order)
			{
				state.setObject(
					state.getObject().withSort(property, order != SortOrder.DESCENDING));
			}

			@Override
			public SortOrder getPropertySortOrder(String property)
			{
				OrdersState current = state.getObject();
				if (!property.equals(current.sort()))
				{
					return SortOrder.NONE;
				}
				return current.ascending() ? SortOrder.ASCENDING : SortOrder.DESCENDING;
			}
		};
	}
}
