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

import java.util.List;
import java.util.Locale;

/**
 * A row of the table, standing in for one of a database.
 */
record Mountain(int id, String name, int height)
{
	private static final List<Mountain> ALL = List.of(
		new Mountain(1, "Everest", 8849), new Mountain(2, "K2", 8611),
		new Mountain(3, "Kangchenjunga", 8586), new Mountain(4, "Lhotse", 8516),
		new Mountain(5, "Makalu", 8485), new Mountain(6, "Cho Oyu", 8188),
		new Mountain(7, "Dhaulagiri", 8167), new Mountain(8, "Manaslu", 8163),
		new Mountain(9, "Nanga Parbat", 8126), new Mountain(10, "Annapurna", 8091),
		new Mountain(11, "Gasherbrum I", 8080), new Mountain(12, "Broad Peak", 8051),
		new Mountain(13, "Gasherbrum II", 8034), new Mountain(14, "Shishapangma", 8027));

	static List<Mountain> find(String filter)
	{
		String part = filter == null ? "" : filter.toLowerCase(Locale.ROOT);
		return ALL.stream()
			.filter(mountain -> mountain.name().toLowerCase(Locale.ROOT).contains(part))
			.toList();
	}

	static Mountain get(int id)
	{
		return ALL.get(id - 1);
	}
}
