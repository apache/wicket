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

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.apache.wicket.statepages.IStateCodec;

/**
 * Keeps the states out of the page store, in a map that stands in for a cache like Redis. Only the
 * key of a state is stored with its page.
 */
class ExternalStateCodec implements IStateCodec
{
	private static final Duration LIFETIME = Duration.ofMinutes(30);

	private record Entry(byte[] data, Instant expires)
	{
	}

	private final Map<String, Entry> entries = new ConcurrentHashMap<>();

	private final IStateCodec format;

	/**
	 * @param format
	 *            how the states are written
	 */
	ExternalStateCodec(IStateCodec format)
	{
		this.format = format;
	}

	/**
	 * Uses a new key each time, as the user can go back to an earlier version of the page.
	 */
	@Override
	public <S> byte[] encode(S state, Class<S> type)
	{
		Instant now = Instant.now();
		entries.values().removeIf(entry -> entry.expires().isBefore(now));

		byte[] data = format.encode(state, type);
		Measurement.get().externalBytes = data.length;
		String key = UUID.randomUUID().toString();
		entries.put(key, new Entry(data, now.plus(LIFETIME)));
		return key.getBytes(StandardCharsets.UTF_8);
	}

	@Override
	public <S> S decode(byte[] data, Class<S> type)
	{
		Entry entry = entries.get(new String(data, StandardCharsets.UTF_8));
		return entry == null ? null : format.decode(entry.data(), type);
	}
}
