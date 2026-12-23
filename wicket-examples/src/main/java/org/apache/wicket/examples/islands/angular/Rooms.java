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

import java.io.Serializable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.apache.wicket.MetaDataKey;
import org.apache.wicket.Session;

/**
 * The rooms and bookings of a session. Every session starts with the same rooms, so visitors of
 * the example do not see each other's changes.
 */
public class Rooms implements Serializable
{
	private static final long serialVersionUID = 1L;

	private static final MetaDataKey<Rooms> KEY = new MetaDataKey<>()
	{
		private static final long serialVersionUID = 1L;
	};

	private final Map<Integer, Room> rooms = new LinkedHashMap<>();

	private final List<Booking> bookings = new ArrayList<>();

	private Rooms()
	{
		for (Room room : List.of(new Room(1, "Aquarium", 8), new Room(2, "Library", 4),
			new Room(3, "Boardroom", 14), new Room(4, "Studio", 2)))
		{
			rooms.put(room.id(), room);
		}
	}

	/**
	 * @return the rooms of the current session, which are created on first use
	 */
	public static Rooms get()
	{
		Session session = Session.get();
		synchronized (session)
		{
			Rooms current = session.getMetaData(KEY);
			if (current == null)
			{
				session.bind();
				current = new Rooms();
				session.setMetaData(KEY, current);
			}
			return current;
		}
	}

	/**
	 * @return the rooms, in their order
	 */
	public synchronized List<Room> list()
	{
		return List.copyOf(rooms.values());
	}

	/**
	 * @param id
	 *            the id of a room
	 * @return the room, if there is one with the id
	 */
	public synchronized Optional<Room> find(int id)
	{
		return Optional.ofNullable(rooms.get(id));
	}

	/**
	 * Replaces a room by its changed version.
	 *
	 * @param room
	 *            the changed room
	 * @return whether the room was there to change
	 */
	public synchronized boolean update(Room room)
	{
		boolean present = rooms.replace(room.id(), room) != null;
		Session.get().dirty();
		return present;
	}

	/**
	 * @return the bookings, in the order they were made
	 */
	public synchronized List<Booking> bookings()
	{
		return List.copyOf(bookings);
	}

	/**
	 * Books a room.
	 *
	 * @param booking
	 *            the booking
	 */
	public synchronized void book(Booking booking)
	{
		bookings.add(booking);
		Session.get().dirty();
	}
}
