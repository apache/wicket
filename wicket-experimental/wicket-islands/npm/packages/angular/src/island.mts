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

import { DestroyRef, inject, resource, signal, type EnvironmentProviders,
	type InputSignalWithTransform, type ModelSignal, type Provider, type ResourceRef,
	type Signal, type Type, type WritableSignal } from '@angular/core';
import type { FormState, IslandCallError } from '@apache-wicket/islands';
import type { Observable } from 'rxjs';
import { follow } from './binding.mts';
import { ISLAND, ISLAND_BINDING, ISLAND_CALL_ERROR_HANDLER, ISLAND_CALLS, type Island,
	type IslandBinding, type IslandCallErrorHandler, type IslandCalls } from './tokens.mts';

/**
 * How an island type is shown: its component, and what the island injector and the inputs need.
 * The field names are those of an Angular route.
 */
export interface IslandDefinition<C = unknown, P = never> {
	/**
	 * The component, when it is part of the entry.
	 */
	readonly component?: Type<C>;

	/**
	 * Loads the component, or a module whose default export is the component. It is loaded only
	 * when an island of the type is on the page, and only when `canMount` allows it. It has the
	 * type of a route's `loadComponent`, so one table can give both.
	 */
	readonly loadComponent?: () => Type<C> | Observable<LoadedComponent<C>>
		| Promise<LoadedComponent<C>>;

	/**
	 * Anything the application's `canMount` needs, such as the rights a screen requires. The
	 * component does not get it.
	 */
	readonly data?: unknown;

	/**
	 * Providers of the island injector of each island of the type, after the application's
	 * `islandProviders`, which they override.
	 */
	readonly providers?: readonly (Provider | EnvironmentProviders)[];

	/**
	 * Maps the props to inputs, by the component's property names. Without it, each prop sets the
	 * input whose public name it has.
	 */
	readonly inputs?: (props: P) => Record<string, unknown>;
}

/**
 * A component, or a module whose default export is the component.
 */
export type LoadedComponent<C> = Type<C> | { default: Type<C> };

/**
 * The value each input of a component accepts, by property name: the signal inputs and models
 * of the component. Inputs declared with the `@Input()` decorator are not part of it.
 */
export type IslandInputsOf<C> = {
	-readonly [K in keyof C as C[K] extends AnyInput ? K : never]:
		C[K] extends ModelSignal<infer V> ? V
			: C[K] extends InputSignalWithTransform<any, infer W> ? W : never;
};

// eslint-disable-next-line @typescript-eslint/no-explicit-any
type AnyInput = InputSignalWithTransform<any, any> | ModelSignal<any>;

/**
 * The options of a definition made with {@link island}.
 */
export interface IslandOptions<C, P> {
	/**
	 * Maps the props to inputs, by the component's property names; checked against the signal
	 * inputs of the component.
	 */
	readonly inputs?: (props: P) => NoInfer<Partial<IslandInputsOf<C>>>;

	/**
	 * Anything the application's `canMount` needs.
	 */
	readonly data?: unknown;

	/**
	 * Providers of the island injector of each island of the type.
	 */
	readonly providers?: readonly (Provider | EnvironmentProviders)[];
}

/**
 * Defines an island type with a type-checked mapping from props to inputs. The component's type
 * is inferred from `loadComponent`, and the mapping is checked against its signal inputs and
 * models, by property name; inputs declared with `@Input()` are not checked.
 */
export function island<C, P = never>(
	loadComponent: () => Promise<LoadedComponent<C>>,
	options?: IslandOptions<C, P>): IslandDefinition<C, P> {
	return Object.freeze({
		loadComponent,
		data: options?.data,
		providers: options?.providers,
		inputs: options?.inputs as ((props: P) => Record<string, unknown>) | undefined
	});
}

const ISLAND_CALL_ERROR_BRAND = Symbol.for('wicket-islands.IslandCallError');

/**
 * Whether a value is an `IslandCallError`, of any copy of the runtime, without loading the
 * runtime.
 */
export function isIslandCallError(error: unknown): error is IslandCallError {
	return typeof error === 'object' && error !== null
		&& (error as Record<symbol, unknown>)[ISLAND_CALL_ERROR_BRAND] === true;
}

/**
 * The island the calling component or service is mounted in. Call it in an injection context.
 */
export function injectIsland<P = unknown>(): Island<P> {
	return inject(ISLAND) as Island<P>;
}

/**
 * The status of the calls the island's outputs forwarded to the server.
 */
export function injectIslandCalls(): IslandCalls {
	return inject(ISLAND_CALLS);
}

/**
 * A client store of the page as a signal: setting the signal sets the store, and a change any
 * island on the page makes sets the signal.
 */
export function injectIslandStore<S>(name: string): WritableSignal<S | undefined> {
	const binding = islandBinding('injectIslandStore');
	const store = binding.context.store<S>(name);
	const { value, stop } = follow<S | undefined>(() => store.get(), next => store.set(next as S),
		listener => store.subscribe(listener), binding.zone, Object.is);
	inject(DestroyRef).onDestroy(stop);
	return value;
}

/**
 * Calls the listener, inside the zone, when the server marks any of the names as stale, with the
 * names among them it marked, until the component or service is destroyed.
 */
export function injectIslandInvalidation(names: readonly string[],
	listener: (names: readonly string[]) => void): void {
	const binding = islandBinding('injectIslandInvalidation');
	const stop = binding.context.onInvalidate(invalidated => {
		const matching = invalidated.filter(name => names.includes(name));
		if (matching.length > 0) {
			binding.zone.run(() => listener(matching));
		}
	});
	inject(DestroyRef).onDestroy(stop);
}

/**
 * Fetches data with a call of the island, as a resource. It fetches again when `params`
 * changes, when the server marks `name` as stale, and when the island is rendered with another
 * scope for the call, such as another handle of a page-less endpoint. A rejection is the
 * resource's error, except `navigated`, on which it fetches again.
 *
 * @param params a reactive function giving the payload of the call
 */
export function islandResource<R>(name: string,
	params?: () => unknown): ResourceRef<R | undefined> {
	const binding = islandBinding('islandResource');
	const { context, zone } = binding;
	const scopeOf = () => JSON.stringify(context.queryKey(name));
	const scope = signal(scopeOf());
	const reloads = signal(0);
	const rescope = () => scope.set(scopeOf());
	binding.rendered.add(rescope);
	const stop = context.onInvalidate(names => {
		if (names.includes(name)) {
			zone.run(() => reloads.update(count => count + 1));
		}
	});
	inject(DestroyRef).onDestroy(() => {
		binding.rendered.delete(rescope);
		stop();
	});
	return resource({
		params: () => ({ payload: params?.(), scope: scope(), reloads: reloads() }),
		loader: async ({ params: { payload }, abortSignal }) => {
			try {
				return await context.call<R>(name, payload);
			} catch (error) {
				if (isIslandCallError(error) && error.kind === 'navigated') {
					zone.run(() => reloads.update(count => count + 1));
					return new Promise<R>((_, reject) => abortSignal.addEventListener('abort',
						() => reject(abortSignal.reason)));
				}
				throw error;
			}
		}
	});
}

/**
 * The value of a form island as a signal, kept in sync with the form component in both
 * directions: setting it updates the value Wicket submits and fires the events its Ajax
 * behaviors listen to.
 */
export function injectFormValue<T>(): WritableSignal<T | undefined> {
	const binding = islandBinding('injectFormValue');
	if (!binding.formValue) {
		throw new Error('Wicket Islands: injectFormValue() is only available in a form island');
	}
	return binding.formValue as WritableSignal<T | undefined>;
}

/**
 * What the server says about a form island: required, enabled, its label and its error
 * messages, which are plain text, never HTML.
 */
export function injectFormState(): Signal<FormState> {
	const binding = islandBinding('injectFormState');
	if (!binding.formState) {
		throw new Error('Wicket Islands: injectFormState() is only available in a form island');
	}
	return binding.formState;
}

/**
 * Provides the handler of the rejections of forwarded calls, in the application's providers,
 * its island providers, a definition's providers, or a component's own providers.
 */
export function provideIslandCallErrorHandler(handler: IslandCallErrorHandler): Provider {
	return { provide: ISLAND_CALL_ERROR_HANDLER, useValue: handler };
}

function islandBinding(caller: string): IslandBinding {
	const binding = inject(ISLAND_BINDING, { optional: true });
	if (!binding) {
		throw new Error(`Wicket Islands: ${caller}() is only available in a component or service `
			+ 'of an island');
	}
	return binding;
}

