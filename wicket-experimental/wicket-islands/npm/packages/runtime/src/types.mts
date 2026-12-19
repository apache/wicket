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

import type { FormBinding } from './form.mts';
import type { ClientStore } from './store.mts';

/**
 * The client-side half of an island: what a framework adapter provides for an island type.
 */
export interface IslandModule<P> {
	/**
	 * Mounts the island into its root element.
	 */
	mount(root: HTMLElement, context: IslandContext<P>): IslandInstance<P>;
}

/**
 * A mounted island.
 */
export interface IslandInstance<P> {
	/**
	 * Delivers new props from the server. The island keeps its client-side state.
	 */
	update(props: P): void;

	/**
	 * Unmounts the island; it is not used again.
	 */
	unmount(): void;
}

/**
 * What the runtime gives a mounted island.
 */
export interface IslandContext<P> {
	/**
	 * The current props.
	 */
	readonly props: P;

	/**
	 * The key identifying the island across re-renders.
	 */
	readonly key: string;

	/**
	 * The island type, as the server rendered it.
	 */
	readonly type: string;

	/**
	 * The names of the island's calls, page-bound and page-less, as of the last time the server
	 * rendered the island: a re-render can add or drop names.
	 */
	readonly calls: readonly string[];

	/**
	 * Aborted when the island is unmounted, before any of its pending calls settles.
	 */
	readonly signal: AbortSignal;

	/**
	 * The value and form state of a form island; absent for other islands.
	 */
	readonly form?: FormBinding<unknown>;

	/**
	 * Notifies the listener of the names the server marks as stale, for an adapter to refetch
	 * what it cached under {@link queryKey} keys starting with one of them. Returns the function
	 * that stops the notifications. It is the same function for every island of the page, so an
	 * adapter can keep its page-wide cache keyed by it.
	 */
	readonly onInvalidate: (listener: (names: readonly string[]) => void) => () => void;

	/**
	 * The key to cache the results of a call under: the name first, so the server's invalidation
	 * of the name reaches it, then who shares the results, then the payload, when there is one.
	 * Who shares them is `island:<key>` for a page-bound call, whose answer is the island's own;
	 * for a page-less call it is `handle:<handle>`, or `endpoint:<url>` without a handle, so
	 * every island calling the same endpoint with the same context shares the results.
	 */
	queryKey(name: string, payload?: unknown): readonly unknown[];

	/**
	 * The page's client store of the given name, shared by every island on the page.
	 */
	store<S>(name: string): ClientStore<S>;

	/**
	 * Calls the island on the server. The returned promise settles after every update the
	 * response carries has been applied: components, props of other islands, invalidations. A
	 * name the island registered as page-less is called with a plain request instead, outside
	 * the page lock; its answer carries invalidations but no component updates.
	 *
	 * A page-bound call the server answers with a redirect, such as to the sign-in page after
	 * the session expired, does not settle: the browser leaves the page instead. Should the
	 * browser restore the page from its back-forward cache, the call is rejected as `navigated`.
	 */
	call<R = unknown>(name: string, payload?: unknown): Promise<R>;
}

/**
 * Why a call failed:
 *
 * - `invalid`: the server rejected the call or its payload, with messages saying why.
 * - `forbidden`: the call is not allowed.
 * - `expired`: the page, or the handle of a page-less call, has expired.
 * - `error`: anything else.
 * - `network`: the request did not complete.
 * - `navigated`: the server answered with a redirect, the browser left the page, and then
 *   restored it from its back-forward cache. This is not a failure: the redirect was usually the
 *   answer, so the call has most likely been carried out. Reset a busy state; do not report an
 *   error or offer a reload.
 */
export type IslandCallErrorKind =
	'invalid' | 'forbidden' | 'expired' | 'error' | 'network' | 'navigated';

const BRAND = Symbol.for('wicket-islands.IslandCallError');

/**
 * The rejection of a failed island call.
 *
 * `instanceof IslandCallError` also holds for the errors of another copy of this package: the
 * islands of separately built bundles share the runtime of the bundle that loaded first, so the
 * error a call rejects with may come from that bundle's copy.
 */
export class IslandCallError extends Error {
	static [Symbol.hasInstance](value: unknown): boolean {
		if (this !== IslandCallError) {
			return Function.prototype[Symbol.hasInstance].call(this, value);
		}
		return typeof value === 'object' && value !== null
			&& (value as { [BRAND]?: unknown })[BRAND] === true;
	}

	readonly kind: IslandCallErrorKind;

	readonly messages: readonly string[];

	constructor(kind: IslandCallErrorKind, messages: readonly string[]) {
		super(messages.length > 0 ? messages.join('; ') : kind);
		this.name = 'IslandCallError';
		this.kind = kind;
		this.messages = messages;
		Object.defineProperty(this, BRAND, { value: true });
	}
}

/**
 * Decides whether an island is shown, before its component is created: an application-wide
 * check such as the user's rights, given the island's context. It may return a promise. An
 * island it refuses stays empty.
 *
 * It decides what is shown, not what is sent: the props of a refused island are in the page all
 * the same. Whatever the user may not see, the server must not render.
 */
export type CanMount = (island: IslandContext<unknown>) => boolean | PromiseLike<boolean>;
