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

import { Component, effect, inject, Injectable, input, makeEnvironmentProviders, output, signal,
	type OnDestroy } from '@angular/core';
import { IslandCallError } from '@apache-wicket/islands';
import { injectIsland, island, ISLAND, ISLAND_CALLS, provideIslandCallErrorHandler,
	type IslandCallErrorHandler } from '@apache-wicket/islands-angular';
import { mountIsland } from '@apache-wicket/islands-angular/testing';
import { of } from 'rxjs';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

@Component({
	template: '<p>{{ question() }} ({{ total() }})</p><span>{{ label() }}</span>'
})
class Poll {
	readonly question = input.required<string>();
	readonly total = input(0);
	readonly label = input('none', { alias: 'caption' });
	readonly options = input<{ id: number }[]>([]);
	readonly optionsSeen = signal(0);
	readonly vote = output<{ id: number }>();
	readonly reset = output<void>();
	readonly highlight = output<number>();

	constructor() {
		effect(() => {
			this.options();
			this.optionsSeen.update(count => count + 1);
		});
	}
}

type Props = Record<string, unknown>;

const text = (element: HTMLElement) => element.textContent?.replace(/\s+/g, ' ').trim();

describe('inputs', () => {
	let warn: ReturnType<typeof vi.spyOn>;

	beforeEach(() => {
		warn = vi.spyOn(console, 'warn').mockImplementation(() => undefined);
	});

	afterEach(() => {
		warn.mockRestore();
		document.body.innerHTML = '';
	});

	it('sets each prop as the input of its public name, before the island shows', async () => {
		const mounted = await mountIsland<Props>(Poll, {
			props: { question: 'Tabs?', total: 3, caption: 'Vote' }
		});

		expect(text(mounted.element)).toBe('Tabs? (3)Vote');
	});

	it('shows new props as soon as the update returns', async () => {
		const mounted = await mountIsland<Props>(Poll, { props: { question: 'Tabs?' } });

		mounted.update({ question: 'Spaces?', total: 1 });

		expect(text(mounted.element)).toBe('Spaces? (1)none');
	});

	it('keeps an input whose new value equals the last one', async () => {
		const mounted = await mountIsland<Props>(Poll, {
			props: { question: 'Tabs?', options: [{ id: 1 }] }
		});
		const poll = mounted.componentRef!.instance as Poll;
		const options = poll.options();
		await mounted.whenStable();
		const seen = poll.optionsSeen();

		mounted.update({ question: 'Tabs!', options: [{ id: 1 }] });
		await mounted.whenStable();

		expect(poll.options()).toBe(options);
		expect(poll.optionsSeen()).toBe(seen);
		mounted.update({ question: 'Tabs!', options: [{ id: 2 }] });
		await mounted.whenStable();
		expect(poll.options()).toEqual([{ id: 2 }]);
		expect(poll.optionsSeen()).toBe(seen + 1);
	});

	it('sets an input the mapping makes a date or a map when what it holds changes', async () => {
		@Component({ template: '{{ due().getUTCMonth() + 1 }} {{ seats().get("a") }}' })
		class Booking {
			readonly due = input.required<Date>();
			readonly seats = input.required<Map<string, number>>();
		}
		const definition = island(() => Promise.resolve(Booking), {
			inputs: (props: { due: string; seats: number }) => ({ due: new Date(props.due),
				seats: new Map([['a', props.seats]]) })
		});
		const mounted = await mountIsland(definition,
			{ props: { due: '2026-01-15T00:00:00Z', seats: 1 } });
		expect(text(mounted.element)).toBe('1 1');

		mounted.update({ due: '2026-06-15T00:00:00Z', seats: 2 });

		expect(text(mounted.element)).toBe('6 2');
	});

	it('clears an input whose prop the server no longer sends, and says so', async () => {
		const mounted = await mountIsland<Props>(Poll, { props: { question: 'Tabs?', total: 3 } });

		mounted.update({ question: 'Tabs?' });

		expect((mounted.componentRef!.instance as Poll).total()).toBeUndefined();
		expect(warn).toHaveBeenCalledWith(expect.stringContaining(
			'the server no longer sends a value for input "total"'));
	});

	it('fails as Angular does on a required input that never had a prop', async () => {
		const error = vi.spyOn(console, 'error').mockImplementation(() => undefined);

		await expect(mountIsland<Props>(Poll, { props: {} })).rejects.toThrow(/NG0950/);
		error.mockRestore();
	});

	it('says once that a prop has no input', async () => {
		const mounted = await mountIsland<Props>(Poll, {
			props: { question: 'Tabs?', colour: 'red' }
		});

		mounted.update({ question: 'Tabs!', colour: 'blue' });

		expect(warn).toHaveBeenCalledTimes(1);
		expect(warn.mock.calls[0][0]).toContain(`island island-test of type 'test': the server `
			+ 'sends "colour", which its component has no input for');
	});

	it('maps the props to inputs by property name', async () => {
		const mounted = await mountIsland(island(() => Promise.resolve(Poll), {
			inputs: (dto: { title: string; votes: number }) => ({
				question: dto.title, total: dto.votes, label: 'mapped'
			})
		}), { props: { title: 'Tabs?', votes: 2 } });

		expect(text(mounted.element)).toBe('Tabs? (2)mapped');
	});

	it('gives the props as the server sent them to the island', async () => {
		@Component({ template: '{{ island.props().title }}' })
		class Raw {
			readonly island = injectIsland<{ title: string }>();
		}

		const mounted = await mountIsland(Raw, { props: { title: 'Raw' } });
		mounted.update({ title: 'Again' });

		expect(text(mounted.element)).toBe('Again');
	});
});

describe('outputs', () => {
	afterEach(() => {
		document.body.innerHTML = '';
	});

	it('forwards an output as the call of its name when the server declares one', async () => {
		const mounted = await mountIsland<Props>(Poll, {
			props: { question: 'Tabs?' },
			calls: { vote: () => undefined, reset: () => undefined }
		});
		const poll = mounted.componentRef!.instance as Poll;

		poll.vote.emit({ id: 1 });
		poll.highlight.emit(3);
		poll.reset.emit();
		await mounted.whenStable();

		expect(mounted.calls).toEqual([{ name: 'vote', payload: { id: 1 } },
			{ name: 'reset', payload: undefined }]);
	});

	it('checks the calls of the island when an output emits', async () => {
		const mounted = await mountIsland<Props>(Poll, { props: { question: 'Tabs?' } });
		const poll = mounted.componentRef!.instance as Poll;
		poll.highlight.emit(1);

		mounted.respond('highlight', () => undefined);
		poll.highlight.emit(2);

		expect(mounted.calls).toEqual([{ name: 'highlight', payload: 2 }]);
	});

	it('reports a rejected forwarded call to the handler and the status', async () => {
		const handler = vi.fn<IslandCallErrorHandler>();
		const rejection = new IslandCallError('invalid', ['Closed.']);
		const mounted = await mountIsland(island(() => Promise.resolve(Poll), {
			providers: [provideIslandCallErrorHandler(handler)]
		}), {
			props: { question: 'Tabs?' },
			calls: { vote: () => { throw rejection; } }
		});
		const status = mounted.componentRef!.injector.get(ISLAND_CALLS);

		(mounted.componentRef!.instance as Poll).vote.emit({ id: 1 });
		expect(status.pending()).toBe(1);
		await mounted.whenStable();
		await Promise.resolve();

		expect(handler).toHaveBeenCalledWith(rejection, 'vote', { id: 1 });
		expect(status.pending()).toBe(0);
		expect(status.error()).toBe(rejection);
	});

	it('does not report a call the page was left with', async () => {
		const handler = vi.fn<IslandCallErrorHandler>();
		const mounted = await mountIsland(island(() => Promise.resolve(Poll), {
			providers: [provideIslandCallErrorHandler(handler)]
		}), {
			props: { question: 'Tabs?' },
			calls: { vote: () => { throw new IslandCallError('navigated', ['Left.']); } }
		});
		const status = mounted.componentRef!.injector.get(ISLAND_CALLS);

		(mounted.componentRef!.instance as Poll).vote.emit({ id: 1 });
		await mounted.whenStable();
		await Promise.resolve();

		expect(handler).not.toHaveBeenCalled();
		expect(status.pending()).toBe(0);
		expect(status.error()).toBeUndefined();
	});

	it('takes the error handler of the component over that of its island', async () => {
		const outer = vi.fn<IslandCallErrorHandler>();
		const own = vi.fn<IslandCallErrorHandler>();

		@Component({ template: '', providers: [provideIslandCallErrorHandler(own)] })
		class Voter {
			readonly vote = output<number>();
		}

		const mounted = await mountIsland(Voter, {
			props: {},
			islandProviders: [provideIslandCallErrorHandler(outer)],
			calls: { vote: () => { throw new IslandCallError('forbidden', ['No.']); } }
		});
		(mounted.componentRef!.instance as Voter).vote.emit(1);
		await mounted.whenStable();
		await Promise.resolve();

		expect(own).toHaveBeenCalledTimes(1);
		expect(outer).not.toHaveBeenCalled();
	});
});

@Injectable({ providedIn: 'root' })
class Navigation implements OnDestroy {
	readonly island = inject(ISLAND, { optional: true });

	readonly kind: string = 'router';

	destroyed = false;

	ngOnDestroy(): void {
		this.destroyed = true;
	}
}

@Injectable()
class IslandNavigation extends Navigation {
	override readonly kind = 'calls';
}

@Injectable()
class ScreenNavigation extends Navigation {
	override readonly kind = 'screen';
}

@Component({ template: '{{ navigation.kind }}' })
class Screen {
	readonly navigation = inject(Navigation);
}

describe('the island injector', () => {
	afterEach(() => {
		document.body.innerHTML = '';
	});

	it('overrides a root service for islands, with the island to inject', async () => {
		const mounted = await mountIsland(Screen, {
			props: {},
			key: 'k1',
			islandProviders: [{ provide: Navigation, useClass: IslandNavigation }]
		});

		expect(text(mounted.element)).toBe('calls');
		expect((mounted.componentRef!.instance as Screen).navigation.island?.key).toBe('k1');
	});

	it('takes environment providers', async () => {
		const mounted = await mountIsland<Props>(Screen, {
			props: {},
			islandProviders: [makeEnvironmentProviders([
				{ provide: Navigation, useClass: ScreenNavigation }
			])]
		});

		expect(text(mounted.element)).toBe('screen');
	});

	it('lets the providers of a type override those of every island', async () => {
		const mounted = await mountIsland(island(() => Promise.resolve(Screen), {
			providers: [{ provide: Navigation, useClass: ScreenNavigation }]
		}), {
			props: {},
			islandProviders: [{ provide: Navigation, useClass: IslandNavigation }]
		});

		expect(text(mounted.element)).toBe('screen');
	});

	it('is destroyed after the component when the island is unmounted', async () => {
		const mounted = await mountIsland(Screen, {
			props: {},
			islandProviders: [{ provide: Navigation, useClass: IslandNavigation }]
		});
		const navigation = (mounted.componentRef!.instance as Screen).navigation;

		mounted.unmount();

		expect(navigation.destroyed).toBe(true);
		expect(mounted.componentRef!.hostView.destroyed).toBe(true);
	});
});

describe('canMount', () => {
	afterEach(() => {
		document.body.innerHTML = '';
	});

	it('never loads the component of an island it refuses', async () => {
		const load = vi.fn(() => Promise.resolve(Screen));
		const rights: unknown[] = [];

		const mounted = await mountIsland(island(load, { data: { right: 'READ' } }), {
			props: {},
			islandProviders: [{ provide: Navigation, useClass: IslandNavigation }],
			canMount: definition => {
				rights.push(definition.data, inject(Navigation).kind);
				return Promise.resolve(false);
			}
		});

		expect(mounted.componentRef).toBeUndefined();
		expect(load).not.toHaveBeenCalled();
		expect(rights).toEqual([{ right: 'READ' }, 'calls']);
		expect(mounted.element.childNodes).toHaveLength(0);
	});

	it('shows an island it allows', async () => {
		const mounted = await mountIsland(Screen, { props: {}, canMount: () => true });

		expect(text(mounted.element)).toBe('router');
	});

	it('takes an observable of the component, as a route does', async () => {
		const mounted = await mountIsland(island(() => Promise.resolve(Screen)), { props: {} });
		const fromObservable = await mountIsland({ loadComponent: () => of({ default: Screen }) },
			{ props: {}, id: 'observable' });

		expect(text(mounted.element)).toBe('router');
		expect(text(fromObservable.element)).toBe('router');
	});

	it('takes a module whose default export is the component', async () => {
		const mounted = await mountIsland(island(() => Promise.resolve({ default: Screen })),
			{ props: {} });

		expect(text(mounted.element)).toBe('router');
	});
});

describe('mountIsland', () => {
	afterEach(() => {
		document.body.innerHTML = '';
	});

	it('rejects when the component cannot be created', async () => {
		const error = vi.spyOn(console, 'error').mockImplementation(() => undefined);

		@Component({ template: '' })
		class Broken {
			constructor() {
				throw new Error('broken');
			}
		}

		await expect(mountIsland(Broken, { props: {} })).rejects.toThrow('broken');
		await expect(mountIsland(island(() => Promise.reject(new Error('offline'))),
			{ props: {} })).rejects.toThrow('offline');
		error.mockRestore();
	});
});

