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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.stream.Stream;

/**
 * Stands in for a database, each method for one query.
 */
class OrderRepository
{
	private static final List<String> CUSTOMERS = List.of("Acme", "Blue Harbor", "Cobalt Works",
		"Delta Foods", "Evergreen", "Fjord Lines", "Granite Bros", "Hazel & Co");

	private static final List<String> CITIES = List.of("Oslo", "Lima", "Utrecht", "Kyoto");

	private static final List<String> ARTICLES = List.of("Lamp", "Desk", "Chair", "Shelf", "Rug");

	private static final Map<String, Comparator<Order>> COMPARATORS = Map.of( //
		"id", Comparator.comparing(Order::id), //
		"customer", Comparator.comparing(Order::customer), //
		"date", Comparator.comparing(Order::date), //
		"total", Comparator.comparing(Order::total));

	private final Map<Integer, Order> orders = new ConcurrentSkipListMap<>();

	OrderRepository()
	{
		Random random = new Random(42);
		for (int id = 1; id <= 200; id++)
		{
			List<Order.Line> lines = new ArrayList<>();
			for (String article : ARTICLES.subList(0, 1 + random.nextInt(ARTICLES.size())))
			{
				lines.add(new Order.Line(article, 1 + random.nextInt(9),
					BigDecimal.valueOf(500 + random.nextInt(20000), 2)));
			}
			orders.put(id,
				new Order(id, pick(CUSTOMERS, random), pick(CITIES, random),
					LocalDate.of(2026, 1, 1).plusDays(random.nextInt(300)),
					OrderStatus.values()[random.nextInt(4)], null, List.copyOf(lines)));
		}
	}

	private static String pick(List<String> values, Random random)
	{
		return values.get(random.nextInt(values.size()));
	}

	List<Order> find(String customer, OrderStatus status, String sort, boolean ascending,
		long first, long count)
	{
		Measurement.countQuery();
		Comparator<Order> comparator = COMPARATORS.get(sort);
		return matching(customer, status)
			.sorted(ascending ? comparator : comparator.reversed())
			.skip(first)
			.limit(count)
			.toList();
	}

	long count(String customer, OrderStatus status)
	{
		Measurement.countQuery();
		return matching(customer, status).count();
	}

	private Stream<Order> matching(String customer, OrderStatus status)
	{
		String part = customer == null ? "" : customer.toLowerCase(Locale.ROOT);
		return orders.values()
			.stream()
			.filter(order -> status == null || order.status() == status)
			.filter(order -> order.customer().toLowerCase(Locale.ROOT).contains(part));
	}

	Order get(int id)
	{
		Measurement.countQuery();
		return orders.get(id);
	}

	void update(int id, OrderStatus status, String note)
	{
		Measurement.countQuery();
		orders.computeIfPresent(id, (key, order) -> order.with(status, note));
	}
}
