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

import type { Routes } from '@angular/router';
import { island, type IslandDefinition } from '@apache-wicket/islands-angular';
import type { Room } from './rooms/room';

/**
 * The props of the edit screen's island, as the server sends them.
 */
interface RoomEditProps {
	readonly room: Room;
	readonly back: string;
}

/**
 * The screens of the application, each once: as a route for a single-page application, and as
 * an island type for Wicket pages.
 */
export const screens = [
	{
		path: 'rooms',
		type: 'rooms-list',
		definition: island(() => import('./rooms/rooms-list').then(m => m.RoomsList))
	},
	{
		path: 'rooms/:id',
		type: 'room-edit',
		definition: island(() => import('./rooms/room-edit').then(m => m.RoomEdit), {
			inputs: (props: RoomEditProps) => ({ room: props.room, listUrl: props.back })
		})
	}
] as const satisfies readonly { path: string; type: string; definition: IslandDefinition }[];

/**
 * The island definitions of the screens, by island type.
 */
export function islandsOf(list: typeof screens): Record<string, IslandDefinition> {
	return Object.fromEntries(list.map(screen => [screen.type,
		screen.definition as IslandDefinition]));
}

/**
 * The routes of the screens.
 */
export function routesOf(list: typeof screens): Routes {
	return list.map(screen => ({
		path: screen.path,
		loadComponent: screen.definition.loadComponent
	}));
}
