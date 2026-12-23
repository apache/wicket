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

import java.util.ArrayList;
import java.util.List;

import org.apache.wicket.MetaDataKey;
import org.apache.wicket.Session;
import org.apache.wicket.core.request.handler.IPageRequestHandler;
import org.apache.wicket.core.request.handler.ListenerRequestHandler;
import org.apache.wicket.request.IRequestHandler;
import org.apache.wicket.request.cycle.IRequestCycleListener;
import org.apache.wicket.request.cycle.RequestCycle;
import org.apache.wicket.serialize.ISerializer;

/**
 * Keeps the latest measurements of a session.
 */
class Measurements implements IRequestCycleListener
{
	private static final int LIMIT = 40;

	private static final MetaDataKey<ArrayList<Measurement>> KEY = new MetaDataKey<>()
	{
		private static final long serialVersionUID = 1L;
	};

	static List<Measurement> latest()
	{
		ArrayList<Measurement> latest = Session.get().getMetaData(KEY);
		return latest == null ? List.of() : List.copyOf(latest);
	}

	@Override
	public void onBeginRequest(RequestCycle cycle)
	{
		Measurement.begin(cycle);
	}

	@Override
	public void onRequestHandlerExecuted(RequestCycle cycle, IRequestHandler handler)
	{
		if (handler instanceof IPageRequestHandler pageHandler &&
			(pageHandler.getPageClass() == OrdersPage.class ||
				pageHandler.getPageClass() == PlainOrdersPage.class))
		{
			String event = handler instanceof ListenerRequestHandler listener
				? listener.getComponentPath()
				: "render";
			Measurement measurement = Measurement.get();
			if (measurement.page == null)
			{
				ArrayList<Measurement> latest = new ArrayList<>(latest());
				latest.add(0, measurement);
				if (latest.size() > LIMIT)
				{
					latest.remove(LIMIT);
				}
				Session.get().setMetaData(KEY, latest);
			}
			measurement.handled(pageHandler.getPageClass().getSimpleName(),
				measurement.event == null ? event : measurement.event);
		}
	}

	/**
	 * Measures what goes into the page store and comes out of it.
	 */
	record Serializer(ISerializer delegate) implements ISerializer
	{
		@Override
		public byte[] serialize(Object object)
		{
			long start = System.nanoTime();
			byte[] data = delegate.serialize(object);
			if (RequestCycle.get() != null)
			{
				Measurement.get().storeMicros = Measurement.microsSince(start);
				Measurement.get().storedBytes = data.length;
			}
			return data;
		}

		@Override
		public Object deserialize(byte[] data)
		{
			long start = System.nanoTime();
			Object object = delegate.deserialize(data);
			if (RequestCycle.get() != null)
			{
				Measurement.get().restoreMicros = Measurement.microsSince(start);
			}
			return object;
		}
	}
}
