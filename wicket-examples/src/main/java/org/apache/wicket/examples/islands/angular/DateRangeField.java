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

import java.time.LocalDate;

import org.apache.wicket.islands.FormIsland;
import org.apache.wicket.model.IModel;
import org.apache.wicket.validation.ValidationError;

/**
 * The days of a booking, picked with Angular Material's date range picker. The value is a
 * {@link DateRange} of two {@link LocalDate}s; the browser sends them as calendar days, never as
 * instants, so the time zone of the browser cannot move them. The rules are checked here, and
 * their messages show in the picker.
 * <p>
 * The island does not want the Angular application's global styles: it sits in a Wicket form,
 * whose page they would restyle.
 */
public class DateRangeField extends FormIsland<DateRange, Void>
{
	private static final long serialVersionUID = 1L;

	/**
	 * @param id
	 *            the component id
	 * @param model
	 *            the dates
	 */
	public DateRangeField(String id, IModel<DateRange> model)
	{
		super(id, "date-range", model, DateRange.class);
		setGlobalStyles(false);
		add(validatable -> {
			DateRange range = validatable.getValue();
			if (range.start() == null || range.end() == null)
			{
				validatable.error(new ValidationError("Choose the first and the last day."));
			}
			else if (range.start().isBefore(LocalDate.now()))
			{
				validatable.error(new ValidationError("A booking cannot start in the past."));
			}
			else if (!range.end().isAfter(range.start()))
			{
				validatable.error(new ValidationError("The last day must come after the first."));
			}
		});
	}
}
