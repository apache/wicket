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
 * Whether two form values are written as the same JSON, such as a `Date` and another one of the
 * same time.
 */
export function jsonEqual(a: unknown, b: unknown): boolean {
	const jsonA = toJson(a);
	const jsonB = toJson(b);
	return Object.is(jsonA, jsonB)
		|| isObject(jsonA) && isObject(jsonB) && sameEntries(jsonA, jsonB, jsonEqual);
}

/**
 * Whether two values of an input are equal: arrays and plain objects by what they hold, and any
 * other object, such as a `Date` or a `Map`, only when it is the same one, since its keys do not
 * tell what it holds.
 */
export function inputEqual(a: unknown, b: unknown): boolean {
	return Object.is(a, b) || isPlain(a) && isPlain(b) && sameEntries(a, b, inputEqual);
}

function toJson(value: unknown): unknown {
	const { toJSON } = (value ?? {}) as { toJSON?: unknown };
	return typeof toJSON === 'function' ? toJSON.call(value) as unknown : value;
}

function isObject(value: unknown): value is object {
	return typeof value === 'object' && value !== null;
}

function isPlain(value: unknown): value is object {
	if (!isObject(value)) {
		return false;
	}
	const prototype: unknown = Object.getPrototypeOf(value);
	return Array.isArray(value) || prototype === Object.prototype || prototype === null;
}

function sameEntries(a: object, b: object,
	equal: (a: unknown, b: unknown) => boolean): boolean {
	const keys = Object.keys(a);
	return Array.isArray(a) === Array.isArray(b) && keys.length === Object.keys(b).length
		&& keys.every(key => Object.hasOwn(b, key)
			&& equal((a as Record<string, unknown>)[key], (b as Record<string, unknown>)[key]));
}
