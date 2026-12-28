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

// Packs the runtime and the Angular adapter, unpacks the tarballs into the node_modules of the
// smoke project, where they win over the workspace's links, type-checks its spec against them and
// runs it under Jest with jest-preset-angular's CommonJS preset: what an Angular application with
// Jest gets from npm.

import { execFileSync } from 'node:child_process';
import { mkdirSync, mkdtempSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const workspace = fileURLToPath(new URL('..', import.meta.url));
const project = path.join(workspace, 'smoke/jest-angular');
const packages = { runtime: 'islands', angular: 'islands-angular' };

const npm = process.platform === 'win32' ? 'npm.cmd' : 'npm';
const scratch = mkdtempSync(path.join(tmpdir(), 'wicket-islands-smoke-'));
try {
	const target = path.join(project, 'node_modules/@apache-wicket');
	rmSync(target, { recursive: true, force: true });
	mkdirSync(target, { recursive: true });
	for (const [dir, name] of Object.entries(packages)) {
		const [packed] = JSON.parse(execFileSync(npm, ['pack', '--json', '--loglevel=warn',
			'--pack-destination', scratch, '-w', `packages/${dir}`],
		{ cwd: workspace, shell: process.platform === 'win32', encoding: 'utf8' }));
		const unpacked = path.join(target, name);
		mkdirSync(unpacked);
		execFileSync('tar', ['-xzf', path.join(scratch, packed.filename), '--strip-components=1',
			'-C', unpacked]);
	}
	const run = (bin, ...args) => execFileSync(process.execPath,
		[path.join(workspace, 'node_modules', bin), ...args], { cwd: project, stdio: 'inherit' });
	run('typescript/bin/tsc', '--noEmit', '-p', 'tsconfig.spec.json');
	run('jest/bin/jest.js', '--ci');
} finally {
	rmSync(scratch, { recursive: true, force: true });
}
