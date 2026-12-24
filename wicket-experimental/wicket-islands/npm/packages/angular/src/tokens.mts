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

import { ErrorHandler, inject, InjectionToken, type NgZone, type Signal,
	type WritableSignal } from '@angular/core';
import type { FormState, IslandCallError, IslandContext } from '@apache-wicket/islands';

/**
 * The island a component is mounted in, as `injectIsland()` returns it.
 */
export interface Island<P = unknown> {
	/**
	 * The key of the island, the same across the renders of the island.
	 */
	readonly key: string;

	/**
	 * The island type, as the server rendered it.
	 */
	readonly type: string;

	/**
	 * The props as the server sent them, before any mapping to inputs, set again on every render
	 * of the island.
	 */
	readonly props: Signal<P>;

	/**
	 * Aborted when the island is unmounted, before its pending calls settle.
	 */
	readonly signal: AbortSignal;

	/**
	 * Calls the island on the server. The promise settles once every update the answer carries
	 * has been applied, and rejects with an `IslandCallError`.
	 */
	call<R = unknown>(name: string, payload?: unknown): Promise<R>;
}

/**
 * The status of the calls an island's outputs forwarded to the server.
 */
export interface IslandCalls {
	/**
	 * How many forwarded calls have not settled yet.
	 */
	readonly pending: Signal<number>;

	/**
	 * The last rejection of a forwarded call, cleared by the next one that succeeds.
	 */
	readonly error: Signal<IslandCallError | undefined>;
}

/**
 * Handles the rejection of a call an output forwarded, which nobody awaits.
 */
export type IslandCallErrorHandler = (error: IslandCallError, output: string,
	payload: unknown) => void;

/**
 * The island of the current island injector. A service that also runs outside islands injects
 * it with `{ optional: true }`.
 */
export const ISLAND = new InjectionToken<Island>('ISLAND');

/**
 * The status of the calls the outputs of the island's component forwarded.
 */
export const ISLAND_CALLS = new InjectionToken<IslandCalls>('ISLAND_CALLS');

/**
 * Handles the rejections of forwarded calls. It is resolved from the injector of the island's
 * component, so an application, an island type and a component can each provide their own. By
 * default it hands the error to Angular's `ErrorHandler`.
 */
export const ISLAND_CALL_ERROR_HANDLER = new InjectionToken<IslandCallErrorHandler>(
	'ISLAND_CALL_ERROR_HANDLER', {
		providedIn: 'root',
		factory: () => {
			const handler = inject(ErrorHandler);
			return error => handler.handleError(error);
		}
	});

/**
 * What the adapter's functions need of an island. Not part of the API.
 */
export interface IslandBinding {
	readonly context: IslandContext<unknown>;
	readonly zone: NgZone;
	readonly props: WritableSignal<unknown>;
	readonly pending: WritableSignal<number>;
	readonly error: WritableSignal<IslandCallError | undefined>;
	readonly formValue?: WritableSignal<unknown>;
	readonly formState?: Signal<FormState>;
	/**
	 * Listeners called after each render of the island has been applied.
	 */
	readonly rendered: Set<() => void>;
}

export const ISLAND_BINDING = new InjectionToken<IslandBinding>('ISLAND_BINDING');

/**
 * The root element of an island, which the island's component is created in. Not part of the
 * API.
 */
export const ISLAND_ROOT = new InjectionToken<HTMLElement>('ISLAND_ROOT');
