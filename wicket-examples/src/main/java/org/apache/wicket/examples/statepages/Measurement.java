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

import org.apache.wicket.MetaDataKey;
import org.apache.wicket.request.cycle.RequestCycle;

/**
 * What a request to one of the pages with orders cost.
 */
class Measurement implements Serializable
{
	private static final long serialVersionUID = 1L;

	private static final MetaDataKey<Measurement> KEY = new MetaDataKey<>()
	{
		private static final long serialVersionUID = 1L;
	};

	private final long start = System.nanoTime();

	private int allQueries;

	String page;

	String event;

	int queries;

	long requestMicros;

	long restoreMicros;

	long storeMicros;

	int storedBytes;

	int externalBytes;

	/**
	 * @return the one of the current request
	 */
	static Measurement get()
	{
		RequestCycle cycle = RequestCycle.get();
		Measurement measurement = cycle.getMetaData(KEY);
		if (measurement == null)
		{
			measurement = new Measurement();
			cycle.setMetaData(KEY, measurement);
		}
		return measurement;
	}

	static void begin(RequestCycle cycle)
	{
		cycle.setMetaData(KEY, new Measurement());
	}

	static void countQuery()
	{
		if (RequestCycle.get() != null)
		{
			get().allQueries++;
		}
	}

	/**
	 * Ends the measurement of the request itself, before the development mode restores the page
	 * once more to check it.
	 */
	void handled(String page, String event)
	{
		this.page = page;
		this.event = event;
		queries = allQueries;
		requestMicros = microsSince(start);
	}

	static long microsSince(long nanos)
	{
		return (System.nanoTime() - nanos) / 1000;
	}
}
