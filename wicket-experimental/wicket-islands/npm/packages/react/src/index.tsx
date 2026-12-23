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

import { QueryClientProvider, useMutation, useQuery, type QueryClient, type UseMutationOptions,
	type UseMutationResult, type UseQueryOptions, type UseQueryResult } from '@tanstack/react-query';
import { createContext, useContext, useEffect, useRef, useSyncExternalStore,
	type ComponentType } from 'react';
import { createRoot } from 'react-dom/client';
import { mountWhenReady, type CanMount, type FormBinding, type FormState, type IslandCallError,
	type IslandContext, type IslandModule } from '@apache-wicket/islands';
import { queryClientOf } from './query.ts';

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

interface PropsStore<P> {
	get(): { readonly props: P };
	set(props: P): void;
	subscribe(listener: () => void): () => void;
}

function createPropsStore<P>(initial: P): PropsStore<P> {
	let current = { props: initial };
	const listeners = new Set<() => void>();
	return {
		get: () => current,
		set(props) {
			// a new snapshot even for equal props: the handle behind the island's queries may differ
			current = { props };
			listeners.forEach(listener => listener());
		},
		subscribe(listener) {
			listeners.add(listener);
			return () => listeners.delete(listener);
		}
	};
}

interface Binding {
	context: IslandContext<unknown>;
	props: PropsStore<unknown>;
	queryClient: QueryClient;
}

const BindingContext = createContext<Binding | null>(null);

/**
 * Makes a React component the client-side peer of a Wicket island. The component receives the
 * island's props as its own props, and is re-rendered in place, keeping its state, whenever the
 * server sends new ones. Every React island on the page shares one TanStack Query client, which
 * `useQueryClient()` returns inside the component.
 *
 * ```tsx
 * export default defineIsland(TreasureBoard);
 * ```
 */
export function defineIsland<P extends object>(Component: ComponentType<P>,
	options?: IslandOptions): IslandModule<P> {
	function IslandView({ binding }: { binding: Binding }) {
		const props = useSyncExternalStore(binding.props.subscribe, binding.props.get).props as P;
		return (
			<QueryClientProvider client={binding.queryClient}>
				<BindingContext.Provider value={binding}>
					<Component {...props} />
				</BindingContext.Provider>
			</QueryClientProvider>
		);
	}

	return {
		mount(root, context) {
			const canMount = options?.canMount;
			return mountWhenReady(root, context, {
				prepare: () => canMount
					? allows(canMount(context as IslandContext<unknown>))
					: true,
				create: (_, props) => {
					const binding: Binding = {
						context: context as IslandContext<unknown>,
						props: createPropsStore<unknown>(props),
						queryClient: queryClientOf(context as IslandContext<unknown>)
					};
					const reactRoot = createRoot(root);
					reactRoot.render(<IslandView binding={binding} />);
					return {
						update: next => binding.props.set(next),
						unmount: () => reactRoot.unmount()
					};
				}
			});
		}
	};
}

/**
 * What a component inside an island can use.
 */
export interface UseIsland<P> {
	/**
	 * The island's current props.
	 */
	props: P;

	/**
	 * The key identifying the island across re-renders.
	 */
	key: string;

	/**
	 * Aborted when the island is unmounted.
	 */
	signal: AbortSignal;

	/**
	 * Calls the island on the server. The promise settles after every update the response carries
	 * has been applied, so the props are current when it does.
	 */
	call<R = unknown>(name: string, payload?: unknown): Promise<R>;
}

/**
 * Reads and writes the page's client store of the given name. Every island on the page using the
 * same name shares the value; it is not sent to the server unless a call includes it.
 *
 * ```tsx
 * const [hover, setHover] = useStore<Cell | null>('treasure-hover');
 * ```
 */
export function useStore<S>(name: string): [S | undefined, (value: S) => void] {
	const binding = useContext(BindingContext);
	if (!binding) {
		throw new Error('useStore() can only be used inside a component passed to defineIsland().');
	}
	const store = binding.context.store<S>(name);
	const value = useSyncExternalStore(store.subscribe, store.get);
	return [value, store.set];
}

/**
 * Fetches data with a call of the island, cached in the page's query client. The cache is the
 * island's own for a page-bound call, and shared by the islands calling the same page-less endpoint
 * with the same handle. When the server marks `name` as stale (`invalidate(name)`), every island
 * showing it fetches it again.
 *
 * ```tsx
 * const scores = useIslandQuery<Score[]>('scores', { size });
 * ```
 */
export function useIslandQuery<R>(name: string, payload?: unknown,
	options?: Omit<UseQueryOptions<R, IslandCallError>, 'queryKey' | 'queryFn'>
): UseQueryResult<R, IslandCallError> {
	const binding = useContext(BindingContext);
	if (!binding) {
		throw new Error(
			'useIslandQuery() can only be used inside a component passed to defineIsland().');
	}
	const { context } = binding;
	return useQuery<R, IslandCallError>({
		...options,
		queryKey: context.queryKey(name, payload),
		queryFn: () => context.call<R>(name, payload)
	});
}

/**
 * Calls the listener whenever the response to any request of the page marks one of the given
 * names as stale (`invalidate(name)`), with the names among them that it marked, until the
 * component unmounts. For data the component loads itself rather than with
 * {@link useIslandQuery}, such as a table with its own paging and sorting, or a map.
 *
 * ```tsx
 * useIslandInvalidation(['rows'], () => table.reload());
 * ```
 */
export function useIslandInvalidation(names: readonly string[],
	listener: (names: readonly string[]) => void): void {
	const binding = useContext(BindingContext);
	if (!binding) {
		throw new Error(
			'useIslandInvalidation() can only be used inside a component passed to defineIsland().');
	}
	const latest = useRef({ names, listener });
	useEffect(() => {
		latest.current = { names, listener };
	});
	const { onInvalidate } = binding.context;
	useEffect(() => onInvalidate(invalidated => {
		const matching = invalidated.filter(name => latest.current.names.includes(name));
		if (matching.length > 0) {
			latest.current.listener(matching);
		}
	}), [onInvalidate]);
}

/**
 * Changes data with a call of the island, e.g. for optimistic updates with TanStack Query's
 * mutation callbacks.
 */
export function useIslandMutation<Q, R = unknown>(name: string,
	options?: Omit<UseMutationOptions<R, IslandCallError, Q>, 'mutationFn'>
): UseMutationResult<R, IslandCallError, Q> {
	const { call } = useIsland();
	return useMutation<R, IslandCallError, Q>({
		...options,
		mutationFn: payload => call<R>(name, payload)
	});
}

/**
 * The value of a form island, and the function to change it. Changing it updates the hidden input
 * Wicket submits with the form, and fires its input and change events.
 *
 * ```tsx
 * const [player, setPlayer] = useFormValue<PlayerEntry>();
 * ```
 */
export function useFormValue<T>(): [T | undefined, (value: T | undefined) => void] {
	const form = formBinding('useFormValue');
	const value = useSyncExternalStore(form.subscribe, form.getValue) as T | undefined;
	return [value, form.setValue as (value: T | undefined) => void];
}

/**
 * What the server says about a form island: required, enabled, its label and its feedback
 * messages, as of the last time Wicket rendered it.
 */
export function useFormState(): FormState {
	const form = formBinding('useFormState');
	return useSyncExternalStore(form.subscribe, form.getState);
}

function formBinding(hook: string): FormBinding<unknown> {
	const binding = useContext(BindingContext);
	if (!binding?.context.form) {
		throw new Error(`${hook}() can only be used inside a form island.`);
	}
	return bound(binding.context.form);
}

const boundBindings = new WeakMap<FormBinding<unknown>, FormBinding<unknown>>();

/**
 * The binding with its methods bound, so they can be passed around; the same object every time,
 * so hooks don't resubscribe on every render.
 */
function bound(form: FormBinding<unknown>): FormBinding<unknown> {
	let result = boundBindings.get(form);
	if (!result) {
		result = {
			getValue: () => form.getValue(),
			setValue: value => form.setValue(value),
			getState: () => form.getState(),
			subscribe: listener => form.subscribe(listener)
		};
		boundBindings.set(form, result);
	}
	return result;
}

/**
 * Gives a component anywhere inside an island access to it.
 */
export function useIsland<P>(): UseIsland<P> {
	const binding = useContext(BindingContext);
	if (!binding) {
		throw new Error('useIsland() can only be used inside a component passed to defineIsland().');
	}
	const props = useSyncExternalStore(binding.props.subscribe, binding.props.get).props as P;
	const { context } = binding;
	return {
		props,
		key: context.key,
		signal: context.signal,
		call: context.call
	};
}

function allows(answer: boolean | PromiseLike<boolean>): boolean | PromiseLike<boolean> {
	return typeof (answer as PromiseLike<boolean> | null)?.then === 'function'
		? Promise.resolve(answer).then(Boolean)
		: Boolean(answer);
}
