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

import { IslandCallError, type IslandCallErrorKind, type IslandContext, type IslandInstance,
	type IslandModule } from './types.mts';
import { HostFormBinding, type FormState } from './form.mts';
import { pageProperties } from './page.mts';
import { PROTOCOL } from './protocol.mts';
import { ClientStores } from './store.mts';
import { captureViewState, restoreViewState, type ViewState } from './view-state.mts';
import { TOPIC_AJAX_CALL_DATA, TOPIC_AJAX_CALL_DONE, TOPIC_AJAX_CALL_SUCCESS,
	TOPIC_DOM_NODE_ADDED, TOPIC_DOM_NODE_REMOVING, wicket, type WicketAjaxAttributes,
	type WicketApi } from './wicket.mts';

const ATTR_TYPE = 'data-wicket-island';
const ATTR_KEY = 'data-wicket-island-key';
const ATTR_PROTOCOL = 'data-wicket-island-protocol';
const ATTR_BUILD = 'data-wicket-island-build';
const ATTR_GLOBAL_STYLES = 'data-wicket-island-global-styles';
const SELECTOR_STATE = ':scope > script[data-wicket-island-state]';
const SELECTOR_ROOT = ':scope > [data-wicket-island-root]';

const DATA_NAME = 'wicket-islands';
const PARAM_CALL = 'island-call';
const PARAM_CALL_ID = 'island-call-id';
const PARAM_PAYLOAD = 'island-payload';
const PARAM_KEY = 'island-key';
const PAGELESS_HEADER = 'X-Wicket-Islands';
const HANDLE_HEADER = 'X-Wicket-Islands-Handle';

interface IslandState {
	props: unknown;
	calls: string[];
	ajax?: WicketAjaxAttributes;
	pageless?: Record<string, PagelessCall>;
	form?: FormState;
}

/**
 * A page-less endpoint as the island state names it: its URL, and the handle standing for the
 * context the server keeps for the island's calls.
 */
interface PagelessCall {
	url: string;
	handle?: string;
}

interface MountedIsland {
	readonly type: string;
	readonly key: string;
	readonly root: HTMLElement;
	readonly abort: AbortController;
	host: HTMLElement;
	state: IslandState;
	form?: HostFormBinding;
	instance?: IslandInstance<unknown>;
	viewState?: ViewState;
}

interface PendingCall {
	resolve(value: unknown): void;
	reject(error: IslandCallError): void;
}

interface Envelope {
	call?: string;
	ok?: boolean;
	value?: unknown;
	error?: { kind: IslandCallErrorKind; messages: string[] };
	invalidate?: string[];
	form?: { key: string; state: FormState };
}

/**
 * Finds island hosts in the page, mounts the module registered for their type, keeps them alive
 * when Wicket re-renders them, unmounts them when they are gone, and carries their calls.
 */
export class IslandRuntime {
	private readonly modules = new Map<string, IslandModule<unknown>>();

	private readonly mounted = new Map<string, MountedIsland>();

	private readonly pending = new Map<string, PendingCall>();

	private readonly left = new Set<PendingCall>();

	private readonly refused = new WeakSet<HTMLElement>();

	private readonly completeBuilds = new Set<string>();

	private readonly reported = new WeakSet<Element>();

	private globalStylesWarned = false;

	private readonly invalidationListeners = new Set<(keys: readonly string[]) => void>();

	readonly stores = new ClientStores();

	private api?: WicketApi;

	private callSequence = 0;

	register(type: string, module: IslandModule<unknown>): void {
		this.modules.set(type, module);
		this.connect();
		this.scan(document.documentElement);
	}

	/**
	 * Marks the build whose modules are at a URL as complete: every island type it has is
	 * registered. From then on an island the server routed to that build, but whose type was never
	 * registered, is reported, rather than left empty without a word.
	 */
	completeBuild(base: string): void {
		const build = buildOf(base);
		if (build === undefined) {
			console.error(`Wicket Islands: '${base}' is not the URL of a build.`);
			return;
		}
		this.completeBuilds.add(build);
		this.connect();
		this.checkTypes(document.documentElement);
	}

	/**
	 * Listens to the query keys the server marks as stale. The same function for the life of the
	 * runtime; every island context hands it out.
	 */
	readonly onInvalidate = (listener: (keys: readonly string[]) => void): (() => void) => {
		this.invalidationListeners.add(listener);
		return () => this.invalidationListeners.delete(listener);
	};

	private connect(): void {
		if (this.api) {
			return;
		}
		const api = wicket();
		this.api = api;
		api.Event.subscribe(TOPIC_DOM_NODE_REMOVING,
			(_event, element: Element) => this.captureViewStates(element));
		api.Event.subscribe(TOPIC_DOM_NODE_ADDED, (_event, element: Element) => {
			this.scan(element);
			this.checkTypes(element);
		});
		api.Event.subscribe(TOPIC_AJAX_CALL_DATA,
			(_event, _attributes: unknown, name: string, value: string) => {
				if (name === DATA_NAME) {
					this.receive(value);
				}
			});
		api.Event.subscribe(TOPIC_AJAX_CALL_DONE, () => this.sweep());
		api.Event.subscribe(TOPIC_AJAX_CALL_SUCCESS, () => this.sweep());
		window.addEventListener('pageshow', event => {
			if (event.persisted) {
				this.rejectLeft();
			}
		});
	}

	/**
	 * Rejects the calls whose answer redirected the browser away, now that it brought the page
	 * back from its back-forward cache.
	 */
	private rejectLeft(): void {
		const left = [...this.left];
		this.left.clear();
		for (const call of left) {
			call.reject(new IslandCallError('navigated',
				['The page was left before the call was answered.']));
		}
	}

	private captureViewStates(element: Element): void {
		for (const island of this.mounted.values()) {
			if (element.contains(island.root)) {
				island.viewState = captureViewState(island.root);
			}
		}
	}

	private scan(element: Element): void {
		const hosts: Element[] = [];
		if (element.matches(`[${ATTR_TYPE}]`)) {
			hosts.push(element);
		}
		hosts.push(...element.querySelectorAll(`[${ATTR_TYPE}]`));
		for (const host of hosts) {
			try {
				this.attach(host as HTMLElement);
			} catch (e) {
				console.error(`Wicket Islands: cannot mount island host ${host.id}`, e);
			}
		}
		this.checkGlobalStyles();
	}

	private checkTypes(element: Element): void {
		if (this.completeBuilds.size === 0) {
			return;
		}
		for (const host of hostsIn(element, `[${ATTR_BUILD}]`)) {
			const type = host.getAttribute(ATTR_TYPE)!;
			const build = buildOf(host.getAttribute(ATTR_BUILD)!);
			if (build !== undefined && this.completeBuilds.has(build) && !this.modules.has(type) &&
				!this.reported.has(host)) {
				this.reported.add(host);
				console.error(`Wicket Islands: island ${host.id} has type '${type}', which its `
					+ `build at ${build} does not have. Is the type misspelled on the server?`);
			}
		}
	}

	/**
	 * Warns, in development, when an island opted out of the global styles of its build while
	 * another island of that build brought them, since they then apply to the whole page.
	 */
	private checkGlobalStyles(): void {
		if (this.globalStylesWarned || pageProperties().development !== true) {
			return;
		}
		const styled = new Map<string, Element>();
		for (const host of hostsIn(document.documentElement, `[${ATTR_GLOBAL_STYLES}]`)) {
			const build = buildOf(host.getAttribute(ATTR_BUILD) ?? '');
			if (build !== undefined && !styled.has(build)) {
				styled.set(build, host);
			}
		}
		if (styled.size === 0) {
			return;
		}
		for (const host of hostsIn(document.documentElement, `[${ATTR_BUILD}]`)) {
			const bringer = styled.get(buildOf(host.getAttribute(ATTR_BUILD)!) ?? '');
			if (bringer !== undefined && !host.hasAttribute(ATTR_GLOBAL_STYLES)) {
				this.globalStylesWarned = true;
				console.warn(`Wicket Islands: island ${host.id} does not want the global styles of `
					+ `its build, but island ${bringer.id} on the same page brings them, and they `
					+ 'apply to the whole page.');
				return;
			}
		}
	}

	private attach(host: HTMLElement): void {
		const key = host.getAttribute(ATTR_KEY);
		const type = host.getAttribute(ATTR_TYPE);
		if (!key || !type) {
			return;
		}

		const existing = this.mounted.get(key);
		if (existing) {
			if (existing.host !== host && !existing.host.isConnected) {
				this.transfer(existing, host);
			}
			return;
		}

		const module = this.modules.get(type);
		if (!module) {
			return;
		}
		if (host.getAttribute(ATTR_PROTOCOL) !== String(PROTOCOL)) {
			this.refuse(host, type);
			return;
		}

		const island: MountedIsland = {
			type,
			key,
			host,
			root: findRoot(host),
			state: readState(host),
			abort: new AbortController()
		};
		if (island.state.form) {
			island.form = new HostFormBinding(() => island.host, () => island.state.form!);
		}
		this.mounted.set(key, island);
		try {
			island.instance = module.mount(island.root, this.createContext(island));
		} catch (e) {
			this.mounted.delete(key);
			island.abort.abort();
			island.root.replaceChildren();
			throw e;
		}
	}

	/**
	 * Leaves an island unmounted that the server rendered for another protocol, and says why once.
	 */
	private refuse(host: HTMLElement, type: string): void {
		if (this.refused.has(host)) {
			return;
		}
		this.refused.add(host);
		host.querySelector(SELECTOR_ROOT)?.replaceChildren();
		const rendered = host.getAttribute(ATTR_PROTOCOL) ?? 'none';
		console.error(`Wicket Islands: island ${host.id} of type '${type}' is not mounted. The ` +
			`server rendered it for protocol ${rendered}, but its module was built for protocol ` +
			`${PROTOCOL}: build it against the wicket-islands version the server runs.`);
	}

	/**
	 * Moves a mounted island into the host Wicket rendered in place of its old one, and gives it
	 * back the focus and scroll offsets that leaving the document dropped.
	 */
	private transfer(island: MountedIsland, host: HTMLElement): void {
		findRoot(host).replaceWith(island.root);
		island.host = host;
		island.state = readState(host);
		try {
			island.instance?.update(island.state.props);
		} catch (e) {
			console.error(`Wicket Islands: updating island ${host.id} of type '${island.type}' `
				+ 'failed', e);
		}
		island.form?.refresh();
		if (island.viewState) {
			restoreViewState(island.root, island.viewState);
			island.viewState = undefined;
		}
	}

	private sweep(): void {
		for (const island of [...this.mounted.values()]) {
			if (!island.host.isConnected) {
				this.unmount(island);
			}
		}
	}

	private unmount(island: MountedIsland): void {
		this.mounted.delete(island.key);
		island.abort.abort();
		try {
			island.instance?.unmount();
		} catch (e) {
			console.error(`Wicket Islands: unmounting island ${island.type} failed`, e);
		}
	}

	private createContext(island: MountedIsland): IslandContext<unknown> {
		return {
			get props() {
				return island.state.props;
			},
			key: island.key,
			type: island.type,
			get calls() {
				return callNames(island.state);
			},
			signal: island.abort.signal,
			form: island.form,
			onInvalidate: this.onInvalidate,
			queryKey: (name, payload) => {
				const key: unknown[] = [name, this.queryScope(island, name)];
				return payload === undefined ? key : [...key, payload];
			},
			store: name => this.stores.get(name),
			call: <R,>(name: string, payload?: unknown) => this.call(island, name, payload) as Promise<R>
		};
	}

	/**
	 * Who shares the cached results of a call: the island itself for a page-bound call, whose
	 * answer can depend on the island; every island with the same handle, or without one the same
	 * endpoint, for a page-less call.
	 */
	private queryScope(island: MountedIsland, name: string): string {
		const pageless = this.pageless(island, name);
		if (!pageless) {
			return `island:${island.key}`;
		}
		return pageless.handle ? `handle:${pageless.handle}` : `endpoint:${pageless.url}`;
	}

	private pageless(island: MountedIsland, name: string): PagelessCall | undefined {
		const pageless = island.state.pageless;
		return pageless && Object.hasOwn(pageless, name) ? pageless[name] : undefined;
	}

	private call(island: MountedIsland, name: string, payload: unknown): Promise<unknown> {
		if (island.abort.signal.aborted) {
			return Promise.reject(unmounted());
		}

		const pageless = this.pageless(island, name);
		if (pageless) {
			return this.callPageless(pageless, payload, island.abort.signal);
		}
		const ajax = island.state.ajax;
		if (!ajax) {
			return Promise.reject(new IslandCallError('invalid', [`Unknown call '${name}'.`]));
		}

		const id = String(++this.callSequence);
		const parameters: Record<string, string> = {
			[PARAM_CALL]: name,
			[PARAM_CALL_ID]: id,
			[PARAM_KEY]: island.key
		};
		if (payload !== undefined) {
			parameters[PARAM_PAYLOAD] = JSON.stringify(payload);
		}

		return new Promise((resolve, reject) => {
			this.pending.set(id, { resolve, reject });
			let sent = false;
			let redirected = false;
			this.api!.Ajax.ajax({
				...ajax,
				ep: parameters,
				bsh: [() => {
					sent = true;
				}],
				fh: [(_attributes: unknown, xhr: { status?: number } | null) => this.fail(id,
					...(xhr ? failureOf(xhr.status) : unreadable()))],
				coh: [(_attributes: unknown, xhr: AjaxResponse | null) => {
					redirected = Boolean(xhr?.getResponseHeader(AJAX_LOCATION));
				}],
				dh: [() => this.unanswered(id, sent, redirected)]
			});
		});
	}

	/**
	 * Ends a page-bound call whose response carried no answer. After a redirect the page goes
	 * away, so the call is left unsettled rather than failed, unless the page comes back.
	 */
	private unanswered(id: string, sent: boolean, redirected: boolean): void {
		if (redirected) {
			const pending = this.pending.get(id);
			if (pending) {
				this.pending.delete(id);
				this.left.add(pending);
			}
			return;
		}
		this.fail(id, 'error', sent ? 'The server did not answer the call.'
			: 'The call was not sent.');
	}

	private async callPageless(pageless: PagelessCall, payload: unknown,
		signal: AbortSignal): Promise<unknown> {
		const headers: Record<string, string> = {
			'Content-Type': 'application/json',
			[PAGELESS_HEADER]: '1'
		};
		if (pageless.handle) {
			headers[HANDLE_HEADER] = pageless.handle;
		}
		let response: Response;
		try {
			response = await fetch(pageless.url, {
				method: 'POST',
				credentials: 'same-origin',
				headers,
				body: payload === undefined ? '' : JSON.stringify(payload),
				signal
			});
		} catch {
			throw signal.aborted ? unmounted() : new IslandCallError('network',
				['The call did not complete.']);
		}
		if (!response.ok) {
			const [kind, message] = failureOf(response.status);
			throw new IslandCallError(kind, [message]);
		}

		let envelope: Envelope;
		try {
			envelope = await response.json() as Envelope;
		} catch {
			throw signal.aborted ? unmounted()
				: new IslandCallError('error', ['The server did not answer the call.']);
		}
		this.invalidate(envelope);
		if (!envelope.ok) {
			throw new IslandCallError(envelope.error?.kind ?? 'error', envelope.error?.messages ?? []);
		}
		return envelope.value;
	}

	private invalidate(envelope: Envelope): void {
		if (envelope.invalidate && envelope.invalidate.length > 0) {
			for (const listener of this.invalidationListeners) {
				listener(envelope.invalidate);
			}
		}
	}

	private receive(value: string): void {
		let envelope: Envelope;
		try {
			envelope = JSON.parse(value) as Envelope;
		} catch (e) {
			console.error('Wicket Islands: cannot read the answer of a call', e);
			return;
		}

		this.sweep();
		this.invalidate(envelope);
		if (envelope.form) {
			this.applyFormState(envelope.form.key, envelope.form.state);
		}

		if (envelope.call === undefined) {
			return;
		}
		const pending = this.pending.get(envelope.call);
		if (!pending) {
			return;
		}
		this.pending.delete(envelope.call);
		if (envelope.ok) {
			pending.resolve(envelope.value);
		} else {
			pending.reject(new IslandCallError(envelope.error?.kind ?? 'error',
				envelope.error?.messages ?? []));
		}
	}

	private applyFormState(key: string, state: FormState): void {
		const island = this.mounted.get(key);
		if (island?.form) {
			island.state = { ...island.state, form: state };
			island.form.refreshState();
		}
	}

	private fail(id: string, kind: IslandCallErrorKind, message: string): void {
		const pending = this.pending.get(id);
		if (pending) {
			this.pending.delete(id);
			pending.reject(new IslandCallError(kind, [message]));
		}
	}
}

const AJAX_LOCATION = 'Ajax-Location';

interface AjaxResponse {
	getResponseHeader(name: string): string | null;
}

/**
 * The directory of a URL, without a path parameter such as <code>;jsessionid</code> or a query:
 * the build a module at that URL belongs to.
 */
function buildOf(url: string): string | undefined {
	try {
		return new URL('.', new URL(url, document.baseURI)).href;
	} catch {
		return undefined;
	}
}

function hostsIn(element: Element, selector: string): Element[] {
	const hosts: Element[] = element.matches(selector) ? [element] : [];
	hosts.push(...element.querySelectorAll(selector));
	return hosts;
}

function callNames(state: IslandState): readonly string[] {
	const names = new Set(state.calls);
	if (state.pageless) {
		for (const name of Object.keys(state.pageless)) {
			names.add(name);
		}
	}
	return [...names];
}

function unmounted(): IslandCallError {
	return new IslandCallError('error', ['The island is no longer mounted.']);
}

/**
 * Why a request failed, from the HTTP status of its response; none, or 0, when no response came.
 */
function failureOf(status: number | undefined): [IslandCallErrorKind, string] {
	if (status === 403) {
		return ['forbidden', 'The call is not allowed.'];
	}
	if (status) {
		return ['error', `The server answered ${status}.`];
	}
	return ['network', 'The call did not complete.'];
}

function unreadable(): [IslandCallErrorKind, string] {
	return ['error', 'The answer of the server could not be read.'];
}

function findRoot(host: HTMLElement): HTMLElement {
	const root = host.querySelector<HTMLElement>(SELECTOR_ROOT);
	if (!root) {
		throw new Error(`Wicket Islands: island host ${host.id} has no root element.`);
	}
	return root;
}

function readState(host: HTMLElement): IslandState {
	const script = host.querySelector(SELECTOR_STATE);
	if (!script?.textContent) {
		throw new Error(`Wicket Islands: island host ${host.id} has no state.`);
	}
	return JSON.parse(script.textContent) as IslandState;
}
