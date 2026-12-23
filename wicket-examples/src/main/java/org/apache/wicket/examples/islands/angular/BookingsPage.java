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

import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;

import org.apache.wicket.ajax.AjaxRequestTarget;
import org.apache.wicket.ajax.markup.html.AjaxLink;
import org.apache.wicket.examples.WicketExamplePage;
import org.apache.wicket.extensions.ajax.markup.html.modal.ModalDialog;
import org.apache.wicket.extensions.ajax.markup.html.modal.theme.DefaultTheme;
import org.apache.wicket.markup.html.WebMarkupContainer;
import org.apache.wicket.markup.html.basic.Label;
import org.apache.wicket.markup.html.link.BookmarkablePageLink;
import org.apache.wicket.markup.html.list.ListItem;
import org.apache.wicket.markup.html.list.ListView;

/**
 * The bookings: a plain Wicket page whose dialog holds a Wicket form with a form island, the
 * Angular Material date range picker.
 */
public class BookingsPage extends WicketExamplePage
{
	private static final long serialVersionUID = 1L;

	private static final DateTimeFormatter DAYS = DateTimeFormatter.ofLocalizedDate(
		FormatStyle.MEDIUM);

	public BookingsPage()
	{
		WebMarkupContainer bookings = new WebMarkupContainer("bookings");
		bookings.setOutputMarkupId(true);
		add(bookings);
		WebMarkupContainer table = new WebMarkupContainer("table")
		{
			private static final long serialVersionUID = 1L;

			@Override
			protected void onConfigure()
			{
				super.onConfigure();
				setVisible(!Rooms.get().bookings().isEmpty());
			}
		};
		bookings.add(table);
		table.add(new ListView<>("booking", () -> Rooms.get().bookings())
		{
			private static final long serialVersionUID = 1L;

			@Override
			protected void populateItem(ListItem<Booking> item)
			{
				Booking booking = item.getModelObject();
				item.add(new Label("room",
					Rooms.get().find(booking.roomId()).map(Room::name).orElse("?")));
				item.add(new Label("dates", booking.dates().start().format(DAYS) + " - " +
					booking.dates().end().format(DAYS)));
			}
		});
		bookings.add(new WebMarkupContainer("none")
		{
			private static final long serialVersionUID = 1L;

			@Override
			protected void onConfigure()
			{
				super.onConfigure();
				setVisible(Rooms.get().bookings().isEmpty());
			}
		});

		ModalDialog dialog = new ModalDialog("dialog");
		dialog.add(new DefaultTheme());
		dialog.closeOnEscape();
		dialog.trapFocus();
		add(dialog);

		add(new AjaxLink<Void>("book")
		{
			private static final long serialVersionUID = 1L;

			@Override
			public void onClick(AjaxRequestTarget target)
			{
				dialog.open(new BookingPanel(ModalDialog.CONTENT_ID)
				{
					private static final long serialVersionUID = 1L;

					@Override
					protected void onBooked(AjaxRequestTarget target)
					{
						dialog.close(target);
						target.add(bookings);
					}

					@Override
					protected void onCancel(AjaxRequestTarget target)
					{
						dialog.close(target);
					}
				}, target);
			}
		});
		add(new BookmarkablePageLink<>("rooms", RoomsPage.class));
	}
}
