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
import { createOverlayRef, OverlayContainer } from '@angular/cdk/overlay';
import { Component, inject, Injector } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideIslandOverlays } from '@apache-wicket/islands-angular/cdk';
import { mountIsland } from '@apache-wicket/islands-angular/testing';
import { afterEach, describe, expect, it } from 'vitest';

type Props = Record<string, unknown>;

@Component({ template: '<p>picker</p>' })
class Picker {
	private readonly injector = inject(Injector);

	open(): HTMLElement {
		return createOverlayRef(this.injector, {}).hostElement;
	}
}

const picker = { component: Picker, providers: [provideIslandOverlays()] };

afterEach(() => {
	document.body.innerHTML = '';
});

describe('provideIslandOverlays', () => {
	it('puts the overlays of an island in its root', async () => {
		const mounted = await mountIsland<Props>(picker, { props: {} });

		const overlay = (mounted.componentRef!.instance as Picker).open();

		expect(overlay.closest('.cdk-overlay-container')?.parentElement).toBe(mounted.element);
		expect(mounted.element.querySelector('p')?.textContent).toBe('picker');
	});

	it('removes the overlays with the island', async () => {
		const mounted = await mountIsland<Props>(picker, { props: {} });
		const overlay = (mounted.componentRef!.instance as Picker).open();

		mounted.unmount();

		expect(overlay.isConnected).toBe(false);
	});

	it('leaves the overlays of islands without it in the body', async () => {
		const mounted = await mountIsland<Props>(Picker, { props: {} });

		const overlay = (mounted.componentRef!.instance as Picker).open();

		expect(overlay.closest('.cdk-overlay-container')?.parentElement).toBe(document.body);
	});

	it('leaves the overlays in the body outside an island', () => {
		TestBed.configureTestingModule({ providers: provideIslandOverlays() });

		const container = TestBed.inject(OverlayContainer).getContainerElement();

		expect(container.parentElement).toBe(document.body);
	});
});
