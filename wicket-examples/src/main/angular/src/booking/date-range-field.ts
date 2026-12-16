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

import { Component, ViewEncapsulation } from '@angular/core';
import { ReactiveFormsModule } from '@angular/forms';
import { MatFormFieldModule } from '@angular/material/form-field';
import { injectFormState } from '@apache-wicket/islands-angular';
import { islandFormControl } from '@apache-wicket/islands-angular/forms';
import { Temporal } from 'temporal-polyfill';
import { DateRangeInput, type DateRangeValue } from './date-range-input';

/**
 * The value of the form island, as JSON gives the Java record of two <code>LocalDate</code>s.
 */
interface DateRangeJson {
	readonly start: string | null;
	readonly end: string | null;
}

const toDate = (value: string | null): Date | null => {
	if (!value) {
		return null;
	}
	const day = Temporal.PlainDate.from(value);
	return new Date(day.year, day.month - 1, day.day);
};

const toDay = (date: Date | null): string | null => date && Temporal.PlainDate.from({
	year: date.getFullYear(), month: date.getMonth() + 1, day: date.getDate()
}).toString();

/**
 * A booking's dates, as a form island. The picker holds <code>Date</code>s at local midnight;
 * the codec turns them into the calendar days the server reads, never into UTC instants. The
 * server's validation messages arrive as the control's error <code>wicket</code>.
 * <p>
 * The island renders without the application's global styles, so it brings Material's theme
 * in its own styles, on its host, which holds the picker's overlay as well.
 */
@Component({
	selector: 'app-date-range-field',
	imports: [DateRangeInput, MatFormFieldModule, ReactiveFormsModule],
	encapsulation: ViewEncapsulation.None,
	styles: `
		@use '@angular/material' as mat;

		[data-wicket-island='date-range'] {
			@include mat.theme((color: mat.$azure-palette, typography: system-ui, density: 0));
		}
	`,
	template: `
		<app-date-range-input [formControl]="range" [label]="state().label ?? 'Dates'" />
		@for (message of range.errors?.['wicket'] ?? []; track $index) {
			<mat-error class="date-range-error">{{ message }}</mat-error>
		}
	`
})
export class DateRangeField {
	readonly state = injectFormState();

	readonly range = islandFormControl<DateRangeJson, DateRangeValue>({
		toControl: value => ({ start: toDate(value.start), end: toDate(value.end) }),
		fromControl: value => ({ start: toDay(value.start), end: toDay(value.end) })
	});
}
