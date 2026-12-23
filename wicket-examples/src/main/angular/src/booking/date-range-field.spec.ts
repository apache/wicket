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

import { beforeEach, describe, expect, it } from '@jest/globals';
import { TestBed } from '@angular/core/testing';
import { provideNativeDateAdapter } from '@angular/material/core';
import { mountIsland } from '@apache-wicket/islands-angular/testing';
import { DateRangeField } from './date-range-field';

function type(input: HTMLInputElement, text: string): void {
	for (let i = 1; i <= text.length; i++) {
		input.value = text.slice(0, i);
		input.dispatchEvent(new Event('input'));
	}
	input.dispatchEvent(new Event('blur'));
}

describe('the date range field', () => {
	beforeEach(() => {
		TestBed.configureTestingModule({ providers: [provideNativeDateAdapter()] });
	});

	it('gives the form the days that were typed', async () => {
		const mounted = await mountIsland(DateRangeField, { props: null, form: { value: null } });
		const [start, end] = Array.from(
			mounted.element.querySelectorAll<HTMLInputElement>('input'));

		type(start, '1/2/2027');
		type(end, '1/4/2027');
		await mounted.whenStable();

		expect(mounted.context.form?.getValue())
			.toEqual({ start: '2027-01-02', end: '2027-01-04' });
	});

	it('shows the days of the form', async () => {
		const mounted = await mountIsland(DateRangeField,
			{ props: null, form: { value: { start: '2027-01-02', end: '2027-01-04' } } });
		await mounted.whenStable();

		const [start, end] = Array.from(
			mounted.element.querySelectorAll<HTMLInputElement>('input'));
		expect([start.value, end.value]).toEqual(['1/2/2027', '1/4/2027']);
	});

	it('shows the messages of the server', async () => {
		const mounted = await mountIsland(DateRangeField, { props: null, form: { value: null } });

		mounted.setFormState({ errors: ['A booking cannot start in the past.'] });
		await mounted.whenStable();

		expect(mounted.element.querySelector('.date-range-error')?.textContent)
			.toBe('A booking cannot start in the past.');
		const error = mounted.element.querySelector('mat-form-field .date-range-error')!;
		expect(mounted.element.querySelector('mat-date-range-input')!
			.getAttribute('aria-describedby')).toContain(error.id);
		expect(mounted.element.querySelectorAll('input[aria-invalid=true]')).toHaveLength(2);

		mounted.setFormState({ errors: [] });
		await mounted.whenStable();

		expect(mounted.element.querySelector('.date-range-error')).toBeNull();
		expect(mounted.element.querySelector('input[aria-invalid=true]')).toBeNull();
	});
});
