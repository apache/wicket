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

import { ApplicationRef, Component, inject, Injectable, input, LOCALE_ID, output,
	provideZoneChangeDetection, signal, type OnDestroy } from '@angular/core';
import { IslandCallError } from '@apache-wicket/islands';
import { createTestContext } from '@apache-wicket/islands/testing';
import { injectIsland, island, provideIslandCallErrorHandler,
	type IslandCallErrorHandler } from '@apache-wicket/islands-angular';
import { defineIsland, defineIslandApplication, registerIslands,
	type IslandApplication } from '@apache-wicket/islands-angular/register';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { component, host, requests, respond, setUpWicket } from '../../runtime/test/wicket-fixture';

@Injectable({ providedIn: 'root' })
class Counter {
	count = 0;
}

@Component({ template: '{{ locale }}', styles: ':host { color: red; }' })
class Greeting {
	readonly locale = inject(LOCALE_ID);
	readonly appRef = inject(ApplicationRef);
	readonly counter = inject(Counter);
}

@Component({ template: '{{ label }}' })
class Label {
	readonly label = 'label';
}

function deferred(): { promise: Promise<void>; resolve(): void; reject(error: unknown): void } {
	let resolve!: () => void;
	let reject!: (error: unknown) => void;
	const promise = new Promise<void>((res, rej) => {
		resolve = res;
		reject = rej;
	});
	return { promise, resolve, reject };
}

/**
 * A host with its root in the document, and a fake context for it.
 */
function islandRoot(id: string, props: unknown = {}) {
	const element = document.createElement('div');
	element.id = id;
	const root = document.createElement('div');
	root.setAttribute('data-wicket-island-root', '');
	root.innerHTML = '<p>Loading</p>';
	element.append(root);
	document.body.append(element);
	return { root, test: createTestContext({ props, type: id }) };
}

afterEach(() => {
	document.head.innerHTML = '';
	document.body.innerHTML = '';
});

describe('the application', () => {
	it('is started once for the islands of a build, at the first island', async () => {
		const beforeStart = vi.fn();
		const application = defineIslandApplication({ beforeStart, islands: {} });
		const module = defineIsland(Greeting, application);
		expect(beforeStart).not.toHaveBeenCalled();

		const first = islandRoot('first');
		const second = islandRoot('second');
		module.mount(first.root, first.test.context);
		module.mount(second.root, second.test.context);
		await vi.waitFor(() => expect(second.root.textContent).toBe('en-US'));

		expect(beforeStart).toHaveBeenCalledTimes(1);
		expect(beforeStart).toHaveBeenCalledWith({ locale: 'en-US' });
	});

	it('takes the locale and the nonce from the page', async () => {
		document.head.innerHTML = '<meta property="csp-nonce" nonce="n0nce">'
			+ '<meta name="wicket-islands-page" content="{&quot;locale&quot;:&quot;nl-NL&quot;}">';
		const island = islandRoot('greeting');

		defineIsland(Greeting, { islands: {} }).mount(island.root, island.test.context);
		await vi.waitFor(() => expect(island.root.textContent).toBe('nl-NL'));

		const styles = [...document.querySelectorAll('style')].filter(style =>
			style.textContent?.includes('color: red'));
		expect(styles.length).toBeGreaterThan(0);
		expect(styles.every(style => style.nonce === 'n0nce')).toBe(true);
	});

	it('creates an island with the props it got last, and none unmounted while waiting',
		async () => {
			const ready = deferred();
			const application: IslandApplication = {
				beforeStart: () => ready.promise,
				islands: {}
			};
			const module = defineIsland<{ label: string }>(Label, application);
			const shown = islandRoot('shown');
			const gone = islandRoot('gone');
			const created = vi.spyOn(console, 'warn').mockImplementation(() => undefined);

			const instance = module.mount(shown.root, shown.test.context as never);
			module.mount(gone.root, gone.test.context as never).unmount();
			instance.update({ label: 'latest' });
			expect(shown.root.textContent).toBe('Loading');
			ready.resolve();

			await vi.waitFor(() => expect(shown.root.textContent).toBe('label'));
			expect(gone.root.textContent).toBe('Loading');
			created.mockRestore();
		});

	it('leaves its islands empty, and says why, when it fails to start', async () => {
		const error = vi.spyOn(console, 'error').mockImplementation(() => undefined);
		const beforeStart = vi.fn(() => Promise.reject(new Error('no translations')));
		const application: IslandApplication = { beforeStart, islands: {} };
		const first = islandRoot('first');
		const second = islandRoot('second');

		defineIsland(Label, application).mount(first.root, first.test.context);
		defineIsland(Label, application).mount(second.root, second.test.context);
		await vi.waitFor(() => expect(error).toHaveBeenCalledTimes(2));

		expect(beforeStart).toHaveBeenCalledTimes(1);
		expect(first.root.childNodes).toHaveLength(0);
		expect(error.mock.calls[0][0])
			.toBe("Wicket Islands: cannot mount island first of type 'first'");
		error.mockRestore();
	});
});

describe('canMount', () => {
	@Injectable()
	class Session implements OnDestroy {
		destroyed = false;

		ngOnDestroy(): void {
			this.destroyed = true;
		}
	}

	@Component({ template: '{{ label() }}' })
	class Named {
		readonly label = input('');
	}

	it('shows the props of the last update once it allows the island', async () => {
		const allowed = deferred();
		const application: IslandApplication = {
			canMount: () => allowed.promise.then(() => true),
			islands: {}
		};
		const named = islandRoot('named', { label: 'first' });

		const instance = defineIsland(Named, application).mount(named.root, named.test.context);
		await new Promise(resolve => setTimeout(resolve));
		named.test.setProps({ label: 'second' });
		instance.update({ label: 'second' });
		expect(named.root.textContent).toBe('Loading');
		allowed.resolve();

		await vi.waitFor(() => expect(named.root.textContent).toBe('second'));
	});

	it('never creates an island unmounted during the check, and destroys its injector',
		async () => {
		const allowed = deferred();
		const sessions: Session[] = [];
		const load = vi.fn(() => Promise.resolve(Named));
		const application: IslandApplication = {
			islandProviders: [Session],
			canMount: () => {
				sessions.push(inject(Session));
				return allowed.promise.then(() => true);
			},
			islands: {}
		};
		const named = islandRoot('named', { label: 'first' });

		const instance = defineIsland(island(load), application).mount(named.root,
			named.test.context);
		await vi.waitFor(() => expect(sessions).toHaveLength(1));
		instance.unmount();
		allowed.resolve();
		await new Promise(resolve => setTimeout(resolve, 10));

		expect(sessions[0].destroyed).toBe(true);
		expect(named.root.textContent).toBe('Loading');
	});
});

describe('the error handler of the application', () => {
	it('gets the rejections of forwarded calls', async () => {
		const handler = vi.fn<IslandCallErrorHandler>();
		const rejection = new IslandCallError('forbidden', ['No.']);

		@Component({ template: '<button (click)="vote.emit(1)">Vote</button>' })
		class Voter {
			readonly vote = output<number>();
		}

		const voter = islandRoot('voter');
		voter.test.respond('vote', () => {
			throw rejection;
		});
		defineIsland(Voter, {
			providers: [provideIslandCallErrorHandler(handler)],
			islands: {}
		}).mount(voter.root, voter.test.context);
		await vi.waitFor(() => expect(voter.root.querySelector('button')).not.toBeNull());

		voter.root.querySelector('button')!.click();

		await vi.waitFor(() => expect(handler).toHaveBeenCalledWith(rejection, 'vote', 1));
	});

	it('hands the rejections to the ErrorHandler of Angular by default', async () => {
		const error = vi.spyOn(console, 'error').mockImplementation(() => undefined);
		const rejection = new IslandCallError('forbidden', ['No.']);

		@Component({ template: '<button (click)="vote.emit(1)">Vote</button>' })
		class Voter {
			readonly vote = output<number>();
		}

		const voter = islandRoot('voter');
		voter.test.respond('vote', () => {
			throw rejection;
		});
		defineIsland(Voter, { islands: {} }).mount(voter.root, voter.test.context);
		await vi.waitFor(() => expect(voter.root.querySelector('button')).not.toBeNull());

		voter.root.querySelector('button')!.click();

		await vi.waitFor(() => expect(error.mock.calls.flat()).toContain(rejection));
		error.mockRestore();
	});
});

describe('registerIslands', () => {
	const runtimes = '__wicketIslandsRuntimes';

	beforeEach(() => {
		setUpWicket();
	});

	afterEach(() => {
		delete (globalThis as Record<string, unknown>)[runtimes];
	});

	it('mounts the islands of every type, and reports those of types the build lacks', async () => {
		const error = vi.spyOn(console, 'error').mockImplementation(() => undefined);
		const base = 'http://localhost:3000/build/main.js';
		document.body.innerHTML = [host('label1', 'label', 'k1', {}),
			host('typo1', 'lable', 'k2', {})]
			.map(markup => markup.replace('data-wicket-island-protocol',
				`data-wicket-island-build="${base}" data-wicket-island-protocol`))
			.join('');

		registerIslands(defineIslandApplication({ islands: { label: Label } }), { base });

		await vi.waitFor(() => expect(document.querySelector('#label1 > [data-wicket-island-root]')!
			.textContent).toBe('label'));
		expect(error).toHaveBeenCalledTimes(1);
		expect(error.mock.calls[0][0]).toContain("island typo1 has type 'lable'");
		error.mockRestore();
	});

	it('keeps the component and its state when Wicket renders the island again', async () => {
		const boards: Board[] = [];

		@Component({ template: '{{ label() }} {{ clicks() }}' })
		class Board {
			readonly island = injectIsland();
			readonly label = input('');
			readonly clicks = signal(0);

			constructor() {
				boards.push(this);
			}
		}

		document.body.innerHTML = `<div id="panel">${host('board1', 'board', 'k1',
			{ label: 'one' })}</div>`;
		registerIslands({ islands: { board: Board } });
		const root = document.querySelector<HTMLElement>('#board1 > [data-wicket-island-root]')!;
		await vi.waitFor(() => expect(root.textContent).toBe('one 0'));
		boards[0].clicks.set(3);
		void boards[0].island.call('probe', {}).catch(() => undefined);

		respond(requests[0], component('panel',
			`<div id="panel">${host('board1', 'board', 'k1', { label: 'two' })}</div>`));

		expect(boards).toHaveLength(1);
		expect(document.querySelector('#board1 > [data-wicket-island-root]')).toBe(root);
		expect(root.textContent).toBe('two 3');
	});
});

describe('an island that fails to render', () => {
	const providers = 'Zone' in globalThis ? [provideZoneChangeDetection()] : [];

	@Component({ template: '<button (click)="clicks.set(clicks() + 1)">{{ clicks() }}</button>' })
	class Clicks {
		readonly clicks = signal(0);
	}

	@Component({
		template: `<button (click)="click()">{{ room().name }} {{ clicks() }}</button>`
	})
	class RoomName implements OnDestroy {
		readonly room = input.required<{ name: string }>();
		readonly clicks = signal(0);

		click(): void {
			this.clicks.update(count => count + 1);
		}

		ngOnDestroy(): void {
			this.room();
		}
	}

	let error: ReturnType<typeof vi.spyOn>;

	beforeEach(() => {
		error = vi.spyOn(console, 'error').mockImplementation(() => undefined);
	});

	afterEach(() => {
		error.mockRestore();
	});

	async function mountClicks(application: IslandApplication): Promise<HTMLButtonElement> {
		const { root, test } = islandRoot('clicks');
		defineIsland(Clicks, application).mount(root, test.context);
		return vi.waitFor(() => {
			expect(root.textContent).toBe('0');
			return root.querySelector('button')!;
		});
	}

	it('does not keep the islands after it from being refreshed', async () => {
		const application = defineIslandApplication({ providers, islands: {} });
		const failing = islandRoot('failing');
		defineIsland(RoomName, application).mount(failing.root, failing.test.context);
		await vi.waitFor(() => expect(error).toHaveBeenCalledWith(
			expect.stringContaining('cannot mount island failing'),
			expect.objectContaining({ message: expect.stringContaining('NG0950') })));
		const button = await mountClicks(application);

		button.click();

		await vi.waitFor(() => expect(button.textContent).toBe('1'));
	});

	it('does so too when an update fails, and shows again once one succeeds', async () => {
		const application = defineIslandApplication({ providers, islands: {} });
		const failing = islandRoot('failing', { room: { name: 'Aquarium' } });
		const instance = defineIsland<unknown>(RoomName, application)
			.mount(failing.root, failing.test.context);
		await vi.waitFor(() => expect(failing.root.textContent).toBe('Aquarium 0'));
		const button = await mountClicks(application);

		expect(() => instance.update({ room: null })).toThrow(TypeError);
		button.click();

		await vi.waitFor(() => expect(button.textContent).toBe('1'));

		instance.update({ room: { name: 'Library' } });
		expect(failing.root.textContent).toBe('Library 0');
		failing.root.querySelector('button')!.click();
		await vi.waitFor(() => expect(failing.root.textContent).toBe('Library 1'));
		instance.unmount();
	});
});
