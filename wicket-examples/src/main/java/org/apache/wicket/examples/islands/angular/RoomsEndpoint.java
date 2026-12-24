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
package org.apache.wicket.examples.islands.angular;

import java.util.List;

import org.apache.wicket.core.request.handler.BookmarkablePageRequestHandler;
import org.apache.wicket.core.request.handler.PageProvider;
import org.apache.wicket.islands.IPagelessEndpoint;
import org.apache.wicket.islands.PagelessCall;
import org.apache.wicket.request.Url;
import org.apache.wicket.request.cycle.RequestCycle;
import org.apache.wicket.request.mapper.parameter.PageParameters;

/**
 * The rooms of the session, for the list screen, each with the URL of its edit screen. The URLs
 * are absolute: the call is not made from the page's URL, so one relative to it would not
 * resolve on the page.
 */
public class RoomsEndpoint implements IPagelessEndpoint<Void, List<RoomsEndpoint.RoomRow>>
{
	/**
	 * A room in the list.
	 *
	 * @param id
	 *            the id of the room
	 * @param name
	 *            its name
	 * @param capacity
	 *            its number of seats
	 * @param editUrl
	 *            the URL of its edit screen
	 */
	public record RoomRow(int id, String name, int capacity, String editUrl)
	{
	}

	@Override
	public List<RoomRow> handle(Void request, PagelessCall call)
	{
		return Rooms.get()
			.list()
			.stream()
			.map(room -> new RoomRow(room.id(), room.name(), room.capacity(), editUrl(room)))
			.toList();
	}

	private static String editUrl(Room room)
	{
		RequestCycle cycle = RequestCycle.get();
		CharSequence relative = cycle.urlFor(new BookmarkablePageRequestHandler(
			new PageProvider(RoomEditPage.class, new PageParameters().set("id", room.id()))));
		return cycle.getUrlRenderer().renderFullUrl(Url.parse(relative));
	}
}
