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

import { DestroyRef, effect, inject, untracked } from '@angular/core';
import { FormControl } from '@angular/forms';
import { jsonEqual } from './binding.mts';
import { injectFormState, injectFormValue } from './island.mts';

/**
 * Converts between the value of a form island, as JSON gives it, and the value of a control,
 * such as a date picker's `Date`. What `fromControl` returns is written with `JSON.stringify`.
 */
export interface IslandFormCodec<T, C> {
	toControl(value: T): C;
	fromControl(value: C): T;
}

/**
 * A `FormControl` kept in sync with the value of the form island, in both directions, for a
 * control value accessor such as a date picker. It is disabled when the form component is, and
 * holds the server's feedback messages as its error `wicket`, `{ wicket: readonly string[] }`.
 * The messages are plain text, never HTML: a template that renders them as HTML must escape them.
 *
 * @param codec converts between the form value and the control's value; without it the control
 *     holds the form value as it is
 */
export function islandFormControl<T, C = T>(codec?: IslandFormCodec<T, C>): FormControl<C | null> {
	const value = injectFormValue<T>();
	const state = injectFormState();
	const toControl = (v: T | undefined): C | null =>
		v === undefined || v === null ? null : codec ? codec.toControl(v) : v as unknown as C;
	const fromControl = (c: C | null): T | undefined =>
		c === null ? undefined : codec ? codec.fromControl(c) : c as unknown as T;
	const control = new FormControl<C | null>(toControl(untracked(value)));
	const subscription = control.valueChanges.subscribe(next => value.set(fromControl(next)));
	inject(DestroyRef).onDestroy(() => subscription.unsubscribe());
	effect(() => {
		const current = value() ?? undefined;
		untracked(() => {
			// The value the control gave, written back, would undo what the user is typing
			if (!jsonEqual(current, fromControl(control.value))) {
				control.setValue(toControl(current), { emitEvent: false });
			}
		});
	});
	effect(() => {
		const { enabled, errors } = state();
		untracked(() => {
			if (enabled && control.disabled) {
				control.enable({ emitEvent: false });
			} else if (!enabled && control.enabled) {
				control.disable({ emitEvent: false });
			}
			if (errors.length > 0) {
				control.setErrors({ wicket: errors });
				control.markAsTouched();
			} else if (control.hasError('wicket')) {
				control.setErrors(null);
				control.updateValueAndValidity({ emitEvent: false });
			}
		});
	});
	return control;
}
