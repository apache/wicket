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

import { Component, inject, resource } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTableModule } from '@angular/material/table';
import { RoomDirectory } from './room-directory';

/**
 * The list screen: every room, with a link to its edit screen.
 */
@Component({
	selector: 'app-rooms-list',
	imports: [MatButtonModule, MatProgressBarModule, MatTableModule],
	template: `
		<div class="screen">
			<h2>Rooms</h2>
			@if (rooms.isLoading()) {
				<mat-progress-bar mode="indeterminate" aria-label="Loading the rooms" />
			} @else if (rooms.error()) {
				<p class="rooms-error" role="alert">The rooms could not be loaded.</p>
			} @else if (rooms.hasValue()) {
				<table mat-table [dataSource]="rooms.value()">
					<ng-container matColumnDef="name">
						<th mat-header-cell *matHeaderCellDef>Name</th>
						<td mat-cell *matCellDef="let room">{{ room.name }}</td>
					</ng-container>
					<ng-container matColumnDef="capacity">
						<th mat-header-cell *matHeaderCellDef>Seats</th>
						<td mat-cell *matCellDef="let room">{{ room.capacity }}</td>
					</ng-container>
					<ng-container matColumnDef="edit">
						<th mat-header-cell *matHeaderCellDef></th>
						<td mat-cell *matCellDef="let room">
							<a mat-button [href]="room.editUrl">Edit</a>
						</td>
					</ng-container>
					<tr mat-header-row *matHeaderRowDef="columns"></tr>
					<tr mat-row *matRowDef="let room; columns: columns" class="room-row"></tr>
				</table>
			}
		</div>
	`
})
export class RoomsList {
	private readonly directory = inject(RoomDirectory);

	readonly columns = ['name', 'capacity', 'edit'];

	readonly rooms = resource({ loader: () => this.directory.rooms() });
}
