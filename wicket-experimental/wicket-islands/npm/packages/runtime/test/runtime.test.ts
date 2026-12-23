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

import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { cspNonce, IslandCallError, IslandRuntime, mountWhenReady, pageLocale, pageProperties,
	PROTOCOL, registerIsland, type IslandContext, type IslandInstance,
	type IslandModule } from '../src/index.mts';
import { component, data, failRequest, formHost, host, redirect, redirects, requests, respond, setUpWicket,
	stop, wicket } from './wicket-fixture';

interface Props {
	label: string;
}

/**
 * A promise and the functions settling it.
 */
function deferred<T>(): { promise: Promise<T>; resolve(value: T): void; reject(error: unknown): void } {
	let resolve!: (value: T) => void;
	let reject!: (error: unknown) => void;
	const promise = new Promise<T>((onResolve, onReject) => {
		resolve = onResolve;
		reject = onReject;
	});
	return { promise, resolve, reject };
}

function settle(): Promise<void> {
	return new Promise(resolve => setTimeout(resolve, 0));
}

/**
 * Puts content into the root of an island host, as Wicket renders the body of the island's tag.
 */
function withPlaceholder(markup: string, content: string): string {
	return markup.replace('<div data-wicket-island-root></div>',
		`<div data-wicket-island-root>${content}</div>`);
}

function rootOf(id: string): HTMLElement {
	return document.getElementById(id)!.querySelector<HTMLElement>('[data-wicket-island-root]')!;
}

/**
 * Dispatches the event the browser fires when it shows the page, from its back-forward cache when
 * persisted.
 */
function pageshow(persisted: boolean): void {
	const event = new Event('pageshow');
	Object.defineProperty(event, 'persisted', { value: persisted });
	window.dispatchEvent(event);
}

/**
 * Fires a call whose outcome the test does not care about.
 */
function ignore(call: Promise<unknown>): void {
	call.catch(() => undefined);
}

/**
 * An island module that records what the runtime does with it.
 */
class Recorder {
	mounts: { root: HTMLElement; context: IslandContext<Props> }[] = [];
	updates: Props[] = [];
	unmounts = 0;

	module(): IslandModule<Props> {
		return {
			mount: (root, context) => {
				root.textContent = context.props.label;
				this.mounts.push({ root, context });
				return {
					update: props => {
						root.textContent = props.label;
						this.updates.push(props);
					},
					unmount: () => {
						this.unmounts++;
					}
				};
			}
		};
	}

	get context(): IslandContext<Props> {
		return this.mounts[this.mounts.length - 1].context;
	}
}

describe('IslandRuntime', () => {
	let runtime: IslandRuntime;
	let recorder: Recorder;

	beforeEach(() => {
		setUpWicket();
		runtime = new IslandRuntime();
		recorder = new Recorder();
		document.body.innerHTML = `<div id="panel">${host('board1', 'board', 'k1', { label: 'one' })}</div>` +
			'<span id="label">before</span>';
	});

	it('mounts the islands on the page when their module registers', () => {
		runtime.register('board', recorder.module());

		expect(recorder.mounts).toHaveLength(1);
		const { root, context } = recorder.mounts[0];
		expect(root.parentElement?.id).toBe('board1');
		expect(root.hasAttribute('data-wicket-island-root')).toBe(true);
		expect(context.props).toEqual({ label: 'one' });
		expect(context.key).toBe('k1');
	});

	it('ignores islands of other types', () => {
		runtime.register('chart', recorder.module());

		expect(recorder.mounts).toHaveLength(0);
	});

	it('sends a call as a Wicket Ajax request', () => {
		runtime.register('board', recorder.module());

		ignore(recorder.context.call('probe', { x: 1, y: 2 }));

		expect(requests).toHaveLength(1);
		const { attributes } = requests[0];
		expect(attributes.u).toBe('./call?board1');
		expect(attributes.m).toBe('POST');
		expect(attributes.ep).toEqual({
			'island-call': 'probe',
			'island-call-id': '1',
			'island-key': 'k1',
			'island-payload': '{"x":1,"y":2}'
		});
	});

	it('omits the payload of a call without one', () => {
		runtime.register('board', recorder.module());

		ignore(recorder.context.call('reset'));

		expect(requests[0].attributes.ep).toEqual({
			'island-call': 'reset',
			'island-call-id': '1',
			'island-key': 'k1'
		});
	});

	it('resolves a call after the components of the response are updated', async () => {
		runtime.register('board', recorder.module());
		const result = recorder.context.call('probe', {}).then(value => ({
			value,
			label: document.getElementById('label')?.textContent
		}));

		respond(requests[0], component('label', '<span id="label">after</span>') +
			data({ call: '1', ok: true, value: { distance: 3 }, invalidate: [] }));

		await expect(result).resolves.toEqual({ value: { distance: 3 }, label: 'after' });
	});

	it('rejects a rejected call with its kind and messages, after its updates', async () => {
		runtime.register('board', recorder.module());
		const result = recorder.context.call('probe', {}).catch((error: IslandCallError) => ({
			error,
			label: document.getElementById('label')?.textContent
		}));

		respond(requests[0], component('label', '<span id="label">after</span>') +
			data({ call: '1', ok: false, error: { kind: 'invalid', messages: ['The game is over.'] } }));

		const { error, label } = await result as { error: IslandCallError; label: string };
		expect(error).toBeInstanceOf(IslandCallError);
		expect(error.kind).toBe('invalid');
		expect(error.messages).toEqual(['The game is over.']);
		expect(label).toBe('after');
	});

	it('rejects a call that does not reach the server', async () => {
		runtime.register('board', recorder.module());
		const result = recorder.context.call('probe', {});

		failRequest(requests[0]);

		await expect(result).rejects.toMatchObject({ kind: 'network' });
	});

	it('rejects a call the server answers with an HTTP error as an error, not a network failure', async () => {
		runtime.register('board', recorder.module());
		const failed = recorder.context.call('probe', {});
		const refused = recorder.context.call('probe', {});
		const unreadable = recorder.context.call('probe', {});

		failRequest(requests[0], 500);
		failRequest(requests[1], 403);
		failRequest(requests[2], null);

		await expect(failed).rejects.toMatchObject({ kind: 'error', messages: ['The server answered 500.'] });
		await expect(refused).rejects.toMatchObject({ kind: 'forbidden' });
		await expect(unreadable).rejects.toMatchObject({ kind: 'error' });
	});

	it('sends only the Ajax attributes of the island state, and its own handlers', () => {
		runtime.register('board', recorder.module());

		ignore(recorder.context.call('probe', {}));

		expect(Object.keys(requests[0].attributes).sort()).toEqual(['bsh', 'ch', 'coh', 'dh', 'ep', 'fh', 'm', 'u']);
	});

	it('rejects a page-bound call of an island without page-bound calls', async () => {
		document.body.innerHTML = host('board1', 'board', 'k1', { label: 'one' }, null);
		runtime.register('board', recorder.module());

		await expect(recorder.context.call('probe', {})).rejects.toMatchObject({ kind: 'invalid' });
		expect(requests).toHaveLength(0);
	});

	it('rejects a call the server does not answer', async () => {
		runtime.register('board', recorder.module());
		const result = recorder.context.call('probe', {});

		respond(requests[0], '');

		await expect(result).rejects.toMatchObject({ kind: 'error',
			messages: ['The server did not answer the call.'] });
	});

	it('rejects a call a precondition stopped as not sent', async () => {
		runtime.register('board', recorder.module());
		const result = recorder.context.call('probe', {});

		stop(requests[0]);

		await expect(result).rejects.toMatchObject({ kind: 'error', messages: ['The call was not sent.'] });
	});

	it('leaves a call the server answers with a redirect unsettled while the browser leaves the page', async () => {
		runtime.register('board', recorder.module());
		const settled = vi.fn();
		recorder.context.call('probe', {}).then(settled, settled);

		redirect(requests[0], '/signin');
		await new Promise(resolve => setTimeout(resolve, 10));

		expect(redirects).toEqual(['/signin']);
		expect(settled).not.toHaveBeenCalled();
	});

	it('rejects a call left by a redirect as navigated when the page comes back from the back-forward cache', async () => {
		runtime.register('board', recorder.module());
		const left = recorder.context.call('probe', {});
		const open = vi.fn();
		recorder.context.call('probe', {}).then(open, open);
		redirect(requests[0], '/overview');

		pageshow(false);
		await settle();
		expect(open).not.toHaveBeenCalled();

		pageshow(true);
		const error = await left.catch((e: unknown) => e) as IslandCallError;
		expect(error).toBeInstanceOf(IslandCallError);
		expect(error.kind).toBe('navigated');
		expect(error.messages).toEqual(['The page was left before the call was answered.']);
		await settle();
		expect(open).not.toHaveBeenCalled();
	});

	it('gives an island its type and the names of its calls as of its last render', () => {
		document.body.innerHTML = `<div id="panel">${host('board1', 'board', 'k1', { label: 'one' },
			'./call?board1', { scores: { url: './scores' }, members: { url: './members' } })}</div>`;
		runtime.register('board', recorder.module());
		const { context } = recorder;

		expect(context.type).toBe('board');
		expect(context.calls).toEqual(['probe', 'scores', 'members']);

		ignore(context.call('probe', {}));
		respond(requests[0], component('panel',
			`<div id="panel">${host('board1', 'board', 'k1', { label: 'two' }, null)}</div>`));

		expect(context.calls).toEqual([]);
	});

	it('empties the root of an island it refuses for its protocol', () => {
		const error = vi.spyOn(console, 'error').mockImplementation(() => undefined);
		document.body.innerHTML = withPlaceholder(host('board1', 'board', 'k1', { label: 'one' })
			.replace(`data-wicket-island-protocol="${PROTOCOL}"`, 'data-wicket-island-protocol="0"'),
		'<p>Loading</p>');

		runtime.register('board', recorder.module());

		expect(rootOf('board1').childNodes).toHaveLength(0);
		error.mockRestore();
	});

	it('empties the root of an island whose module failed to mount', () => {
		const error = vi.spyOn(console, 'error').mockImplementation(() => undefined);
		document.body.innerHTML = withPlaceholder(host('board1', 'board', 'k1', { label: 'one' }),
			'<p>Loading</p>');

		runtime.register('board', {
			mount: () => {
				throw new Error('cannot mount');
			}
		});

		expect(rootOf('board1').childNodes).toHaveLength(0);
		error.mockRestore();
	});

	it('keeps the placeholder of an island whose module has not registered', () => {
		document.body.innerHTML = withPlaceholder(host('board1', 'board', 'k1', { label: 'one' }),
			'<p>Loading</p>');

		runtime.register('other', recorder.module());

		expect(rootOf('board1').textContent).toBe('Loading');
	});

	it('keeps an island alive when Wicket re-renders it, and passes the new props', () => {
		runtime.register('board', recorder.module());
		const { root } = recorder.mounts[0];
		ignore(recorder.context.call('probe', {}));

		respond(requests[0], component('panel',
			`<div id="panel">${host('board1', 'board', 'k1', { label: 'two' }, './call?v2')}</div>`));

		expect(recorder.mounts).toHaveLength(1);
		expect(recorder.unmounts).toBe(0);
		expect(recorder.updates).toEqual([{ label: 'two' }]);
		expect(recorder.context.props).toEqual({ label: 'two' });
		expect(root.isConnected).toBe(true);
		expect(document.getElementById('board1')?.querySelector('[data-wicket-island-root]')).toBe(root);
		expect(root.textContent).toBe('two');

		ignore(recorder.context.call('probe', {}));
		expect(requests[1].attributes.u).toBe('./call?v2');
	});

	it('refreshes the form and the focus of an island whose update fails', () => {
		const error = vi.spyOn(console, 'error').mockImplementation(() => undefined);
		const formState = { required: true, enabled: true, label: 'Point', errors: [] };
		document.body.innerHTML =
			`<div id="panel">${formHost('point1', 'board', 'k5', { x: 1 }, formState)}</div>`;
		let context!: IslandContext<Props>;
		runtime.register('board', {
			mount: (root, islandContext) => {
				context = islandContext as IslandContext<Props>;
				root.innerHTML = '<input id="field">';
				return {
					update: () => {
						throw new Error('cannot update');
					},
					unmount: () => undefined
				};
			}
		});
		document.querySelector<HTMLInputElement>('#field')!.focus();
		ignore(context.call('probe', {}));

		respond(requests[0], component('panel',
			`<div id="panel">${formHost('point1', 'board', 'k5', { x: 2 }, formState)}</div>`));

		expect(error).toHaveBeenCalledWith(
			"Wicket Islands: updating island point1 of type 'board' failed", expect.any(Error));
		expect(context.form!.getValue()).toEqual({ x: 2 });
		expect(document.activeElement?.id).toBe('field');
		error.mockRestore();
	});

	describe('view state', () => {
		let context: IslandContext<Props>;

		function rerender(): void {
			ignore(context.call('probe', {}));
			respond(requests[0], component('panel',
				`<div id="panel">${host('board1', 'board', 'k1', { label: 'two' })}</div>`));
		}

		beforeEach(() => {
			document.body.insertAdjacentHTML('beforeend', '<input id="outside">');
			runtime.register('board', {
				mount: (root, islandContext) => {
					context = islandContext as IslandContext<Props>;
					root.innerHTML = '<input id="field" value="hello world"><div id="list"></div>';
					return { update: () => undefined, unmount: () => undefined };
				}
			});
		});

		it('keeps the focus and the text selection of a re-rendered island', () => {
			const field = document.querySelector<HTMLInputElement>('#field')!;
			field.focus();
			field.setSelectionRange(2, 7, 'backward');

			rerender();

			expect(document.activeElement).toBe(field);
			expect([field.selectionStart, field.selectionEnd, field.selectionDirection])
				.toEqual([2, 7, 'backward']);
		});

		it('keeps the scroll offsets inside a re-rendered island', () => {
			const list = document.querySelector<HTMLElement>('#list')!;
			let top = 0;
			Object.defineProperty(list, 'scrollTop', {
				get: () => top,
				set: value => { top = value; }
			});
			list.scrollTop = 60;
			// the browser resets the offset while the element is out of the document
			wicket().Event.subscribe('/dom/node/removing', () => { top = 0; });

			rerender();

			expect(list.scrollTop).toBe(60);
		});

		it('leaves the focus where Wicket put it during the update', () => {
			document.querySelector<HTMLInputElement>('#field')!.focus();
			const outside = document.querySelector<HTMLInputElement>('#outside')!;
			wicket().Event.subscribe('/dom/node/removing', () => outside.focus());

			rerender();

			expect(document.activeElement).toBe(outside);
		});
	});

	it('remounts when Wicket renders a new island in its place', () => {
		runtime.register('board', recorder.module());
		ignore(recorder.context.call('probe', {}));

		respond(requests[0], component('panel',
			`<div id="panel">${host('board2', 'board', 'k2', { label: 'new' })}</div>`));

		expect(recorder.mounts).toHaveLength(2);
		expect(recorder.unmounts).toBe(1);
		expect(recorder.mounts[0].context.signal.aborted).toBe(true);
		expect(recorder.context.props).toEqual({ label: 'new' });
	});

	it('unmounts an island Wicket removed, after the call', () => {
		runtime.register('board', recorder.module());
		ignore(recorder.context.call('probe', {}));

		respond(requests[0], component('panel', '<div id="panel"></div>'));

		expect(recorder.unmounts).toBe(1);
	});

	it('unmounts an island a pushed response removed', () => {
		runtime.register('board', recorder.module());

		wicket().Ajax.process('<?xml version="1.0" encoding="UTF-8"?><ajax-response>' +
			component('panel', '<div id="panel"></div>') + '</ajax-response>');

		expect(recorder.unmounts).toBe(1);
	});

	it('aborts the signal of a removed island before its call settles', async () => {
		runtime.register('board', recorder.module());
		const { context } = recorder.mounts[0];
		const result = context.call('probe', {}).then(() => context.signal.aborted);

		respond(requests[0], component('panel', '<div id="panel"></div>') +
			data({ call: '1', ok: true, value: null }));

		await expect(result).resolves.toBe(true);
	});

	it('rejects calls of an unmounted island without sending them', async () => {
		runtime.register('board', recorder.module());
		const { context } = recorder.mounts[0];
		ignore(context.call('probe', {}));
		respond(requests[0], component('panel', '<div id="panel"></div>'));

		await expect(context.call('probe', {})).rejects.toMatchObject({ kind: 'error' });
		expect(requests).toHaveLength(1);
	});

	it('mounts an island added later, once its module is registered', () => {
		runtime.register('board', recorder.module());
		const charts = new Recorder();
		ignore(recorder.context.call('probe', {}));

		respond(requests[0], component('label', `<span id="label">${host('chart1', 'chart', 'k9', { label: 'c' })}</span>`));
		expect(charts.mounts).toHaveLength(0);

		runtime.register('chart', charts.module());
		expect(charts.mounts).toHaveLength(1);
	});

	it('shares client stores between the islands of a page, beyond their lifetime', () => {
		document.body.innerHTML += host('board2', 'board', 'k2', { label: 'two' });
		runtime.register('board', recorder.module());
		const [first, second] = recorder.mounts.map(mount => mount.context);
		const seen: unknown[] = [];
		second.store<string>('hover').subscribe(() => seen.push(second.store('hover').get()));

		first.store<string>('hover').set('cell');
		first.store<string>('hover').set('cell');

		expect(second.store('hover').get()).toBe('cell');
		expect(seen).toEqual(['cell']);

		ignore(first.call('probe', {}));
		respond(requests[0], component('panel', '<div id="panel"></div>'));
		expect(recorder.unmounts).toBe(1);
		expect(runtime.stores.get('hover').get()).toBe('cell');
	});

	it('binds the value and state of a form island to its hidden input', () => {
		document.body.innerHTML = `<form id="form"><div id="panel">${formHost('point1', 'board', 'k5',
			{ x: 1 }, { required: true, enabled: true, label: 'Point', errors: [] })}</div></form>`;
		runtime.register('board', recorder.module());
		const form = recorder.context.form!;
		const events: string[] = [];
		document.getElementById('form')!.addEventListener('change', () => events.push('change'));
		document.getElementById('form')!.addEventListener('input', () => events.push('input'));

		expect(form.getValue()).toEqual({ x: 1 });
		expect(form.getState().label).toBe('Point');

		form.setValue({ x: 2 });

		expect(document.querySelector<HTMLInputElement>('input[data-wicket-island-value]')!.value)
			.toBe('{"x":2}');
		expect(form.getValue()).toEqual({ x: 2 });
		expect(events).toEqual(['input', 'change']);
	});

	it('reads the value and state of a re-rendered form island from its new host', () => {
		document.body.innerHTML = `<div id="panel">${formHost('point1', 'board', 'k5',
			{ x: 1 }, { required: true, enabled: true, label: 'Point', errors: [] })}</div>`;
		runtime.register('board', recorder.module());
		const form = recorder.context.form!;
		let notified = 0;
		form.subscribe(() => notified++);
		ignore(recorder.context.call('probe', {}));

		respond(requests[0], component('panel', `<div id="panel">${formHost('point1', 'board', 'k5',
			{ x: 9 }, { required: true, enabled: true, label: 'Point', errors: ['Too far'] })}</div>`));

		expect(recorder.mounts).toHaveLength(1);
		expect(form.getValue()).toEqual({ x: 9 });
		expect(form.getState().errors).toEqual(['Too far']);
		expect(notified).toBe(1);
	});

	it('gives islands that are no form components no form binding', () => {
		runtime.register('board', recorder.module());

		expect(recorder.context.form).toBeUndefined();
	});

	describe('page-less calls', () => {
		let fetched: { url: string; init: RequestInit }[];

		function answer(status: number, body: unknown) {
			fetched = [];
			vi.stubGlobal('fetch', (url: string, init: RequestInit) => {
				fetched.push({ url, init });
				return Promise.resolve(new Response(JSON.stringify(body), { status }));
			});
		}

		beforeEach(() => {
			document.body.innerHTML = `<div id="panel">${host('board1', 'board', 'k1', { label: 'one' },
				'./call?board1', {
					scores: { url: './wicket-islands-call/scores' },
					members: { url: './wicket-islands-call/members', handle: 'h-1' }
				})}</div>`;
			runtime.register('board', recorder.module());
		});

		afterEach(() => {
			vi.unstubAllGlobals();
		});

		it('posts the payload as JSON with the islands header, outside Wicket Ajax', async () => {
			answer(200, { ok: true, value: [1, 2], invalidate: [] });

			await expect(recorder.context.call('scores', { size: 'SMALL' })).resolves.toEqual([1, 2]);

			expect(requests).toHaveLength(0);
			expect(fetched[0].url).toBe('./wicket-islands-call/scores');
			expect(fetched[0].init.method).toBe('POST');
			expect(fetched[0].init.body).toBe('{"size":"SMALL"}');
			expect((fetched[0].init.headers as Record<string, string>)['X-Wicket-Islands']).toBe('1');
			expect(fetched[0].init.headers).not.toHaveProperty('X-Wicket-Islands-Handle');
		});

		it('sends the handle the island was rendered with', async () => {
			answer(200, { ok: true, value: [], invalidate: [] });

			await recorder.context.call('members', { prefix: 'a' });

			expect(fetched[0].url).toBe('./wicket-islands-call/members');
			expect((fetched[0].init.headers as Record<string, string>)['X-Wicket-Islands-Handle'])
				.toBe('h-1');
		});

		it('rejects a call whose handle the server no longer knows as expired', async () => {
			answer(200, { ok: false, error: { kind: 'expired', messages: ['gone'] }, invalidate: [] });

			await expect(recorder.context.call('members')).rejects.toMatchObject({ kind: 'expired' });
		});

		it('rejects a failed page-less call', async () => {
			answer(200, { ok: false, error: { kind: 'invalid', messages: ['no'] }, invalidate: [] });

			await expect(recorder.context.call('scores')).rejects.toMatchObject({
				kind: 'invalid', messages: ['no']
			});
		});

		it('rejects a refused page-less call as forbidden', async () => {
			answer(403, {});

			await expect(recorder.context.call('scores')).rejects.toMatchObject({ kind: 'forbidden' });
		});

		it('shares the cache of a page-less call among islands with the same handle or endpoint', () => {
			expect(recorder.context.queryKey('scores', { size: 'SMALL' })).toEqual(
				['scores', 'endpoint:./wicket-islands-call/scores', { size: 'SMALL' }]);
			expect(recorder.context.queryKey('members')).toEqual(['members', 'handle:h-1']);
		});

		it('sends a call named after a member of Object.prototype as a page-bound call', () => {
			ignore(recorder.context.call('toString'));

			expect(requests).toHaveLength(1);
			expect(recorder.context.queryKey('toString')).toEqual(['toString', 'island:k1']);
		});

		it('aborts a pending page-less call when the island is unmounted', async () => {
			let aborted: AbortSignal | undefined;
			vi.stubGlobal('fetch', (_url: string, init: RequestInit) => {
				aborted = init.signal!;
				return new Promise((_resolve, reject) => init.signal!.addEventListener('abort',
					() => reject(new DOMException('aborted', 'AbortError'))));
			});
			const result = recorder.context.call('scores');
			document.body.innerHTML = '';
			ignore(recorder.context.call('probe', {}));

			respond(requests[0], data({ invalidate: [] }));

			expect(aborted?.aborted).toBe(true);
			await expect(result).rejects.toMatchObject({ kind: 'error',
				messages: ['The island is no longer mounted.'] });
		});

		it('applies the invalidations of a page-less answer', async () => {
			answer(200, { ok: true, value: null, invalidate: ['scores'] });
			const invalidated: string[][] = [];
			runtime.onInvalidate(keys => invalidated.push([...keys]));

			await recorder.context.call('scores');

			expect(invalidated).toEqual([['scores']]);
		});
	});

	it('tells the islands which names the server marks as stale', () => {
		runtime.register('board', recorder.module());
		const invalidated: string[][] = [];
		const stop = recorder.context.onInvalidate(names => invalidated.push([...names]));
		ignore(recorder.context.call('probe', {}));
		ignore(recorder.context.call('probe', {}));

		respond(requests[0], data({ invalidate: ['scores'] }));
		stop();
		respond(requests[1], data({ invalidate: ['other'] }));

		expect(invalidated).toEqual([['scores']]);
	});

	it('hands every island of the page the same invalidation subscription', () => {
		document.body.innerHTML = host('board1', 'board', 'k1', { label: 'one' }) +
			host('board2', 'board', 'k2', { label: 'two' });
		runtime.register('board', recorder.module());

		expect(recorder.mounts).toHaveLength(2);
		expect(recorder.mounts[0].context.onInvalidate).toBe(recorder.mounts[1].context.onInvalidate);
	});

	it('keeps the cache of a page-bound call to the island', () => {
		runtime.register('board', recorder.module());

		expect(recorder.context.queryKey('scores', { size: 'SMALL' })).toEqual(
			['scores', 'island:k1', { size: 'SMALL' }]);
		expect(recorder.context.queryKey('scores')).toEqual(['scores', 'island:k1']);
	});

	it('mounts the other islands when one host is broken', () => {
		const error = vi.spyOn(console, 'error').mockImplementation(() => undefined);
		document.body.innerHTML = '<div id="broken" data-wicket-island="board" data-wicket-island-key="k0" ' +
			`data-wicket-island-protocol="${PROTOCOL}">` +
			'<script type="application/json" data-wicket-island-state>{"props":</script>' +
			'<div data-wicket-island-root></div></div>' + host('board1', 'board', 'k1', { label: 'one' });

		runtime.register('board', recorder.module());

		expect(recorder.mounts.map(mount => mount.context.key)).toEqual(['k1']);
		expect(error).toHaveBeenCalledWith('Wicket Islands: cannot mount island host broken',
			expect.anything());
		error.mockRestore();
	});

	it('refuses an island the server rendered for another protocol, and says so once', () => {
		const error = vi.spyOn(console, 'error').mockImplementation(() => undefined);
		document.body.innerHTML = host('board1', 'board', 'k1', { label: 'one' })
			.replace(`data-wicket-island-protocol="${PROTOCOL}"`, `data-wicket-island-protocol="${PROTOCOL + 1}"`) +
			host('board2', 'board', 'k2', { label: 'two' });

		runtime.register('board', recorder.module());
		runtime.register('other', recorder.module());

		expect(recorder.mounts.map(mount => mount.context.key)).toEqual(['k2']);
		expect(error).toHaveBeenCalledTimes(1);
		expect(error.mock.calls[0][0]).toContain(`rendered it for protocol ${PROTOCOL + 1}`);
		error.mockRestore();
	});

	it('refuses an island rendered without a protocol', () => {
		const error = vi.spyOn(console, 'error').mockImplementation(() => undefined);
		document.body.innerHTML = host('board1', 'board', 'k1', { label: 'one' })
			.replace(` data-wicket-island-protocol="${PROTOCOL}"`, '');

		runtime.register('board', recorder.module());

		expect(recorder.mounts).toHaveLength(0);
		expect(error.mock.calls[0][0]).toContain('rendered it for protocol none');
		error.mockRestore();
	});

	it('does not keep an island whose module failed to mount', () => {
		const error = vi.spyOn(console, 'error').mockImplementation(() => undefined);
		document.body.innerHTML = host('board1', 'board', 'k1', { label: 'one' }) +
			host('board2', 'board', 'k2', { label: 'two' });
		let failures = 1;
		const module = recorder.module();
		runtime.register('board', {
			mount: (root, context: IslandContext<Props>) => {
				if (failures-- > 0) {
					throw new Error('cannot mount');
				}
				return module.mount(root, context);
			}
		} as IslandModule<unknown>);

		expect(recorder.mounts.map(mount => mount.context.key)).toEqual(['k2']);
		runtime.register('board', recorder.module());
		expect(recorder.mounts.map(mount => mount.context.key)).toEqual(['k2', 'k1']);
		error.mockRestore();
	});

	it('applies the form state the server sends without touching the value', () => {
		document.body.innerHTML = `<div id="panel">${formHost('point1', 'board', 'k5',
			{ x: 1 }, { required: true, enabled: true, label: 'Point', errors: [] })}</div>`;
		runtime.register('board', recorder.module());
		const form = recorder.context.form!;
		form.setValue({ x: 2 });
		let notified = 0;
		form.subscribe(() => notified++);
		ignore(recorder.context.call('probe', {}));

		respond(requests[0], data({ form: { key: 'k5',
			state: { required: true, enabled: true, label: 'Point', errors: ['Too far'] } } }));

		expect(form.getState().errors).toEqual(['Too far']);
		expect(form.getValue()).toEqual({ x: 2 });
		expect(notified).toBe(1);
	});

	it('tells listeners which query keys were invalidated', () => {
		runtime.register('board', recorder.module());
		const invalidated: string[][] = [];
		runtime.onInvalidate(keys => invalidated.push([...keys]));
		ignore(recorder.context.call('probe', {}));

		respond(requests[0], data({ call: '1', ok: true, value: null, invalidate: ['scores'] }));

		expect(invalidated).toEqual([['scores']]);
	});
});

describe('builds', () => {
	const build = 'http://localhost:3000/app/wicket-islands-build/angular/';
	let runtime: IslandRuntime;
	let error: ReturnType<typeof vi.spyOn>;
	let warn: ReturnType<typeof vi.spyOn>;

	/**
	 * The markup of an island routed to a build, with the build's global styles when it brings
	 * them.
	 */
	function builtHost(id: string, type: string, url: string, globalStyles = false): string {
		return host(id, type, `k-${id}`, { label: id }).replace('data-wicket-island-protocol',
			`data-wicket-island-build="${url}" ` +
			(globalStyles ? 'data-wicket-island-global-styles="" ' : '') +
			'data-wicket-island-protocol');
	}

	function development(on: boolean): void {
		document.head.innerHTML = '<meta name="wicket-islands-page" content="' +
			`{&quot;development&quot;:${on}}">`;
	}

	beforeEach(() => {
		setUpWicket();
		runtime = new IslandRuntime();
		error = vi.spyOn(console, 'error').mockImplementation(() => undefined);
		warn = vi.spyOn(console, 'warn').mockImplementation(() => undefined);
	});

	afterEach(() => {
		error.mockRestore();
		warn.mockRestore();
		document.head.innerHTML = '';
		document.body.innerHTML = '';
	});

	it('reports an island of a complete build whose type the build never registered', () => {
		document.body.innerHTML = builtHost('list1', 'screen-list', `${build}islands-3fa9.js`) +
			builtHost('typo1', 'screen-lsit', `${build}islands-3fa9.js`);
		runtime.register('screen-list', new Recorder().module());

		runtime.completeBuild(`${build}main-7d1e.js`);

		expect(error).toHaveBeenCalledTimes(1);
		expect(String(error.mock.calls[0][0])).toContain("island typo1 has type 'screen-lsit'");
	});

	it('compares builds by directory, without a session id or a query', () => {
		document.body.innerHTML = builtHost('typo1', 'screen-lsit',
			'/app/wicket-islands-build/angular/islands-3fa9.js;jsessionid=abc?v=2');

		runtime.completeBuild(`${build}main-7d1e.js?t=1`);

		expect(error).toHaveBeenCalledTimes(1);
	});

	it('leaves islands of other builds alone', () => {
		document.body.innerHTML = builtHost('other1', 'chart',
			'http://localhost:3000/app/wicket-islands-build/react/entry.js') +
			host('own1', 'board', 'k1', { label: 'own' });

		runtime.completeBuild(`${build}main-7d1e.js`);

		expect(error).not.toHaveBeenCalled();
	});

	it('reports nothing before the build is complete', () => {
		document.body.innerHTML = builtHost('typo1', 'screen-lsit', `${build}islands-3fa9.js`);

		runtime.register('screen-list', new Recorder().module());

		expect(error).not.toHaveBeenCalled();
	});

	it('reports an island added later, once', () => {
		runtime.completeBuild(`${build}main-7d1e.js`);
		document.body.innerHTML = '<div id="panel"></div>';
		const panel = document.getElementById('panel')!;

		panel.innerHTML = builtHost('typo1', 'screen-lsit', `${build}islands-3fa9.js`);
		wicket().Event.publish('/dom/node/added', panel);
		wicket().Event.publish('/dom/node/added', panel);

		expect(error).toHaveBeenCalledTimes(1);
	});

	it('warns in development when an island opts out of global styles another one brings', () => {
		development(true);
		document.body.innerHTML = builtHost('screen1', 'screen', `${build}islands-3fa9.js`, true) +
			builtHost('field1', 'field', `${build}islands-3fa9.js`) +
			builtHost('field2', 'field', `${build}islands-3fa9.js`);

		runtime.register('screen', new Recorder().module());
		runtime.register('field', new Recorder().module());

		expect(warn).toHaveBeenCalledTimes(1);
		expect(String(warn.mock.calls[0][0])).toContain(
			'island field1 does not want the global styles of its build, but island screen1');
	});

	it('does not warn about global styles outside development', () => {
		development(false);
		document.body.innerHTML = builtHost('screen1', 'screen', `${build}islands-3fa9.js`, true) +
			builtHost('field1', 'field', `${build}islands-3fa9.js`);

		runtime.register('screen', new Recorder().module());

		expect(warn).not.toHaveBeenCalled();
	});

	it('does not warn about the islands of another build', () => {
		development(true);
		document.body.innerHTML = builtHost('screen1', 'screen', `${build}islands-3fa9.js`, true) +
			builtHost('chart1', 'chart',
				'http://localhost:3000/app/wicket-islands-build/react/a.js') +
			host('own1', 'board', 'k1', { label: 'own' });

		runtime.register('screen', new Recorder().module());

		expect(warn).not.toHaveBeenCalled();
	});
});

describe('mountWhenReady', () => {
	let runtime: IslandRuntime;
	let created: { root: HTMLElement; props: Props }[];
	let updates: Props[];
	let unmounts: number;

	function create(root: HTMLElement, props: Props): IslandInstance<Props> {
		root.append(`created ${props.label}`);
		created.push({ root, props });
		return {
			update: next => updates.push(next),
			unmount: () => unmounts++
		};
	}

	function module(prepare: () => boolean | Promise<boolean>): IslandModule<Props> {
		return {
			mount: (root, context) => mountWhenReady(root, context, {
				prepare,
				create: (_, props) => create(root, props)
			})
		};
	}

	beforeEach(() => {
		setUpWicket();
		runtime = new IslandRuntime();
		created = [];
		updates = [];
		unmounts = 0;
		document.body.innerHTML = '<div id="panel">' + withPlaceholder(
			host('board1', 'board', 'k1', { label: 'one' }), '<p>Loading</p>') + '</div>';
	});

	it('creates the island at once when nothing has to wait, in place of the placeholder', () => {
		runtime.register('board', module(() => true));

		expect(created).toHaveLength(1);
		expect(rootOf('board1').textContent).toBe('created one');
	});

	it('keeps the placeholder while the island waits, then replaces it', async () => {
		const ready = deferred<boolean>();
		runtime.register('board', module(() => ready.promise));

		expect(rootOf('board1').textContent).toBe('Loading');
		ready.resolve(true);
		await settle();

		expect(rootOf('board1').textContent).toBe('created one');
	});

	it('creates the island with the latest props it received while waiting', async () => {
		const ready = deferred<boolean>();
		const root = document.createElement('div');
		const context = { props: { label: 'one' }, type: 'board' } as IslandContext<Props>;
		const instance = mountWhenReady(root, context, {
			prepare: () => ready.promise,
			create: (_, props) => create(root, props)
		});

		instance.update({ label: 'two' });
		instance.update({ label: 'three' });
		ready.resolve(true);
		await settle();

		expect(created.map(island => island.props)).toEqual([{ label: 'three' }]);
		expect(updates).toEqual([]);
		instance.update({ label: 'four' });
		expect(updates).toEqual([{ label: 'four' }]);
	});

	it('never creates an island unmounted while it waits', async () => {
		const ready = deferred<boolean>();
		const root = document.createElement('div');
		const instance = mountWhenReady(root, { props: { label: 'one' } } as IslandContext<Props>, {
			prepare: () => ready.promise,
			create: (_, props) => create(root, props)
		});

		instance.unmount();
		ready.resolve(true);
		await settle();

		expect(created).toEqual([]);
		expect(unmounts).toBe(0);
	});

	it('discards what was prepared for an island unmounted while it waited', async () => {
		const ready = deferred<string | false>();
		const root = document.createElement('div');
		const discarded: string[] = [];
		const instance = mountWhenReady(root, { props: { label: 'one' } } as IslandContext<Props>, {
			prepare: () => ready.promise,
			create: (_, props) => create(root, props),
			discard: prepared => discarded.push(prepared)
		});

		instance.unmount();
		ready.resolve('injector');
		await settle();

		expect(discarded).toEqual(['injector']);
		expect(created).toEqual([]);
	});

	it('leaves the island empty when it is not to be shown', async () => {
		runtime.register('board', module(() => Promise.resolve(false)));
		await settle();

		expect(created).toEqual([]);
		expect(rootOf('board1').childNodes).toHaveLength(0);
	});

	it('empties the root and says why when the preparation fails', async () => {
		const error = vi.spyOn(console, 'error').mockImplementation(() => undefined);
		runtime.register('board', module(() => Promise.reject(new Error('no chunk'))));
		await settle();

		expect(rootOf('board1').childNodes).toHaveLength(0);
		expect(error.mock.calls[0][0]).toBe("Wicket Islands: cannot mount island board1 of type 'board'");
		error.mockRestore();
	});

	it('empties the root and says why when a waiting island fails to be created', async () => {
		const error = vi.spyOn(console, 'error').mockImplementation(() => undefined);
		runtime.register('board', {
			mount: (root, context) => mountWhenReady(root, context, {
				prepare: () => Promise.resolve(true),
				create: () => {
					root.append('half');
					throw new Error('cannot create');
				}
			})
		});
		await settle();

		expect(rootOf('board1').childNodes).toHaveLength(0);
		expect(error).toHaveBeenCalledTimes(1);
		error.mockRestore();
	});

	it('creates an island re-rendered while it waits in the root it holds, not in a new placeholder', async () => {
		const ready = deferred<boolean>();
		const contexts: IslandContext<Props>[] = [];
		runtime.register('board', {
			mount: (root, context: IslandContext<Props>) => {
				contexts.push(context);
				return mountWhenReady(root, context, {
					prepare: () => ready.promise,
					create: (_, props) => create(root, props)
				});
			}
		} as IslandModule<unknown>);
		const root = rootOf('board1');

		ignore(contexts[0].call('probe', {}));
		respond(requests[0], component('panel', '<div id="panel">' + withPlaceholder(
			host('board1', 'board', 'k1', { label: 'two' }), '<p>Loading again</p>') + '</div>'));
		ready.resolve(true);
		await settle();

		expect(rootOf('board1')).toBe(root);
		expect(root.textContent).toBe('created two');
		expect(created).toHaveLength(1);
	});
});

describe('pageProperties', () => {
	afterEach(() => {
		document.head.innerHTML = '';
	});

	it('reads the properties Wicket renders for the page', () => {
		document.head.innerHTML = '<meta name="wicket-islands-page" content="' +
			'{&quot;contextPath&quot;:&quot;/shop&quot;,&quot;locale&quot;:&quot;nl-NL&quot;,' +
			'&quot;development&quot;:true,&quot;api&quot;:&quot;/shop/api&quot;}">';

		expect(pageProperties()).toEqual({ contextPath: '/shop', locale: 'nl-NL', development: true,
			api: '/shop/api' });
		expect(pageLocale()).toBe('nl-NL');
	});

	it('is empty when the page has none', () => {
		expect(pageProperties()).toEqual({});
		expect(pageLocale()).toBeUndefined();
	});
});

describe('the runtime of the page', () => {
	const runtimes = '__wicketIslandsRuntimes';

	afterEach(() => {
		delete (globalThis as Record<string, unknown>)[runtimes];
		document.body.innerHTML = '';
	});

	it('is shared by the copies of the runtime speaking the same protocol', () => {
		setUpWicket();
		const other = new IslandRuntime();
		(globalThis as Record<string, unknown>)[runtimes] = { [PROTOCOL + 1]: other };
		document.body.innerHTML = host('board1', 'board', 'k1', { label: 'one' });
		const recorder = new Recorder();

		registerIsland('board', recorder.module());

		const shared = (globalThis as Record<string, unknown>)[runtimes] as Record<number, IslandRuntime>;
		expect(shared[PROTOCOL]).toBeInstanceOf(IslandRuntime);
		expect(shared[PROTOCOL + 1]).toBe(other);
		expect(recorder.mounts).toHaveLength(1);
	});
});

describe('cspNonce', () => {
	afterEach(() => {
		document.head.innerHTML = '';
	});

	it('reads the nonce Wicket renders for the page', () => {
		document.head.innerHTML = '<meta property="csp-nonce" nonce="n0nce">';

		expect(cspNonce()).toBe('n0nce');
	});

	it('is undefined when the page has no nonce', () => {
		expect(cspNonce()).toBeUndefined();
	});
});

describe('IslandCallError', () => {
	it('recognises the errors of another copy of the package', async () => {
		vi.resetModules();
		const other = await import('../src/types.mts');
		expect(other.IslandCallError).not.toBe(IslandCallError);

		expect(new other.IslandCallError('network', [])).toBeInstanceOf(IslandCallError);
		expect(new IslandCallError('network', [])).toBeInstanceOf(other.IslandCallError);
	});

	it('recognises no other errors', () => {
		expect(new Error('network')).not.toBeInstanceOf(IslandCallError);
		expect(Object.assign(new Error(), { name: 'IslandCallError' }))
			.not.toBeInstanceOf(IslandCallError);
		expect(null).not.toBeInstanceOf(IslandCallError);
	});
});
