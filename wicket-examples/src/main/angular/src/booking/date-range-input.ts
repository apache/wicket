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
import { ErrorStateMatcher } from '@angular/material/core';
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
 * one per date, so it takes this wrapper to hold a range in a single control. The errors of that
 * control are given to it, since Material shows and announces an error only inside the form field.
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
				<input matStartDate formControlName="start" placeholder="Start" (blur)="touched()"
					[errorStateMatcher]="errorState" [attr.aria-invalid]="errors().length > 0">
				<input matEndDate formControlName="end" placeholder="End" (blur)="touched()"
					[errorStateMatcher]="errorState" [attr.aria-invalid]="errors().length > 0">
			</mat-date-range-input>
			<mat-datepicker-toggle matIconSuffix [for]="picker" />
			<mat-date-range-picker #picker />
			@for (message of errors(); track $index) {
				<mat-error class="date-range-error">{{ message }}</mat-error>
			}
		</mat-form-field>
	`
})
export class DateRangeInput implements ControlValueAccessor {
	readonly label = input('');

	readonly errors = input<readonly string[]>([]);

	readonly range = new FormGroup({
		start: new FormControl<Date | null>(null),
		end: new FormControl<Date | null>(null)
	});

	private readonly defaultErrorState = inject(ErrorStateMatcher);

	readonly errorState: ErrorStateMatcher = {
		isErrorState: (control, form) => this.errors().length > 0
			|| this.defaultErrorState.isErrorState(control, form)
	};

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
