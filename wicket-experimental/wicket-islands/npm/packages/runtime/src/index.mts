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

import { PROTOCOL } from './protocol.mts';
import { IslandRuntime } from './runtime.mts';
import type { IslandModule } from './types.mts';

export { PROTOCOL } from './protocol.mts';
export { IslandRuntime } from './runtime.mts';
export type { FormBinding, FormState } from './form.mts';
export type { ClientStore } from './store.mts';
export { IslandCallError } from './types.mts';
export type { CanMount, IslandCallErrorKind, IslandContext, IslandInstance,
	IslandModule } from './types.mts';
export { mountWhenReady, type MountSteps } from './mount.mts';
export { pageLocale, pageProperties, type PageProperties } from './page.mts';

const GLOBAL_KEY = '__wicketIslandsRuntimes';

/**
 * The runtime of the page for this package's protocol. It is kept on the window, so the copies of
 * this package in separate builds, such as an application's and a library's, share one runtime
 * when they speak the same protocol. A copy speaking another protocol gets a runtime of its own,
 * which refuses the islands the server rendered.
 */
export function runtime(): IslandRuntime {
	const scope = globalThis as { [GLOBAL_KEY]?: Record<number, IslandRuntime> };
	const runtimes = scope[GLOBAL_KEY] ??= {};
	return runtimes[PROTOCOL] ??= new IslandRuntime();
}

/**
 * The nonce of the page's Content Security Policy, for style or script elements a component
 * library injects; undefined when the policy uses no nonces. Wicket renders it in a
 * <code>csp-nonce</code> meta tag, as Vite expects.
 */
export function cspNonce(): string | undefined {
	const meta = document.querySelector<HTMLMetaElement>('meta[property="csp-nonce"]');
	return meta?.nonce || meta?.getAttribute('nonce') || undefined;
}

/**
 * Tells the runtime that every island type of a build is registered, for a build that registers
 * all its types at once, such as an Angular application. Islands the server routed to that build
 * whose type was never registered are then reported in the console.
 *
 * @param base the URL of a module in the root directory of the build, usually the entry module's
 *     own <code>import.meta.url</code>; only its directory counts
 */
export function completeBuild(base: string | URL): void {
	runtime().completeBuild(String(base));
}

/**
 * Registers the module for an island type and mounts every island of that type on the page.
 * Called by the entry modules the Vite plugin generates.
 */
export function registerIsland<P>(type: string, module: IslandModule<P>): void {
	runtime().register(type, module as IslandModule<unknown>);
}
