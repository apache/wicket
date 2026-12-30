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

import path from 'node:path';

const TYPE_PATTERN = /^[A-Za-z0-9_-]+$/;
const ENTRY_PREFIX = 'virtual:wicket-island:';
const RESOLVED_ENTRY_PREFIX = '\0wicket-island:';
const PREAMBLE_ID = 'virtual:wicket-islands-preamble';
const RESOLVED_PREAMBLE_ID = '\0wicket-islands-preamble';
const DEV_PATH = '/@wicket-islands/';

/**
 * Builds the islands of a Wicket application, one entry per island type, and serves them to a
 * Wicket application running in development mode.
 *
 * Each island type becomes an input of the build named after the type, so Wicket finds its
 * entry in the manifest. Its entry module imports the island's module, turns its default export
 * into an island with the `defineIsland` of the island's adapter when it has one, and registers it
 * with the runtime. Islands of several frameworks can be built together, each type naming its own
 * adapter. With a `canMount` module, the entry passes its default export to `defineIsland`, which
 * shows the island only when it allows it. In development, the entry for a type is served at
 * `/@wicket-islands/<type>`.
 *
 * @param {import('./index').WicketIslandsOptions} options
 * @returns {import('vite').Plugin}
 */
export default function wicketIslands(options) {
	const islands = Object.fromEntries(Object.entries(options.islands)
		.map(([type, island]) => [type, typeof island === 'string'
			? { module: island, adapter: options.adapter, canMount: options.canMount }
			: {
				module: island.module,
				adapter: island.adapter ?? options.adapter,
				canMount: island.canMount ?? options.canMount
			}]));
	for (const [type, island] of Object.entries(islands)) {
		if (!TYPE_PATTERN.test(type)) {
			throw new Error(`Invalid island type '${type}': use letters, digits, '-' and '_'.`);
		}
		if (island.canMount && !island.adapter) {
			throw new Error(`Island type '${type}' has a canMount module, but no adapter to pass ` +
				'it to.');
		}
	}

	let root = process.cwd();
	let serving = false;

	return {
		name: 'wicket-islands',

		config(config, env) {
			serving = env.command === 'serve';
			/** @type {import('vite').UserConfig} */
			const result = {
				build: {
					manifest: true,
					rollupOptions: {
						input: Object.fromEntries(Object.keys(islands)
							.map(type => [type, ENTRY_PREFIX + type]))
					}
				},
				optimizeDeps: {
					entries: Object.values(islands).map(island => island.module)
				}
			};
			if (!serving && config.base === undefined) {
				// Wicket serves the build under its own mount, so URLs resolve against the module
				result.base = './';
			}
			return result;
		},

		configResolved(config) {
			root = config.root;
		},

		resolveId(id) {
			if (id.startsWith(ENTRY_PREFIX)) {
				return RESOLVED_ENTRY_PREFIX + id.slice(ENTRY_PREFIX.length);
			}
			if (id === PREAMBLE_ID) {
				return RESOLVED_PREAMBLE_ID;
			}
			return null;
		},

		load(id) {
			if (id === RESOLVED_PREAMBLE_ID) {
				return options.devPreamble ?? '';
			}
			if (!id.startsWith(RESOLVED_ENTRY_PREFIX)) {
				return null;
			}
			const type = id.slice(RESOLVED_ENTRY_PREFIX.length);
			const island = islands[type];
			if (!island) {
				throw new Error(`Unknown island type '${type}'.`);
			}
			const lines = [];
			if (serving && options.devPreamble) {
				lines.push(`import ${JSON.stringify(PREAMBLE_ID)};`);
			}
			lines.push(
				`import island from ${JSON.stringify(toPosixPath(path.resolve(root, island.module)))};`,
				`import { registerIsland } from '@apache-wicket/islands';`);
			if (island.adapter && island.canMount) {
				lines.push(
					`import canMount from ${JSON.stringify(toPosixPath(path.resolve(root, island.canMount)))};`,
					`import { defineIsland } from ${JSON.stringify(island.adapter)};`,
					`registerIsland(${JSON.stringify(type)}, defineIsland(island, { canMount }));`);
			} else if (island.adapter) {
				lines.push(
					`import { defineIsland } from ${JSON.stringify(island.adapter)};`,
					`registerIsland(${JSON.stringify(type)}, defineIsland(island));`);
			} else {
				lines.push(`registerIsland(${JSON.stringify(type)}, island);`);
			}
			return lines.join('\n');
		},

		configureServer(server) {
			server.middlewares.use((request, _response, next) => {
				if (request.url?.startsWith(DEV_PATH)) {
					const type = decodeURIComponent(request.url.slice(DEV_PATH.length).split('?')[0]);
					if (Object.hasOwn(islands, type)) {
						request.url = '/@id/__x00__wicket-island:' + type;
					}
				}
				next();
			});
		}
	};
}

/**
 * @param {string} file
 * @returns {string}
 */
function toPosixPath(file) {
	return file.split(path.sep).join('/');
}
