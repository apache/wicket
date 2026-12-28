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

import { createComponent, createEnvironmentInjector, isDevMode, NgZone, outputBinding,
	reflectComponentType, runInInjectionContext, twoWayBinding, type ApplicationRef,
	type Binding, type ComponentMirror, type ComponentRef, type EnvironmentInjector,
	type EnvironmentProviders, type Provider, type Type } from '@angular/core';
import { mountWhenReady, type IslandCallError, type IslandContext,
	type IslandModule } from '@apache-wicket/islands';
import { bindIsland, inputEqual } from './binding.mts';
import type { Observable } from 'rxjs';
import type { IslandDefinition } from './island.mts';
import { ISLAND_CALL_ERROR_HANDLER, ISLAND_ROOT, type IslandBinding } from './tokens.mts';

/**
 * Decides whether an island may be shown, in its island injector, before its component is
 * loaded.
 */
export type IslandCanMount = (definition: IslandDefinition<unknown, unknown>,
	island: IslandContext<unknown>) => boolean | PromiseLike<boolean>;

/**
 * Where islands are created: the injector their island injectors descend from, and the
 * application their views are attached to.
 */
export interface IslandHost {
	readonly injector: EnvironmentInjector;
	readonly appRef: ApplicationRef;
	readonly islandProviders?: readonly (Provider | EnvironmentProviders)[];
	readonly canMount?: IslandCanMount;
}

interface Prepared {
	readonly host: IslandHost;
	readonly component: Type<unknown>;
	readonly injector: EnvironmentInjector;
	readonly binding: IslandBinding;
	readonly dispose: () => void;
}

/**
 * The island module of a definition, whose islands are created in the host it is given.
 *
 * @param created called with the component of each island once it exists, or with
 *     `undefined` and the cause, if any, when the island is not shown
 */
export function createIslandModule(definitionOrComponent: IslandDefinition<unknown, unknown>
	| Type<unknown>, host: () => IslandHost | PromiseLike<IslandHost>,
	created?: (ref: ComponentRef<unknown> | undefined, error?: unknown) => void
): IslandModule<unknown> {
	const definition: IslandDefinition<unknown, unknown> =
		typeof definitionOrComponent === 'function' ? { component: definitionOrComponent }
			: definitionOrComponent;
	return {
		mount(root, context) {
			return mountWhenReady<unknown, Prepared>(root, context, {
				prepare: () => prepare(definition, context, host, root).then(prepared => {
					if (prepared === false) {
						created?.(undefined);
					}
					return prepared;
				}, error => {
					created?.(undefined, error);
					throw error;
				}),
				create: (prepared, props) => {
					try {
						const instance = create(root, definition, context, prepared, props);
						created?.(instance.ref);
						return instance;
					} catch (e) {
						release(prepared);
						created?.(undefined, e);
						throw e;
					}
				},
				discard: release
			});
		}
	};
}

async function prepare(definition: IslandDefinition<unknown, unknown>,
	context: IslandContext<unknown>, host: () => IslandHost | PromiseLike<IslandHost>,
	root: HTMLElement): Promise<Prepared | false> {
	const resolved = await host();
	const zone = resolved.injector.get(NgZone);
	const { binding, providers, dispose } = bindIsland(context, zone);
	const injector = createEnvironmentInjector([
		...providers,
		{ provide: ISLAND_ROOT, useValue: root },
		...(resolved.islandProviders ?? []),
		...(definition.providers ?? [])
	], resolved.injector, `Island ${context.type}`);
	const prepared: Prepared = { host: resolved, component: undefined!, injector, binding,
		dispose };
	try {
		const canMount = resolved.canMount;
		if (canMount
			&& !await runInInjectionContext(injector, () => canMount(definition, context))) {
			release(prepared);
			return false;
		}
		return { ...prepared, component: await loadComponent(definition) };
	} catch (e) {
		release(prepared);
		throw e;
	}
}

function release(prepared: Prepared): void {
	prepared.injector.destroy();
	prepared.dispose();
}

async function loadComponent(
	definition: IslandDefinition<unknown, unknown>): Promise<Type<unknown>> {
	if (definition.component) {
		return definition.component;
	}
	if (!definition.loadComponent) {
		throw new Error('An island definition needs a component or loadComponent');
	}
	const loading = definition.loadComponent();
	const loaded = 'subscribe' in loading ? await firstValue(loading) : await loading;
	return typeof loaded === 'function' ? loaded : loaded.default;
}

function firstValue<T>(source: Observable<T>): Promise<T> {
	return new Promise((resolve, reject) => {
		let done = false;
		let subscription: { unsubscribe(): void } | undefined;
		subscription = source.subscribe({
			next: value => {
				done = true;
				resolve(value);
				subscription?.unsubscribe();
			},
			error: reject,
			complete: () => reject(new Error('loadComponent completed without a component'))
		});
		if (done) {
			subscription.unsubscribe();
		}
	});
}

function create(root: HTMLElement, definition: IslandDefinition<unknown, unknown>,
	context: IslandContext<unknown>, prepared: Prepared,
	props: unknown): { ref: ComponentRef<unknown>; update(props: unknown): void; unmount(): void } {
	const { host, component, injector, binding } = prepared;
	const mirror = reflectComponentType(component);
	if (!mirror) {
		throw new Error(`${component.name} is not a component`);
	}
	const formModel = binding.formValue !== undefined && hasModel(mirror, 'value');
	const bindings: Binding[] = [];
	if (formModel) {
		bindings.push(twoWayBinding('value', binding.formValue!));
	}
	let ref: ComponentRef<unknown> | undefined;
	let destroyed = false;
	for (const output of mirror.outputs) {
		if (formModel && output.templateName === 'valueChange') {
			continue;
		}
		bindings.push(outputBinding(output.templateName, (payload: unknown) => {
			if (!destroyed && ref) {
				forward(context, binding, ref, output.templateName, payload);
			}
		}));
	}
	const inputs = new Inputs(mirror, definition, root, context.type, formModel);
	const render = (next: unknown) => {
		binding.props.set(next);
		inputs.set(ref!, next);
		ref!.changeDetectorRef.detectChanges();
	};
	binding.zone.run(() => {
		ref = createComponent(component, { environmentInjector: injector, hostElement: root,
			bindings });
		host.appRef.attachView(ref.hostView);
		try {
			render(props);
		} catch (e) {
			destroyed = true;
			destroyFailed(ref, root);
			throw e;
		}
	});
	let attached = true;
	return {
		ref: ref!,
		update(next) {
			binding.zone.run(() => {
				try {
					render(next);
				} catch (e) {
					// Attached, a view that throws keeps the ones after it from being refreshed
					host.appRef.detachView(ref!.hostView);
					attached = false;
					throw e;
				}
				if (!attached) {
					host.appRef.attachView(ref!.hostView);
					attached = true;
				}
				binding.rendered.forEach(listener => listener());
			});
		},
		unmount() {
			destroyed = true;
			ref!.destroy();
			release(prepared);
		}
	};
}

/**
 * Destroys a component whose first render failed, and puts the root, which Angular removes with
 * it, back in its host. What its `ngOnDestroy` throws, for want of something the render would have
 * set up, does not hide why the render failed.
 */
function destroyFailed(ref: ComponentRef<unknown>, root: HTMLElement): void {
	const { parentNode, nextSibling } = root;
	try {
		ref.destroy();
	} catch (e) {
		console.error('Wicket Islands: destroying an island that failed to render failed', e);
	}
	parentNode?.insertBefore(root, nextSibling);
}

function hasModel(mirror: ComponentMirror<unknown>, name: string): boolean {
	return mirror.inputs.some(input => input.templateName === name)
		&& mirror.outputs.some(output => output.templateName === `${name}Change`);
}

/**
 * Sends what an output emitted as a call of the same name, when the server declares one.
 */
function forward(context: IslandContext<unknown>, binding: IslandBinding,
	ref: ComponentRef<unknown>, name: string, payload: unknown): void {
	if (!context.calls.includes(name)) {
		return;
	}
	binding.pending.update(count => count + 1);
	context.call(name, payload).then(() => binding.zone.run(() => {
		binding.pending.update(count => count - 1);
		binding.error.set(undefined);
	}), (error: IslandCallError) => binding.zone.run(() => {
		binding.pending.update(count => count - 1);
		if (error?.kind === 'navigated' || context.signal.aborted) {
			return;
		}
		binding.error.set(error);
		ref.injector.get(ISLAND_CALL_ERROR_HANDLER)(error, name, payload);
	}));
}

/**
 * Sets the inputs of an island's component from its props, keeping the previous value of an
 * input whose new value is equal, so that signals depending on it do not change.
 */
class Inputs {
	private readonly byTemplateName = new Map<string, string>();

	private readonly templateNameOf = new Map<string, string>();

	private readonly last = new Map<string, unknown>();

	private readonly warned = new Set<string>();

	constructor(private readonly mirror: ComponentMirror<unknown>,
		private readonly definition: IslandDefinition<unknown, unknown>,
		private readonly root: HTMLElement, private readonly type: string,
		private readonly formModel: boolean) {
		for (const input of mirror.inputs) {
			this.byTemplateName.set(input.templateName, input.templateName);
			this.templateNameOf.set(input.propName, input.templateName);
		}
	}

	set(ref: ComponentRef<unknown>, props: unknown): void {
		const values = this.values(props);
		for (const [name, value] of values) {
			if (this.last.has(name) && inputEqual(this.last.get(name), value)) {
				continue;
			}
			this.last.set(name, value);
			ref.setInput(name, value);
		}
		for (const name of [...this.last.keys()]) {
			if (!values.has(name)) {
				this.last.delete(name);
				ref.setInput(name, undefined);
				this.warn(`cleared:${name}`, 'the server no longer sends a value for input '
					+ `"${name}" of ${this.mirror.selector || 'its component'}, which is cleared`);
			}
		}
	}

	private values(props: unknown): Map<string, unknown> {
		const mapping = this.definition.inputs;
		const source = mapping ? mapping(props) : (props ?? {}) as Record<string, unknown>;
		const names = mapping ? this.templateNameOf : this.byTemplateName;
		const values = new Map<string, unknown>();
		for (const [key, value] of Object.entries(source)) {
			const name = names.get(key);
			if (name === undefined) {
				const source = mapping ? 'the inputs mapping gives' : 'the server sends';
				this.warn(`unknown:${key}`,
					`${source} "${key}", which its component has no input for`);
			} else if (this.formModel && name === 'value') {
				this.warn('value', 'a prop "value" collides with the value of the form island, '
					+ 'which the component\'s model input "value" holds; it is ignored');
			} else {
				values.set(name, value);
			}
		}
		return values;
	}

	private warn(subject: string, message: string): void {
		if (isDevMode() && !this.warned.has(subject)) {
			this.warned.add(subject);
			console.warn(`Wicket Islands: island ${this.root.parentElement?.id} of type `
				+ `'${this.type}': ${message}.`);
		}
	}
}
