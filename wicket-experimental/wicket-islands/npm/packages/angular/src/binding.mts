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

import { signal, untracked, type NgZone, type Provider, type WritableSignal } from '@angular/core';
import type { IslandContext } from '@apache-wicket/islands';
import { ISLAND, ISLAND_BINDING, ISLAND_CALLS, type Island, type IslandBinding,
	type IslandCalls } from './tokens.mts';

/**
 * A writable signal that follows a value held elsewhere, such as a client store: setting it
 * writes the value there, and a change made there sets it, inside the zone.
 */
export function follow<T>(read: () => T, write: (value: T) => void,
	subscribe: (listener: () => void) => () => void, zone: NgZone,
	equal: (a: T, b: T) => boolean): { value: WritableSignal<T>; stop: () => void } {
	const value = signal(read());
	const assign = value.set.bind(value);
	value.set = next => {
		if (!equal(next, untracked(value))) {
			assign(next);
			write(next);
		}
	};
	value.update = updater => value.set(updater(untracked(value)));
	const stop = subscribe(() => {
		const current = read();
		if (!equal(current, untracked(value))) {
			zone.run(() => assign(current));
		}
	});
	return { value, stop };
}

/**
 * The binding of an island context to signals, and the providers giving it to the island
 * injector.
 */
export function bindIsland(context: IslandContext<unknown>, zone: NgZone): BoundIsland {
	const stops: (() => void)[] = [];
	let formValue: WritableSignal<unknown> | undefined;
	let formState: WritableSignal<ReturnType<NonNullable<typeof context.form>['getState']>>
		| undefined;
	const form = context.form;
	if (form) {
		const followed = follow(() => form.getValue(), value => form.setValue(value),
			listener => form.subscribe(listener), zone, jsonEqual);
		formValue = followed.value;
		stops.push(followed.stop);
		const state = signal(form.getState());
		formState = state;
		stops.push(form.subscribe(() => zone.run(() => state.set(form.getState()))));
	}
	const binding: IslandBinding = {
		context,
		zone,
		props: signal(context.props),
		pending: signal(0),
		error: signal(undefined),
		formValue,
		formState: formState?.asReadonly(),
		rendered: new Set()
	};
	const island: Island = {
		key: context.key,
		type: context.type,
		props: binding.props.asReadonly(),
		signal: context.signal,
		call: (name, payload) => context.call(name, payload)
	};
	const calls: IslandCalls = { pending: binding.pending.asReadonly(),
		error: binding.error.asReadonly() };
	return {
		binding,
		island,
		calls,
		providers: [
			{ provide: ISLAND_BINDING, useValue: binding },
			{ provide: ISLAND, useValue: island },
			{ provide: ISLAND_CALLS, useValue: calls }
		],
		dispose: () => stops.forEach(stop => stop())
	};
}

/**
 * An island context bound to signals.
 */
export interface BoundIsland {
	readonly binding: IslandBinding;
	readonly island: Island;
	readonly calls: IslandCalls;
	/**
	 * Providers giving the island to an island injector.
	 */
	readonly providers: Provider[];
	/**
	 * Stops following the context.
	 */
	readonly dispose: () => void;
}

/**
 * Whether two JSON values are equal.
 */
export function jsonEqual(a: unknown, b: unknown): boolean {
	if (Object.is(a, b)) {
		return true;
	}
	if (typeof a !== 'object' || typeof b !== 'object' || a === null || b === null) {
		return false;
	}
	if (Array.isArray(a) !== Array.isArray(b)) {
		return false;
	}
	const keysA = Object.keys(a);
	const keysB = Object.keys(b);
	return keysA.length === keysB.length && keysA.every(key => Object.hasOwn(b, key)
		&& jsonEqual((a as Record<string, unknown>)[key], (b as Record<string, unknown>)[key]));
}
