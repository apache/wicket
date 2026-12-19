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

import { Component, DestroyRef, forwardRef, inject, input } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { type ControlValueAccessor, FormControl, FormGroup, NG_VALUE_ACCESSOR,
	ReactiveFormsModule } from '@angular/forms';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MatFormFieldModule } from '@angular/material/form-field';

/**
 * The value of a date range input.
 */
export interface DateRangeValue {
	readonly start: Date | null;
	readonly end: Date | null;
}

/**
 * Material's date range picker as one form control. The picker binds a group of two controls,
 * one per date, so it takes this wrapper to hold a range in a single control.
 */
@Component({
	selector: 'app-date-range-input',
	imports: [MatDatepickerModule, MatFormFieldModule, ReactiveFormsModule],
	providers: [{
		provide: NG_VALUE_ACCESSOR,
		useExisting: forwardRef(() => DateRangeInput),
		multi: true
	}],
	template: `
		<mat-form-field>
			<mat-label>{{ label() }}</mat-label>
			<mat-date-range-input [formGroup]="range" [rangePicker]="picker">
				<input matStartDate formControlName="start" placeholder="Start" (blur)="touched()">
				<input matEndDate formControlName="end" placeholder="End" (blur)="touched()">
			</mat-date-range-input>
			<mat-datepicker-toggle matIconSuffix [for]="picker" />
			<mat-date-range-picker #picker />
		</mat-form-field>
	`
})
export class DateRangeInput implements ControlValueAccessor {
	readonly label = input('');

	readonly range = new FormGroup({
		start: new FormControl<Date | null>(null),
		end: new FormControl<Date | null>(null)
	});

	private readonly destroyRef = inject(DestroyRef);

	private onTouched: () => void = () => undefined;

	writeValue(value: DateRangeValue | null): void {
		this.range.setValue({ start: value?.start ?? null, end: value?.end ?? null },
			{ emitEvent: false });
	}

	registerOnChange(onChange: (value: DateRangeValue) => void): void {
		this.range.valueChanges.pipe(takeUntilDestroyed(this.destroyRef))
			.subscribe(() => onChange(this.range.getRawValue()));
	}

	registerOnTouched(onTouched: () => void): void {
		this.onTouched = onTouched;
	}

	setDisabledState(disabled: boolean): void {
		if (disabled) {
			this.range.disable({ emitEvent: false });
		} else {
			this.range.enable({ emitEvent: false });
		}
	}

	touched(): void {
		this.onTouched();
	}
}
