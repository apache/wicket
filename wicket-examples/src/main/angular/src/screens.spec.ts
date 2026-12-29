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
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import type { RoomRow } from './rooms/room';
import { RoomDirectory } from './rooms/room-directory';
import { RoomsList } from './rooms/rooms-list';
import { islandsOf, routesOf, screens } from './screens';

class FakeRoomDirectory extends RoomDirectory {
	override rooms(): Promise<readonly RoomRow[]> {
		return Promise.resolve([
			{ id: 1, name: 'Aquarium', capacity: 8, editUrl: '/rooms/1' },
			{ id: 2, name: 'Library', capacity: 4, editUrl: '/rooms/2' }
		]);
	}
}

describe('the screens table', () => {
	beforeEach(() => {
		TestBed.configureTestingModule({
			providers: [
				provideRouter(routesOf(screens)),
				{ provide: RoomDirectory, useClass: FakeRoomDirectory }
			]
		});
	});

	it('renders the list screen as a route of a single-page application', async () => {
		const harness = await RouterTestingHarness.create();

		await harness.navigateByUrl('/rooms', RoomsList);
		await harness.fixture.whenStable();
		harness.detectChanges();

		const rows = harness.routeNativeElement?.querySelectorAll('.room-row') ?? [];
		expect(Array.from(rows, row => Array.from(row.querySelectorAll('td'),
			cell => cell.textContent?.trim()))).toEqual([['Aquarium', '8', 'Edit'],
			['Library', '4', 'Edit']]);
		expect(harness.routeNativeElement?.querySelector('a')?.getAttribute('href'))
			.toBe('/rooms/1');
	});

	it('gives every screen an island type', () => {
		expect(Object.keys(islandsOf(screens))).toEqual(['rooms-list', 'room-edit']);
	});
});
