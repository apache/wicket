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

import type { FormBinding, FormState } from './form.mts';
import { ClientStores } from './store.mts';
import { IslandCallError, type IslandContext } from './types.mts';

/**
 * Answers a call in a test: returns its result, or a promise of it, or throws an
 * {@link IslandCallError} to reject it.
 */
export type TestCallHandler = (payload: unknown) => unknown;

/**
 * What a test context is made of.
 */
export interface TestContextOptions<P> {
	/**
	 * The props the island starts with.
	 */
	props: P;

	/**
	 * The island type; `test` when absent.
	 */
	type?: string;

	/**
	 * The island key; `test` when absent.
	 */
	key?: string;

	/**
	 * The calls the server declares, each with the handler answering it. A call without a handler
	 * is rejected as `invalid`, as the server rejects an unknown call.
	 */
	calls?: Record<string, TestCallHandler>;

	/**
	 * The values the page's client stores start with, by name.
	 */
	stores?: Record<string, unknown>;

	/**
	 * Makes the island a form island, with this value and state.
	 */
	form?: {
		value?: unknown;
		state?: Partial<FormState>;
	};
}

/**
 * A call the island made, in the order it made them.
 */
export interface RecordedCall {
	readonly name: string;
	readonly payload: unknown;
}

/**
 * A fake island context for testing island components without a page or a server, and the
 * means to play the server's part.
 */
export interface TestContext<P> {
	/**
	 * The context to hand to an island module's `mount`.
	 */
	readonly context: IslandContext<P>;

	/**
	 * Every call the island made, answered or not.
	 */
	readonly calls: readonly RecordedCall[];

	/**
	 * Sets how a call is answered from now on; declares it, if the island did not have it yet.
	 */
	respond(name: string, handler: TestCallHandler): void;

	/**
	 * Changes the props the context gives, as a re-render by the server does. Deliver them to the
	 * island with its instance's `update`.
	 */
	setProps(props: P): void;

	/**
	 * Marks names as stale, as the server's `invalidate` does.
	 */
	invalidate(...names: string[]): void;

	/**
	 * Changes the state of a form island, as the server does when it validates it.
	 */
	setFormState(state: Partial<FormState>): void;

	/**
	 * Aborts the context's signal, as the runtime does when it unmounts the island.
	 */
	abort(): void;
}

const DEFAULT_FORM_STATE: FormState = { required: false, enabled: true, label: null, errors: [] };

/**
 * Creates a fake island context, for testing island components with any framework.
 */
export function createTestContext<P>(options: TestContextOptions<P>): TestContext<P> {
	let props = options.props;
	const handlers = new Map(Object.entries(options.calls ?? {}));
	const calls: RecordedCall[] = [];
	const abort = new AbortController();
	const invalidationListeners = new Set<(names: readonly string[]) => void>();
	const stores = new ClientStores();
	for (const [name, value] of Object.entries(options.stores ?? {})) {
		stores.get(name).set(value);
	}
	const key = options.key ?? 'test';
	const form = options.form ? new TestFormBinding(options.form.value,
		{ ...DEFAULT_FORM_STATE, ...options.form.state }) : undefined;

	const context: IslandContext<P> = {
		get props() {
			return props;
		},
		key,
		type: options.type ?? 'test',
		get calls() {
			return [...handlers.keys()];
		},
		signal: abort.signal,
		form,
		onInvalidate: listener => {
			invalidationListeners.add(listener);
			return () => invalidationListeners.delete(listener);
		},
		queryKey: (name, payload) => payload === undefined ? [name, `island:${key}`]
			: [name, `island:${key}`, payload],
		store: name => stores.get(name),
		call: async <R,>(name: string, payload?: unknown) => {
			calls.push({ name, payload });
			if (abort.signal.aborted) {
				throw new IslandCallError('error', ['The island is no longer mounted.']);
			}
			const handler = handlers.get(name);
			if (!handler) {
				throw new IslandCallError('invalid', [`Unknown call '${name}'.`]);
			}
			return await handler(payload) as R;
		}
	};

	return {
		context,
		calls,
		respond: (name, handler) => handlers.set(name, handler),
		setProps: next => {
			props = next;
		},
		invalidate: (...names) => {
			for (const listener of [...invalidationListeners]) {
				listener(names);
			}
		},
		setFormState: state => {
			if (!form) {
				throw new Error('The test context is not one of a form island.');
			}
			form.setState({ ...form.getState(), ...state });
		},
		abort: () => abort.abort()
	};
}

class TestFormBinding implements FormBinding<unknown> {
	private readonly listeners = new Set<() => void>();

	constructor(private value: unknown, private state: FormState) {
	}

	getValue(): unknown {
		return this.value;
	}

	setValue(value: unknown): void {
		this.value = value;
		this.notify();
	}

	getState(): FormState {
		return this.state;
	}

	setState(state: FormState): void {
		this.state = state;
		this.notify();
	}

	subscribe(listener: () => void): () => void {
		this.listeners.add(listener);
		return () => this.listeners.delete(listener);
	}

	private notify(): void {
		for (const listener of [...this.listeners]) {
			listener();
		}
	}
}
