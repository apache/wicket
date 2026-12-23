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

import { execFile } from 'node:child_process';
import { cp, mkdtemp, readdir, readFile, rm, symlink } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { promisify } from 'node:util';
import { afterAll, beforeAll, describe, expect, it } from 'vitest';

interface Chunk {
	file?: string;
	name?: string;
	isEntry?: boolean;
	imports?: string[];
	css?: string[];
	globalCss?: string[];
	assets?: string[];
	unversioned?: string[];
}

type Manifest = Record<string, Chunk>;

const workspace = fileURLToPath(new URL('../../..', import.meta.url));
const fixture = fileURLToPath(new URL('fixture', import.meta.url));
const ng = path.join(workspace, 'node_modules/@angular/cli/bin/ng.js');

let project: string;

/**
 * Runs the Angular CLI in the copy of the fixture, and gives its output, failed or not.
 */
async function run(...args: string[]): Promise<{ ok: boolean; output: string }> {
	try {
		const { stdout, stderr } = await promisify(execFile)(process.execPath, [ng, ...args], {
			cwd: project,
			env: { ...process.env, NG_CLI_ANALYTICS: 'false', NO_COLOR: '1' },
			maxBuffer: 16 * 1024 * 1024
		});
		return { ok: true, output: stdout + stderr };
	} catch (e) {
		const failed = e as { stdout?: string; stderr?: string };
		return { ok: false, output: `${failed.stdout ?? ''}${failed.stderr ?? ''}` };
	}
}

async function build(configuration: string): Promise<string> {
	const result = await run('build', '--configuration', configuration);
	expect(result.ok, result.output).toBe(true);
	return path.join(project, 'dist/islands/browser');
}

async function manifestOf(dir: string): Promise<Manifest> {
	return JSON.parse(await readFile(path.join(dir, '.vite/manifest.json'), 'utf8')) as Manifest;
}

async function filesOf(dir: string): Promise<string[]> {
	const entries = await readdir(dir, { recursive: true, withFileTypes: true });
	return entries.filter(entry => entry.isFile())
		.map(entry => path.relative(dir, path.join(entry.parentPath, entry.name)).split(path.sep)
			.join('/'))
		.filter(file => !file.startsWith('.vite/'))
		.sort();
}

function listed(manifest: Manifest): string[] {
	return Object.values(manifest).flatMap(chunk => [
		...(chunk.file ? [chunk.file] : []), ...chunk.css ?? [], ...chunk.globalCss ?? [],
		...chunk.assets ?? []
	]).sort();
}

beforeAll(async () => {
	const builder = path.join(workspace, 'packages/angular-builder/dist/application.mjs');
	await readFile(builder).catch(() => {
		throw new Error('Build the workspace first: npm run build');
	});
	project = await mkdtemp(path.join(tmpdir(), 'wicket-islands-builder-'));
	await cp(fixture, project, { recursive: true,
		filter: source => !source.includes(`${path.sep}dist`) });
	await symlink(path.join(workspace, 'node_modules'), path.join(project, 'node_modules'), 'dir');
});

afterAll(async () => {
	if (project) {
		await rm(project, { recursive: true, force: true });
	}
});

describe('the application builder', () => {
	it('writes a loader of the polyfills and main, and a manifest of every file it built',
		async () => {
			const dir = await build('production');
			const manifest = await manifestOf(dir);
			const all = manifest['*'];

			expect(all).toMatchObject({ name: '*', isEntry: true, css: [] });
			expect(all.file).toMatch(/^islands-[0-9a-f]{12}\.js$/);
			const [polyfills, main] = all.imports!.map(key => manifest[key].file!);
			expect(polyfills).toMatch(/^polyfills-\w+\.js$/);
			expect(main).toMatch(/^main-\w+\.js$/);
			expect(await readFile(path.join(dir, all.file!), 'utf8'))
				.toBe(`import './${polyfills}';\nimport './${main}';\n`);
			expect(listed(manifest)).toEqual(await filesOf(dir));
			expect(await filesOf(path.join(project, 'dist/islands')))
				.toEqual(expect.arrayContaining(['3rdpartylicenses.txt', 'browser-stats.json']));
		});

	it('marks the injected global CSS, from scss with include paths, and serves its media',
		async () => {
			const dir = await build('production');
			const manifest = await manifestOf(dir);
			const [styles] = manifest['*'].globalCss!;

			expect(manifest['*'].globalCss).toEqual([expect.stringMatching(/^styles-\w+\.css$/)]);
			const css = await readFile(path.join(dir, styles), 'utf8');
			expect(css).toContain('color:brown');
			const media = /url\("\.\/(media\/logo-\w+\.svg)"\)/.exec(css)?.[1];
			expect(manifest._files.assets).toContain(media);
			expect(manifest._files.assets).toContain('lazy.css');
		});

	it('marks the files without a content hash in their name', async () => {
		const production = await manifestOf(await build('production'));
		expect(production._files.unversioned).toEqual(['i18n/messages-dutchnl.json', 'lazy.css']);

		const development = await manifestOf(await build('development'));
		expect(development._files.unversioned).toEqual(expect.arrayContaining(['main.js',
			'main.js.map', 'polyfills.js', 'styles.css', 'media/logo.svg']));
		expect(development._files.unversioned!.filter(file => /^(chunk|islands)-/.test(file)))
			.toEqual([]);
	});

	it('serves the lazy chunks', async () => {
		const dir = await build('production');
		const manifest = await manifestOf(dir);
		const chunks = (await filesOf(dir)).filter(file => /^chunk-\w+\.js$/.test(file));

		expect(chunks.length).toBeGreaterThanOrEqual(2);
		for (const chunk of chunks) {
			expect(manifest[`_${chunk}`]).toEqual({ file: chunk });
		}
	});

	it('builds the configuration it is given, with its file replacements', async () => {
		const dir = await build('development');
		const manifest = await manifestOf(dir);
		const main = manifest[manifest['*'].imports![1]].file!;

		expect(main).toBe('main.js');
		expect(await readFile(path.join(dir, main), 'utf8')).toContain('development');
		expect(listed(manifest)).toEqual(await filesOf(dir));
	});

	it('loads only main without polyfills', async () => {
		const dir = await build('zoneless');
		const manifest = await manifestOf(dir);

		expect(manifest['*'].imports).toHaveLength(1);
		expect(await readFile(path.join(dir, manifest['*'].file!), 'utf8'))
			.toMatch(/^import '\.\/main-\w+\.js';\n$/);
	});

	it('wraps the global CSS in a layer', async () => {
		const dir = await build('layered');
		const manifest = await manifestOf(dir);
		const [styles] = manifest['*'].globalCss!;

		expect(styles).toMatch(/^styles-\w+\.layered-[0-9a-f]{12}\.css$/);
		expect(manifest._files.unversioned).not.toContain(styles);
		expect(listed(manifest)).toEqual(await filesOf(dir));
		expect(await readFile(path.join(dir, styles), 'utf8'))
			.toMatch(/^@layer wicket-islands\.global\{body\{/);
	});

	it('builds with another delegate', async () => {
		const dir = await build('delegated');
		const manifest = await manifestOf(dir);
		const main = manifest[manifest['*'].imports![1]].file!;

		expect(await readFile(path.join(dir, main), 'utf8')).toContain('/* delegated */');
		expect(manifest['*'].globalCss).toHaveLength(1);
	});

	it('does not serve the stats and the licenses when the browser output is the base',
		async () => {
			const result = await run('build', '--configuration', 'flat');
			expect(result.ok, result.output).toBe(true);
			const dir = path.join(project, 'dist/flat');
			const manifest = await manifestOf(dir);

			expect(await filesOf(dir)).toEqual(expect.arrayContaining(['3rdpartylicenses.txt',
				'browser-stats.json']));
			expect(listed(manifest)).not.toContain('browser-stats.json');
			expect(listed(manifest)).not.toContain('3rdpartylicenses.txt');
			expect(manifest['*'].globalCss).toHaveLength(1);
		});

	it('refuses a build per locale', async () => {
		const result = await run('build', '--configuration', 'localized');

		expect(result.ok).toBe(false);
		expect(result.output).toContain('A build per locale');
	});
});

describe('the manifest builder', () => {
	it('writes the manifest of a build run with statsJson', async () => {
		expect((await run('run', 'fixture:plain')).ok).toBe(true);
		const result = await run('run', 'fixture:manifest');
		expect(result.ok, result.output).toBe(true);

		const dir = path.join(project, 'dist/plain/browser');
		const manifest = await manifestOf(dir);
		expect(manifest['*'].globalCss).toEqual(['styles.css']);
		expect(listed(manifest)).toEqual(await filesOf(dir));
	});

	it('says what is missing when the build did not run', async () => {
		const result = await run('run', 'fixture:unbuilt');

		expect(result.ok).toBe(false);
		expect(result.output).toContain('needs "statsJson": true');
	});
});
