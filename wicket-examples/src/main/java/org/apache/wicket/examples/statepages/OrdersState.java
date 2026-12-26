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

import java.io.Serializable;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * What the user did on a page with orders. The orders themselves are not part of it. Only the
 * {@link PlainOrdersPage} needs it to be serializable.
 *
 * @param customer
 *            the part of the name that is filtered by
 * @param status
 *            the status that is filtered by
 * @param sort
 *            the property the table is sorted by
 * @param ascending
 *            the direction it is sorted in
 * @param checked
 *            the ids of the checked orders
 * @param opened
 *            the id of the order whose details are shown
 * @param tab
 *            the index of the tab of the details
 * @param edit
 *            what is edited in the dialog, <code>null</code> when it is closed
 */
record OrdersState(String customer, OrderStatus status, String sort, boolean ascending,
	Set<Integer> checked, Integer opened, int tab, Edit edit) implements Serializable
{
	record Edit(int order, OrderStatus status, String note) implements Serializable
	{
		Edit withStatus(OrderStatus status)
		{
			return new Edit(order, status, note);
		}

		Edit withNote(String note)
		{
			return new Edit(order, status, note);
		}
	}

	OrdersState()
	{
		this(null, null, "id", true, Set.of(), null, 0, null);
	}

	OrdersState withCustomer(String customer)
	{
		return new OrdersState(customer, status, sort, ascending, checked, opened, tab, edit);
	}

	OrdersState withStatus(OrderStatus status)
	{
		return new OrdersState(customer, status, sort, ascending, checked, opened, tab, edit);
	}

	OrdersState withSort(String sort, boolean ascending)
	{
		return new OrdersState(customer, status, sort, ascending, checked, opened, tab, edit);
	}

	OrdersState withChecked(Set<Integer> checked)
	{
		return new OrdersState(customer, status, sort, ascending, checked, opened, tab, edit);
	}

	OrdersState withChecked(int order, boolean check)
	{
		Set<Integer> changed = new LinkedHashSet<>(checked);
		if (check)
		{
			changed.add(order);
		}
		else
		{
			changed.remove(order);
		}
		return withChecked(changed);
	}

	OrdersState withOpened(Integer opened)
	{
		return new OrdersState(customer, status, sort, ascending, checked, opened, tab, edit);
	}

	OrdersState withTab(int tab)
	{
		return new OrdersState(customer, status, sort, ascending, checked, opened, tab, edit);
	}

	OrdersState withEdit(Edit edit)
	{
		return new OrdersState(customer, status, sort, ascending, checked, opened, tab, edit);
	}
}
