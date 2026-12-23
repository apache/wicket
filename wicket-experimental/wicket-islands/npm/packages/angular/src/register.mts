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

import { CSP_NONCE, LOCALE_ID, type EnvironmentProviders, type Provider,
	type Type } from '@angular/core';
import { createApplication } from '@angular/platform-browser';
import { completeBuild, cspNonce, pageLocale, registerIsland,
	type IslandModule } from '@apache-wicket/islands';
import type { IslandDefinition } from './island.mts';
import { createIslandModule, type IslandCanMount, type IslandHost } from './mount.mts';

export { cspNonce, IslandCallError, pageLocale, pageProperties } from '@apache-wicket/islands';
export type { IslandCanMount } from './mount.mts';

/**
 * The Angular application of a build's islands, and its island types.
 */
export interface IslandApplication {
	/**
	 * The application's providers, as for `bootstrapApplication`, after the adapter's own:
	 * `CSP_NONCE` from the page and `LOCALE_ID` from its page properties. An application that
	 * uses zone.js adds `provideZoneChangeDetection()`.
	 */
	readonly providers?: readonly (Provider | EnvironmentProviders)[];

	/**
	 * Providers of the island injector of every island, which can override a service provided
	 * in `root` for islands only.
	 */
	readonly islandProviders?: readonly (Provider | EnvironmentProviders)[];

	/**
	 * Decides, in the island's injector and possibly asynchronously, whether an island is shown,
	 * before its component is loaded. It decides what is shown, not what is sent: the props of an
	 * island it refuses are in the page all the same.
	 */
	readonly canMount?: IslandCanMount;

	/**
	 * Runs once, before the application is created, for what Angular wants done before that, such
	 * as registering locale data and loading translations.
	 */
	readonly beforeStart?: (start: { readonly locale: string }) => void | PromiseLike<void>;

	/**
	 * The island types of the build, each with its definition or its component.
	 */
	readonly islands: Readonly<Record<string, IslandDefinition<unknown, never> | Type<unknown>>>;
}

/**
 * Types and freezes the definition of a build's islands application.
 */
export function defineIslandApplication<A extends IslandApplication>(application: A): Readonly<A> {
	return Object.freeze({ ...application });
}

const DEFAULT_LOCALE = 'en-US';

const started = new WeakMap<IslandApplication, Promise<IslandHost>>();

let warnedLocale = false;

let warnedBase = false;

/**
 * Starts the application at its first island on the page; never again after that, whether it
 * started or failed.
 */
function start(application: IslandApplication): Promise<IslandHost> {
	let host = started.get(application);
	if (!host) {
		host = bootstrap(application);
		started.set(application, host);
	}
	return host;
}

async function bootstrap(application: IslandApplication): Promise<IslandHost> {
	const locale = pageLocale() ?? fallbackLocale();
	await application.beforeStart?.({ locale });
	const appRef = await createApplication({
		providers: [
			{ provide: CSP_NONCE, useFactory: () => cspNonce() ?? null },
			{ provide: LOCALE_ID, useValue: locale },
			...(application.providers ?? [])
		]
	});
	return {
		injector: appRef.injector,
		appRef,
		islandProviders: application.islandProviders,
		canMount: application.canMount
	};
}

function fallbackLocale(): string {
	if (!warnedLocale) {
		warnedLocale = true;
		console.warn(`Wicket Islands: the page has no locale, so Angular uses ${DEFAULT_LOCALE}.`);
	}
	return DEFAULT_LOCALE;
}

/**
 * The island module of one island type, created in the given application.
 */
export function defineIsland<P>(definition: IslandDefinition<unknown, never> | Type<unknown>,
	application: IslandApplication = { islands: {} }): IslandModule<P> {
	return createIslandModule(definition as IslandDefinition<unknown, unknown>,
		() => start(application)) as IslandModule<P>;
}

/**
 * Registers every island type of an application with the runtime of the page, and tells the
 * runtime that the build has no other types, so that it reports an island whose type the build
 * does not have.
 *
 * @param options.base the URL of the build's entry module, `import.meta.url` in `main.ts`;
 *     without it the check for unknown types is off
 */
export function registerIslands(application: IslandApplication,
	options?: { readonly base?: string | URL }): void {
	for (const [type, definition] of Object.entries(application.islands)) {
		registerIsland(type, defineIsland(definition, application));
	}
	if (options?.base !== undefined) {
		completeBuild(options.base);
	} else if (!warnedBase) {
		warnedBase = true;
		console.info('Wicket Islands: registerIslands() was not given the base of the build, so '
			+ 'islands of types the build does not have are not reported.');
	}
}
