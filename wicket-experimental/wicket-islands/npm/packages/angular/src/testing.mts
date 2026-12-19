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

import { ApplicationRef, DestroyRef, EnvironmentInjector, inject, InjectionToken, NgZone,
	type ComponentRef, type EnvironmentProviders, type Provider, type Type } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import type { ClientStore, FormState, IslandContext } from '@apache-wicket/islands';
import { createTestContext, type RecordedCall, type TestCallHandler, type TestContext,
	type TestContextOptions } from '@apache-wicket/islands/testing';
import { bindIsland, type BoundIsland } from './binding.mts';
import type { IslandDefinition } from './island.mts';
import { createIslandModule, type IslandCanMount } from './mount.mts';
import { ISLAND, ISLAND_BINDING, ISLAND_CALLS } from './tokens.mts';

export { createTestContext } from '@apache-wicket/islands/testing';
export type { RecordedCall, TestCallHandler, TestContext,
	TestContextOptions } from '@apache-wicket/islands/testing';

/**
 * The options of {@link mountIsland}: the fake island context's, and what the island injector
 * gets.
 */
export interface MountIslandOptions<P> extends TestContextOptions<P> {
	/**
	 * Providers of the island injector, as the application's `islandProviders`.
	 */
	readonly islandProviders?: readonly (Provider | EnvironmentProviders)[];

	/**
	 * Decides whether the island is shown, as the application's `canMount`.
	 */
	readonly canMount?: IslandCanMount;

	/**
	 * The id of the island's host element.
	 */
	readonly id?: string;
}

/**
 * An island mounted by {@link mountIsland}.
 */
export interface MountedIsland<P> {
	/**
	 * The island's root, the host element of its component.
	 */
	readonly element: HTMLElement;

	/**
	 * The component, `undefined` when `canMount` refused the island.
	 */
	readonly componentRef: ComponentRef<unknown> | undefined;

	/**
	 * The fake island context.
	 */
	readonly context: IslandContext<P>;

	/**
	 * The calls the island made, in order.
	 */
	readonly calls: readonly RecordedCall[];

	/**
	 * Answers the calls of a name from now on.
	 */
	respond(name: string, handler: TestCallHandler): void;

	/**
	 * Renders the island again with new props, as the server would.
	 */
	update(props: P): void;

	/**
	 * Marks names as stale, as the server would.
	 */
	invalidate(...names: string[]): void;

	/**
	 * Changes the state of a form island, as the server does when it validates it.
	 */
	setFormState(state: Partial<FormState>): void;

	/**
	 * A client store of the fake page.
	 */
	store<S>(name: string): ClientStore<S>;

	/**
	 * Waits until the application is stable.
	 */
	whenStable(): Promise<void>;

	/**
	 * Unmounts the island, as the runtime would.
	 */
	unmount(): void;
}

/**
 * Mounts an island in a test, through the adapter, with a fake island context: its inputs, its
 * island injector and the forwarding of its outputs work as on a page. The island injector is a
 * child of TestBed's environment injector, so TestBed's providers apply. It rejects with the
 * error when the component cannot be loaded or created.
 */
export async function mountIsland<P>(definitionOrComponent: IslandDefinition<unknown, never>
	| Type<unknown>, options: MountIslandOptions<P>): Promise<MountedIsland<P>> {
	const test = createTestContext(options);
	const injector = TestBed.inject(EnvironmentInjector);
	const appRef = TestBed.inject(ApplicationRef);
	const host = document.createElement('div');
	host.id = options.id ?? `island-${test.context.type}`;
	const root = document.createElement('div');
	root.setAttribute('data-wicket-island-root', '');
	host.append(root);
	document.body.append(host);
	let componentRef: ComponentRef<unknown> | undefined;
	let instance: ReturnType<ReturnType<typeof createIslandModule>['mount']> | undefined;
	const created = new Promise<void>((resolve, reject) => {
		const module = createIslandModule(
			definitionOrComponent as IslandDefinition<unknown, unknown>,
			() => ({ injector, appRef, islandProviders: options.islandProviders,
				canMount: options.canMount }), (ref, error) => {
				componentRef = ref;
				if (error === undefined) {
					resolve();
				} else {
					reject(error);
				}
			});
		instance = module.mount(root, test.context as IslandContext<unknown>);
	});
	await created;
	return {
		element: root,
		get componentRef() {
			return componentRef;
		},
		context: test.context,
		get calls() {
			return test.calls;
		},
		respond: test.respond,
		update(props) {
			test.setProps(props);
			instance!.update(props);
		},
		invalidate: test.invalidate,
		setFormState: test.setFormState,
		store: name => test.context.store(name),
		whenStable: () => appRef.whenStable(),
		unmount() {
			test.abort();
			instance!.unmount();
			host.remove();
		}
	};
}

/**
 * Provides a fake island to a component created with `TestBed.createComponent`, such as a child
 * component of an island, so that `injectIsland()` and the other functions of the adapter work.
 */
export function provideIslandTesting<P>(contextOrOptions: TestContext<P>
	| TestContextOptions<P>): Provider[] {
	const test = 'context' in contextOrOptions ? contextOrOptions
		: createTestContext(contextOrOptions);
	return [
		{
			provide: TEST_ISLAND,
			useFactory: () => {
				const bound = bindIsland(test.context as IslandContext<unknown>, inject(NgZone));
				inject(DestroyRef).onDestroy(bound.dispose);
				return bound;
			}
		},
		{ provide: ISLAND_BINDING, useFactory: () => inject(TEST_ISLAND).binding },
		{ provide: ISLAND, useFactory: () => inject(TEST_ISLAND).island },
		{ provide: ISLAND_CALLS, useFactory: () => inject(TEST_ISLAND).calls }
	];
}

const TEST_ISLAND = new InjectionToken<BoundIsland>('TEST_ISLAND');
