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

// Sets the version of the Wicket Islands packages, which is the version of Wicket, in their
// package.json files, in the dependencies of the adapters on the runtime, and in the lock files of
// this workspace and of the projects that install the packages from it.
// Usage: node set-version.mjs <version> [<package-lock.json of such a project>...]
import { readFileSync, writeFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

const RUNTIME = '@apache-wicket/islands';
const PACKAGES = ['runtime', 'angular', 'angular-builder', 'react', 'svelte', 'vite-plugin'];

const [version, ...lockFiles] = process.argv.slice(2);
if (!/^\d+\.\d+\.\d+(-[0-9A-Za-z.-]+)?$/.test(version ?? '')) {
	console.error('Usage: node set-version.mjs <version> [<package-lock.json>...]');
	process.exit(1);
}

const workspace = (path) => fileURLToPath(new URL(`../${path}`, import.meta.url));
const names = new Set();

function update(file, change) {
	const json = JSON.parse(readFileSync(file, 'utf8'));
	change(json);
	writeFileSync(file, JSON.stringify(json, null, 2) + '\n');
}

function setVersion(manifest) {
	manifest.version = version;
	if (manifest.peerDependencies?.[RUNTIME]) {
		manifest.peerDependencies[RUNTIME] = version;
	}
}

for (const name of PACKAGES) {
	update(workspace(`packages/${name}/package.json`), (manifest) => {
		names.add(manifest.name);
		setVersion(manifest);
	});
}

for (const file of [workspace('package-lock.json'), ...lockFiles]) {
	update(file, (lock) => {
		for (const [path, entry] of Object.entries(lock.packages)) {
			// An installed copy has its name only in its path
			const name = entry.name ?? path.replace(/^.*node_modules\//, '');
			if (entry.version && names.has(name)) {
				setVersion(entry);
			}
		}
	});
}
