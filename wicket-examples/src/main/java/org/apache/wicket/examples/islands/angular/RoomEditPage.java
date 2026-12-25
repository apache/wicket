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

import org.apache.wicket.RestartResponseException;
import org.apache.wicket.examples.WicketExamplePage;
import org.apache.wicket.islands.Island;
import org.apache.wicket.model.IModel;
import org.apache.wicket.request.mapper.parameter.PageParameters;

/**
 * The edit screen of a room: a Wicket page that is one island. The island's <code>save</code>
 * call changes the room and sends the browser back to the list, or rejects the changes with
 * messages the screen shows.
 */
public class RoomEditPage extends WicketExamplePage
{
	private static final long serialVersionUID = 1L;

	/**
	 * The most seats a room can have.
	 */
	static final int MAX_CAPACITY = 50;

	/**
	 * The props of the island.
	 *
	 * @param room
	 *            the room to edit
	 * @param back
	 *            the URL of the list
	 */
	public record RoomEditProps(Room room, String back) {
	}

	/**
	 * The payload of the <code>save</code> call.
	 *
	 * @param id
	 *            the id of the room
	 * @param name
	 *            its new name
	 * @param capacity
	 *            its new number of seats
	 */
	public record RoomChange(int id, String name, int capacity) {
	}

	/**
	 * @param parameters
	 *            the parameters, with the <code>id</code> of the room
	 */
	public RoomEditPage(PageParameters parameters)
	{
		super(parameters);

		int id = parameters.get("id").toInt(-1);
		if (Rooms.get().find(id).isEmpty())
		{
			throw new RestartResponseException(RoomsPage.class);
		}
		IModel<Room> room = () -> Rooms.get().find(id).orElseThrow();

		add(new Island<>("room", "room-edit", room.map(
			current -> new RoomEditProps(current, urlFor(RoomsPage.class, null).toString())))
				.onCall("save", RoomChange.class, (change, call) -> {
					String name = change.name() == null ? "" : change.name().strip();
					if (name.isEmpty())
					{
						throw call.reject("Give the room a name.");
					}
					if (change.capacity() < 1 || change.capacity() > MAX_CAPACITY)
					{
						throw call.reject("A room has between 1 and " + MAX_CAPACITY + " seats.");
					}
					if (change.id() != id || !Rooms.get().update(new Room(id, name, change.capacity())))
					{
						throw call.reject("The room is no longer there.");
					}
					setResponsePage(RoomsPage.class);
				}));
	}
}
