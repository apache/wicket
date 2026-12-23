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

import { Component, effect, ErrorHandler, inject, input, output } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { injectIslandCalls, ISLAND_CALL_ERROR_HANDLER,
	type IslandCallErrorHandler } from '@apache-wicket/islands-angular';
import type { Room, RoomChange } from './room';

/**
 * Logs the rejections of the screen's calls, except those with messages, which the screen
 * shows.
 */
function logUnexpected(): IslandCallErrorHandler {
	const errors = inject(ErrorHandler);
	return error => {
		if (error.kind !== 'invalid') {
			errors.handleError(error);
		}
	};
}

/**
 * The edit screen of a room. Saving emits <code>save</code>, which the island forwards to the
 * server as the call of that name; the server answers with the list screen, or with messages.
 */
@Component({
	selector: 'app-room-edit',
	imports: [MatButtonModule, MatFormFieldModule, MatInputModule, ReactiveFormsModule],
	providers: [{ provide: ISLAND_CALL_ERROR_HANDLER, useFactory: logUnexpected }],
	template: `
		<form class="screen" [formGroup]="form" (ngSubmit)="submit()">
			<h2>{{ room().name }}</h2>
			<p>
				<mat-form-field>
					<mat-label>Name</mat-label>
					<input matInput formControlName="name" name="name">
				</mat-form-field>
			</p>
			<p>
				<mat-form-field>
					<mat-label>Seats</mat-label>
					<input matInput type="number" formControlName="capacity" name="capacity">
				</mat-form-field>
			</p>
			@for (message of calls.error()?.messages ?? []; track $index) {
				<p class="room-error" role="alert">{{ message }}</p>
			}
			<p>
				<button mat-flat-button type="submit" [disabled]="calls.pending() > 0">Save</button>
				<a mat-button [href]="listUrl()">Back to the rooms</a>
			</p>
		</form>
	`
})
export class RoomEdit {
	readonly room = input.required<Room>();

	readonly listUrl = input.required<string>();

	readonly save = output<RoomChange>();

	readonly calls = injectIslandCalls();

	readonly form = new FormGroup({
		name: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
		capacity: new FormControl(1, { nonNullable: true, validators: [Validators.required] })
	});

	constructor() {
		effect(() => this.form.reset({ name: this.room().name, capacity: this.room().capacity }));
	}

	submit(): void {
		if (this.form.valid) {
			this.save.emit({ id: this.room().id, ...this.form.getRawValue() });
		}
	}
}
