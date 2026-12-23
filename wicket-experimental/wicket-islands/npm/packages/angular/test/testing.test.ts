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

import { Component, input, output } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { injectIsland, injectIslandCalls, injectIslandStore } from '@apache-wicket/islands-angular';
import { createTestContext, mountIsland,
	provideIslandTesting } from '@apache-wicket/islands-angular/testing';
import { expect, it } from 'vitest';

@Component({ selector: 'app-votes', template: '{{ island.props().total }} {{ hover() }}' })
class Votes {
	readonly island = injectIsland<{ total: number }>();
	readonly hover = injectIslandStore<string>('hover');

	vote(): Promise<unknown> {
		return this.island.call('vote', { id: 1 });
	}
}

it('gives a component created with TestBed a fake island', async () => {
	const test = createTestContext({ props: { total: 3 }, stores: { hover: 'a1' },
		calls: { vote: () => 'ok' } });
	TestBed.configureTestingModule({ providers: provideIslandTesting(test) });

	const fixture = TestBed.createComponent(Votes);
	fixture.detectChanges();

	expect(fixture.nativeElement.textContent.trim()).toBe('3 a1');
	await expect(fixture.componentInstance.vote()).resolves.toBe('ok');
	expect(test.calls).toEqual([{ name: 'vote', payload: { id: 1 } }]);
});

it('creates the fake island from options', () => {
	TestBed.configureTestingModule({ providers: provideIslandTesting({ props: { total: 1 } }) });

	const fixture = TestBed.createComponent(Votes);
	fixture.detectChanges();

	expect(fixture.nativeElement.textContent.trim()).toBe('1');
});

@Component({
	selector: 'app-star-rating',
	template: `
		@for (value of [1, 2, 3, 4, 5]; track value) {
			<button type="button" [attr.aria-label]="value + ' stars'"
				[attr.aria-pressed]="value <= stars()" [disabled]="calls.pending() > 0"
				(click)="rate.emit({ stars: value })">★</button>
		}
		<span>{{ votes() }} votes</span>
		@if (calls.error(); as error) {
			<p role="alert">{{ error.messages.join(' ') }}</p>
		}
	`
})
class StarRating {
	readonly stars = input.required<number>();
	readonly votes = input.required<number>();
	readonly rate = output<{ stars: number }>();
	readonly calls = injectIslandCalls();
}

it('runs the star rating of the guide', async () => {
	const mounted = await mountIsland(StarRating,
		{ props: { stars: 3, votes: 10 }, calls: { rate: () => undefined } });

	mounted.element.querySelector('button')!.click();
	await mounted.whenStable();

	expect(mounted.calls).toEqual([{ name: 'rate', payload: { stars: 1 } }]);
	expect(mounted.element.querySelectorAll('[aria-pressed=true]')).toHaveLength(3);
});
