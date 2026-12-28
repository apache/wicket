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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.List;

import org.apache.wicket.behavior.AbstractAjaxBehavior;
import org.apache.wicket.examples.islands.angular.RoomsEndpoint.RoomRow;
import org.apache.wicket.feedback.FeedbackMessage;
import org.apache.wicket.islands.Island;
import org.apache.wicket.request.Url;
import org.apache.wicket.request.mapper.parameter.PageParameters;
import org.apache.wicket.util.tester.FormTester;
import org.apache.wicket.util.tester.WicketTester;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AngularRoomsPageTest
{
	private static final String FORM = "dialog:overlay:dialog:content:form";

	private WicketTester tester;

	@BeforeEach
	void setUp()
	{
		tester = new WicketTester(new AngularRoomsApplication());
	}

	@AfterEach
	void tearDown()
	{
		tester.destroy();
	}

	@Test
	void listIsOneIslandWithTheRoomsEndpoint()
	{
		tester.startPage(RoomsPage.class);

		String response = tester.getLastResponseAsString();
		assertTrue(response.contains("rooms-list"), response);
		assertTrue(response.contains("\"rooms\""), response);
	}

	@Test
	void roomsEndpointGivesTheRoomsWithAbsoluteEditUrls()
	{
		tester.startPage(RoomsPage.class);
		tester.getRequest().setUrl(Url.parse("wicket-islands-call/rooms"));

		List<RoomRow> rows = new RoomsEndpoint().handle(null, null);

		assertEquals(List.of("Aquarium", "Library", "Boardroom", "Studio"),
			rows.stream().map(RoomRow::name).toList());
		assertEquals("http://localhost/context/servlet/rooms?id=1", rows.get(0).editUrl());
	}

	@Test
	void savedRoomSendsTheBrowserBackToTheList()
	{
		Island<?> island = startEdit(1);

		call(island, "save", "{\"id\":1,\"name\":\" Aquarium XL \",\"capacity\":10}");

		tester.assertRenderedPage(RoomsPage.class);
		assertEquals(new Room(1, "Aquarium XL", 10), Rooms.get().find(1).orElseThrow());
	}

	@Test
	void roomWithTooManySeatsIsRejected()
	{
		Island<?> island = startEdit(2);

		String response = call(island, "save", "{\"id\":2,\"name\":\"Library\",\"capacity\":99}");

		assertTrue(response.contains("\"kind\":\"invalid\""), response);
		assertTrue(response.contains("A room has between 1 and 50 seats."), response);
		assertEquals(4, Rooms.get().find(2).orElseThrow().capacity());
	}

	@Test
	void roomWithoutNameIsRejected()
	{
		Island<?> island = startEdit(2);

		String response = call(island, "save", "{\"id\":2,\"name\":\"  \",\"capacity\":4}");

		assertTrue(response.contains("Give the room a name."), response);
	}

	@Test
	void unknownRoomShowsTheList()
	{
		tester.startPage(RoomEditPage.class, new PageParameters().set("id", 99));

		tester.assertRenderedPage(RoomsPage.class);
	}

	@Test
	void bookingAddsTheBookingToTheList()
	{
		LocalDate start = LocalDate.now().plusDays(1);
		openBooking();
		FormTester form = tester.newFormTester(FORM);
		form.select("room", 2);
		form.setValue("dates", range(start.toString(), start.plusDays(2).toString()));
		tester.executeAjaxEvent(FORM + ":book", "click");

		tester.assertNoErrorMessage();
		assertEquals(List.of(new Booking(3, new DateRange(start, start.plusDays(2)))),
			Rooms.get().bookings());
		tester.assertComponentOnAjaxResponse("bookings");
	}

	@Test
	void bookingInThePastIsRefused()
	{
		LocalDate start = LocalDate.now().minusDays(1);

		book(range(start.toString(), start.plusDays(2).toString()));

		tester.assertErrorMessages("A booking cannot start in the past.");
	}

	@Test
	void bookingThatEndsBeforeItStartsIsRefused()
	{
		LocalDate start = LocalDate.now().plusDays(3);

		book(range(start.toString(), start.minusDays(1).toString()));

		tester.assertErrorMessages("The last day must come after the first.");
	}

	@Test
	void bookingWithoutAnEndIsRefused()
	{
		book("{\"start\":\"" + LocalDate.now().plusDays(1) + "\",\"end\":null}");

		tester.assertErrorMessages("Choose the first and the last day.");
	}

	@Test
	void instantInsteadOfADayIsRefused()
	{
		book(range("2026-12-15T23:30:00.000Z", "2026-12-17T23:30:00.000Z"));

		assertFalse(tester.getFeedbackMessages(message -> message.getLevel() ==
			FeedbackMessage.ERROR).isEmpty());
		assertTrue(Rooms.get().bookings().isEmpty());
	}

	private Island<?> startEdit(int id)
	{
		RoomEditPage page = tester.startPage(RoomEditPage.class,
			new PageParameters().set("id", id));
		return (Island<?>)page.get("room");
	}

	private void openBooking()
	{
		tester.startPage(BookingsPage.class);
		tester.clickLink("book");
	}

	private void book(String dates)
	{
		openBooking();
		FormTester form = tester.newFormTester(FORM);
		form.select("room", 0);
		form.setValue("dates", dates);
		tester.executeAjaxEvent(FORM + ":book", "click");
	}

	private static String range(String start, String end)
	{
		return "{\"start\":\"" + start + "\",\"end\":\"" + end + "\"}";
	}

	private String call(Island<?> island, String name, String payload)
	{
		Url url = Url.parse(
			island.getBehaviors(AbstractAjaxBehavior.class).get(0).getCallbackUrl());
		tester.getRequest().setMethod("POST");
		tester.getRequest().getPostParameters().setParameterValue("island-call", name);
		tester.getRequest().getPostParameters().setParameterValue("island-call-id", "1");
		tester.getRequest().getPostParameters().setParameterValue("island-key", island.getKey());
		tester.getRequest().getPostParameters().setParameterValue("island-payload", payload);
		tester.executeAjaxUrl(url);
		return tester.getLastResponseAsString();
	}
}
