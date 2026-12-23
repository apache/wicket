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

import { Injectable } from '@angular/core';
import { injectIsland } from '@apache-wicket/islands-angular';
import type { RoomRow } from './room';

/**
 * Where the list screen gets its rooms. The screen depends on this, not on how the rooms are
 * fetched: an island gets them with a page-less call, a single-page application from its API.
 */
export abstract class RoomDirectory {
	abstract rooms(): Promise<readonly RoomRow[]>;
}

/**
 * The rooms of an island, from the page-less endpoint <code>rooms</code>.
 */
@Injectable()
export class IslandRoomDirectory extends RoomDirectory {
	private readonly island = injectIsland();

	override rooms(): Promise<readonly RoomRow[]> {
		return this.island.call<RoomRow[]>('rooms');
	}
}
