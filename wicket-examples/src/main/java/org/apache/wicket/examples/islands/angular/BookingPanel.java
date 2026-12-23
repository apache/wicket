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

import org.apache.wicket.ajax.AjaxRequestTarget;
import org.apache.wicket.ajax.markup.html.AjaxLink;
import org.apache.wicket.ajax.markup.html.form.AjaxButton;
import org.apache.wicket.markup.html.form.ChoiceRenderer;
import org.apache.wicket.markup.html.form.DropDownChoice;
import org.apache.wicket.markup.html.form.Form;
import org.apache.wicket.markup.html.panel.FeedbackPanel;
import org.apache.wicket.markup.html.panel.Panel;
import org.apache.wicket.model.LambdaModel;
import org.apache.wicket.model.Model;

/**
 * The form of the booking dialog: a Wicket drop-down for the room next to the date range island,
 * validated and submitted together.
 */
public abstract class BookingPanel extends Panel
{
	private static final long serialVersionUID = 1L;

	/**
	 * @param id
	 *            the component id
	 */
	public BookingPanel(String id)
	{
		super(id);

		Form<BookingForm> form = new Form<>("form", Model.of(new BookingForm()));
		form.setOutputMarkupId(true);
		add(form);

		form.add(new FeedbackPanel("feedback"));
		form.add(new DropDownChoice<>("room",
			LambdaModel.of(form.getModel(), BookingForm::getRoom, BookingForm::setRoom),
			() -> Rooms.get().list(), new ChoiceRenderer<Room>()
			{
				private static final long serialVersionUID = 1L;

				@Override
				public Object getDisplayValue(Room room)
				{
					return room.name();
				}

				@Override
				public String getIdValue(Room room, int index)
				{
					return String.valueOf(room.id());
				}
			}).setRequired(true).setLabel(Model.of("Room")));
		form.add(new DateRangeField("dates",
			LambdaModel.of(form.getModel(), BookingForm::getDates, BookingForm::setDates))
				.setRequired(true)
				.setLabel(Model.of("Dates")));

		form.add(new AjaxButton("book")
		{
			private static final long serialVersionUID = 1L;

			@Override
			protected void onSubmit(AjaxRequestTarget target)
			{
				BookingForm booking = form.getModelObject();
				Rooms.get().book(new Booking(booking.getRoom().id(), booking.getDates()));
				onBooked(target);
			}

			@Override
			protected void onError(AjaxRequestTarget target)
			{
				target.add(form);
			}
		});
		form.add(new AjaxLink<Void>("cancel")
		{
			private static final long serialVersionUID = 1L;

			@Override
			public void onClick(AjaxRequestTarget target)
			{
				onCancel(target);
			}
		});
	}

	/**
	 * Called after the room was booked.
	 *
	 * @param target
	 *            the target of the request
	 */
	protected abstract void onBooked(AjaxRequestTarget target);

	/**
	 * Called when the user closes the dialog without booking.
	 *
	 * @param target
	 *            the target of the request
	 */
	protected abstract void onCancel(AjaxRequestTarget target);
}
