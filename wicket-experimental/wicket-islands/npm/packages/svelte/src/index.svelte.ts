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

import { getContext, mount, onDestroy, unmount, type Component } from 'svelte';
import { readable, type Readable, type Writable } from 'svelte/store';
import { mountWhenReady, type CanMount, type FormBinding, type FormState, type IslandCallError,
	type IslandContext, type IslandModule } from '@apache-wicket/islands';

export { IslandCallError, cspNonce } from '@apache-wicket/islands';
export type { CanMount, FormState, IslandCallErrorKind } from '@apache-wicket/islands';

/**
 * How an island is mounted.
 */
export interface IslandOptions {
	/**
	 * Decides whether the island is shown. The island stays empty until it answers, keeping a
	 * placeholder the server rendered, and stays empty for good if it refuses.
	 */
	canMount?: CanMount;
}

const BINDING = Symbol('wicket-islands-svelte');

type Props = Record<string, unknown>;

interface Binding {
	context: IslandContext<unknown>;
	updates: Set<() => void>;
}

/**
 * Makes a Svelte component the client-side peer of a Wicket island. The component receives the
 * island's props as its own props, and keeps its state when the server sends new ones.
 *
 * ```ts
 * export default defineIsland(TreasureHint);
 * ```
 */
export function defineIsland<P extends Props>(component: Component<P>,
	options?: IslandOptions): IslandModule<P> {
	return {
		mount(root, context) {
			const canMount = options?.canMount;
			return mountWhenReady(root, context, {
				prepare: () => canMount
					? allows(canMount(context as IslandContext<unknown>))
					: true,
				create: (_, initial) => {
					const props = $state(copy(initial));
					const binding: Binding = {
						context: context as IslandContext<unknown>,
						updates: new Set()
					};
					const instance = mount(component, {
						target: root,
						props: props as P,
						context: new Map([[BINDING, binding]])
					});
					return {
						update(next) {
							for (const name of Object.keys(props)) {
								if (!next || !Object.hasOwn(next, name)) {
									delete props[name];
								}
							}
							Object.assign(props, next);
							binding.updates.forEach(listener => listener());
						},
						unmount() {
							void unmount(instance);
						}
					};
				}
			});
		}
	};
}

function copy(props: unknown): Props {
	return { ...(props as Props | null) };
}

/**
 * What a component inside an island can use.
 */
export interface Island {
	/**
	 * The key identifying the island across re-renders.
	 */
	readonly key: string;

	/**
	 * Aborted when the island is unmounted.
	 */
	readonly signal: AbortSignal;

	/**
	 * Calls the island on the server. The promise settles after every update the response carries
	 * has been applied, so the props are current when it does.
	 */
	call<R = unknown>(name: string, payload?: unknown): Promise<R>;
}

/**
 * The island of the component being initialized. Like every function of this module that reads
 * the island, it can only be called while a component inside an island initializes.
 */
export function getIsland(): Island {
	const context = islandContext('getIsland');
	return {
		key: context.key,
		signal: context.signal,
		call: context.call
	};
}

/**
 * The page's client store of the given name as a Svelte store. Every island on the page using the
 * same name shares the value, whatever framework the island is written in; it is not sent to the
 * server unless a call includes it.
 *
 * ```svelte
 * const hover = islandStore<Cell>('treasure-hover');
 * ...
 * {$hover?.row}
 * ```
 */
export function islandStore<S>(name: string): Writable<S | undefined> {
	const store = islandContext('islandStore').store<S>(name);
	return {
		subscribe: run => {
			run(store.get());
			return store.subscribe(() => run(store.get()));
		},
		set: value => store.set(value as S),
		update: updater => store.set(updater(store.get()) as S)
	};
}

/**
 * The state of a call made by {@link islandQuery}.
 */
export interface IslandQueryState<R> {
	readonly data?: R;
	readonly error?: IslandCallError;
	readonly loading: boolean;
}

/**
 * Fetches data with a call of the island while the store has subscribers, and fetches it again
 * whenever the server marks `name` as stale (`invalidate(name)`), or re-renders the island with
 * another handle for a page-less call. The data of the previous call is kept while the next one
 * runs. Nothing is cached across islands.
 */
export function islandQuery<R>(name: string, payload?: unknown): Readable<IslandQueryState<R>> {
	const { context, updates } = binding('islandQuery');
	const scope = () => JSON.stringify(context.queryKey(name, payload));
	return readable<IslandQueryState<R>>({ loading: true }, set => {
		let latest = 0;
		let state: IslandQueryState<R> = { loading: true };
		const change = (next: IslandQueryState<R>) => {
			state = next;
			set(next);
		};
		const fetch = () => {
			const call = ++latest;
			if (!state.loading) {
				change({ ...state, loading: true });
			}
			context.call<R>(name, payload).then(
				data => call === latest && change({ data, loading: false }),
				(error: IslandCallError) => call === latest
					&& change({ data: state.data, error, loading: false }));
		};
		let fetchedScope = scope();
		fetch();
		const stop = context.onInvalidate(names => {
			if (names.includes(name)) {
				fetch();
			}
		});
		const rescope = () => {
			if (scope() !== fetchedScope) {
				fetchedScope = scope();
				fetch();
			}
		};
		updates.add(rescope);
		return () => {
			latest++;
			stop();
			updates.delete(rescope);
		};
	});
}

/**
 * Calls the listener whenever the response to any request of the page marks one of the given
 * names as stale (`invalidate(name)`), with the names among them that it marked, until the
 * component is destroyed. For data the component loads itself rather than with
 * {@link islandQuery}, such as a table with its own paging and sorting, or a map.
 *
 * ```svelte
 * onIslandInvalidation(['rows'], () => table.reload());
 * ```
 */
export function onIslandInvalidation(names: readonly string[],
	listener: (names: readonly string[]) => void): void {
	const stop = islandContext('onIslandInvalidation').onInvalidate(invalidated => {
		const matching = invalidated.filter(name => names.includes(name));
		if (matching.length > 0) {
			listener(matching);
		}
	});
	onDestroy(stop);
}

/**
 * The value of a form island as a Svelte store. Setting it updates the hidden input Wicket submits
 * with the form, and fires its input and change events.
 */
export function formValue<T>(): Writable<T | undefined> {
	const form = formBinding('formValue') as FormBinding<T>;
	return {
		subscribe: run => {
			run(form.getValue());
			return form.subscribe(() => run(form.getValue()));
		},
		set: value => form.setValue(value),
		update: updater => form.setValue(updater(form.getValue()))
	};
}

/**
 * What the server says about a form island, as a Svelte store: required, enabled, its label and
 * its feedback messages, as of the last time Wicket rendered it.
 */
export function formState(): Readable<FormState> {
	const form = formBinding('formState');
	return {
		subscribe: run => {
			run(form.getState());
			return form.subscribe(() => run(form.getState()));
		}
	};
}

function formBinding(name: string): FormBinding<unknown> {
	const form = islandContext(name).form;
	if (!form) {
		throw new Error(`${name}() can only be used inside a form island.`);
	}
	return form;
}

function islandContext(name: string): IslandContext<unknown> {
	return binding(name).context;
}

function binding(name: string): Binding {
	const found = getContext<Binding | undefined>(BINDING);
	if (!found) {
		throw new Error(
			`${name}() can only be used while a component passed to defineIsland() initializes.`);
	}
	return found;
}

function allows(answer: boolean | PromiseLike<boolean>): boolean | PromiseLike<boolean> {
	return typeof (answer as PromiseLike<boolean> | null)?.then === 'function'
		? Promise.resolve(answer).then(Boolean)
		: Boolean(answer);
}
