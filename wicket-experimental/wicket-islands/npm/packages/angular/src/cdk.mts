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
import { OverlayContainer } from '@angular/cdk/overlay';
import { inject, type Provider } from '@angular/core';
import { ISLAND_ROOT } from './tokens.mts';

class IslandOverlayContainer extends OverlayContainer {
	private readonly root = inject(ISLAND_ROOT, { optional: true });

	protected override _createContainer(): void {
		super._createContainer();
		this.root?.append(this.getContainerElement());
	}
}

/**
 * Puts the overlays of the Angular CDK that an island opens, such as a datepicker's calendar or
 * a select's panel, in the island's root instead of at the end of the document's body. An island
 * in a Wicket dialog that traps the focus needs this: the focus moves into the overlay, and a
 * dialog with `trapFocus()` pulls it back when the overlay is outside it, so the overlay cannot
 * be used with the keyboard.
 *
 * The CDK shows overlays as popovers, on top of the page wherever they are in the document. Their
 * container moves with the island's root when Wicket renders the island again, and is removed
 * when the island is unmounted. Styles for the overlays, such as an island's own theme, apply
 * when they match within the island's host, `[data-wicket-island=type]`.
 *
 * Provide it for an island type in the `providers` of its definition, or for every island in the
 * application's `islandProviders`. Overlays opened through a service of the root injector, such
 * as the CDK's `Dialog`, are not the island's and stay in the body.
 */
export function provideIslandOverlays(): Provider[] {
	return [{ provide: OverlayContainer, useFactory: () => new IslandOverlayContainer() }];
}
