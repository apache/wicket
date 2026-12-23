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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.wicket.WicketRuntimeException;
import org.junit.jupiter.api.Test;

/**
 * Tests for {@link RecordStateCodec}
 */
class RecordStateCodecTest
{
	private final RecordStateCodec codec = new RecordStateCodec();

	record Sort(String property, boolean ascending)
	{
	}

	record Everything(byte b, short s, int i, long l, float f, double d, char c, boolean z,
		Integer none, String text, DayOfWeek day, LocalDate date, BigDecimal price, Sort sort,
		List<String> list, Set<Long> set, Map<String, List<Sort>> map)
	{
	}

	record Before(String name, int page)
	{
	}

	record After(int page, String name)
	{
	}

	record Unsupported(Object anything)
	{
	}

	@Test
	void allTypes()
	{
		Everything state = new Everything((byte)-1, Short.MIN_VALUE, Integer.MAX_VALUE,
			Long.MIN_VALUE, 1.5f, Math.PI, 'ß', true, null, "Zoë", DayOfWeek.FRIDAY,
			LocalDate.of(2026, 12, 22), new BigDecimal("12.50"), new Sort("name", false),
			Arrays.asList("a", null), Set.of(5L), Map.of("k", List.of(new Sort("age", true))));

		assertEquals(state,
			codec.decode(codec.encode(state, Everything.class), Everything.class));
	}

	@Test
	void compact()
	{
		assertTrue(codec.encode(new Sort("name", true), Sort.class).length < 16);
	}

	@Test
	void changedRecordIsRefused()
	{
		byte[] data = codec.encode(new Before("Ann", 3), Before.class);

		assertThrows(WicketRuntimeException.class, () -> codec.decode(data, After.class));
	}

	@Test
	void unsupportedTypeIsRefused()
	{
		assertThrows(IllegalArgumentException.class,
			() -> codec.encode(new Unsupported("x"), Unsupported.class));
	}
}
