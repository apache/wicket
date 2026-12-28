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
import angular from '@analogjs/vite-plugin-angular';
import { svelte } from '@sveltejs/vite-plugin-svelte';
import { fileURLToPath } from 'node:url';
import { configDefaults, defineConfig } from 'vitest/config';

const source = (path: string) => fileURLToPath(new URL(path, import.meta.url));

// The tests run against the sources, not against the dist folders the packages publish
const alias = [
	{ find: /^@apache-wicket\/islands$/, replacement: source('packages/runtime/src/index.mts') },
	{ find: /^@apache-wicket\/islands\/testing$/,
		replacement: source('packages/runtime/src/testing.mts') },
	{ find: /^@apache-wicket\/islands-angular$/,
		replacement: source('packages/angular/src/index.mts') },
	{ find: /^@apache-wicket\/islands-angular\/(register|forms|testing|cdk)$/,
		replacement: source('packages/angular/src/$1.mts') },
	{ find: /^@apache-wicket\/islands-react$/, replacement: source('packages/react/src/index.tsx') },
	{ find: /^@apache-wicket\/islands-svelte$/,
		replacement: source('packages/svelte/src/index.svelte.ts') }
];

export default defineConfig({
	test: {
		projects: [
			{
				resolve: { alias },
				test: {
					name: 'islands',
					environment: 'jsdom',
					include: ['packages/*/test/**/*.test.{ts,tsx}'],
					exclude: [...configDefaults.exclude, 'packages/svelte/**',
						'packages/angular/**', 'packages/angular-builder/**']
				}
			},
			{
				// Runs the Angular CLI, which loads the builder and the adapter from their dist
				test: {
					name: 'angular-builder',
					environment: 'node',
					include: ['packages/angular-builder/test/**/*.test.ts'],
					testTimeout: 300_000,
					hookTimeout: 300_000
				}
			},
			{
				plugins: [svelte()],
				resolve: {
					alias,
					// Svelte's server build cannot mount components
					conditions: ['browser']
				},
				test: {
					name: 'svelte',
					environment: 'jsdom',
					include: ['packages/svelte/test/**/*.test.ts']
				}
			},
			angularProject('angular', 'packages/angular/test/setup-zoneless.ts'),
			// zone.js patches the globals of the whole environment, so it has a project of its own
			angularProject('angular-zone', 'packages/angular/test/setup-zone.ts', true)
		]
	}
});

function angularProject(name: string, setup: string, globals = false) {
	return {
		plugins: [angular({ tsconfig: source('packages/angular/tsconfig.spec.json') })],
		resolve: { alias },
		test: {
			name,
			environment: 'jsdom',
			setupFiles: [setup],
			globals,
			include: ['packages/angular/test/**/*.test.ts']
		}
	};
}
