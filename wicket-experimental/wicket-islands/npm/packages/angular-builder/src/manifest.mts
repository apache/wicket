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

import { createHash } from 'node:crypto';
import { mkdir, readdir, readFile, rename, rm, writeFile } from 'node:fs/promises';
import path from 'node:path';
import { wrapInLayer } from './layer.mts';

/**
 * The options of an application build the manifest is written for: those of
 * `@angular/build:application`, or of a delegate taking the same.
 */
export interface BuildOptions {
	readonly browser?: string;
	readonly outputPath?: string | { readonly base: string; readonly browser?: string };
	readonly styles?: readonly (string | StyleEntry)[];
	readonly localize?: unknown;
}

interface StyleEntry {
	readonly input: string;
	readonly bundleName?: string;
	readonly inject?: boolean;
}

/**
 * How the global CSS is written: as the build wrote it, or wrapped in a cascade layer, which
 * every style of the page that is not in a layer beats.
 */
export type GlobalCss = 'plain' | 'layered';

/**
 * The key of the entry that serves every island type no other build or library claims.
 */
export const CATCH_ALL = '*';

const MANIFEST = '.vite/manifest.json';

const STATS = 'browser-stats.json';

const LOADER = /^islands-[0-9a-f]{12}\.js$/;

const LAYERED = /\.layered-[0-9a-f]{12}\.css$/;

/**
 * The names the Angular CLI gives files with a content hash: that of a bundle, a named chunk or
 * a media file, and that of another chunk, whose hash can have any case.
 */
const HASHED = /-[A-Z0-9]{8}(\.[a-z0-9]+)+$|(^|\/)chunk-[\w-]{8}\.js(\.map)?$/;

/**
 * The files the build writes into its base rather than its browser output, which are not to be
 * served when the two are the same directory.
 */
const BUILD_FILES = new Set([STATS, 'server-stats.json', '3rdpartylicenses.txt',
	'prerendered-routes.json']);

interface Metafile {
	readonly outputs: Record<string, { readonly entryPoint?: string }>;
}

interface ManifestChunk {
	file?: string;
	name?: string;
	isEntry?: boolean;
	imports?: string[];
	css?: string[];
	globalCss?: string[];
	assets?: string[];
	unversioned?: string[];
}

/**
 * The directories a build writes to: its base, where the stats are, and its browser output.
 */
export function outputDirectories(workspaceRoot: string, project: string | undefined,
	options: BuildOptions): { base: string; browser: string } {
	const outputPath = options.outputPath ?? `dist/${project ?? ''}`;
	const base = path.resolve(workspaceRoot,
		typeof outputPath === 'string' ? outputPath : outputPath.base);
	const browser = typeof outputPath === 'string' ? 'browser' : outputPath.browser ?? 'browser';
	return { base, browser: path.resolve(base, browser) };
}

/**
 * Writes the loader module of a build, which imports its polyfills and then its main bundle,
 * and its manifest: the catch-all entry with the loader and the global CSS, an entry for each
 * script, and every other file of the browser output, so that Wicket serves exactly the build.
 * Files whose name has no content hash, such as those copied from `public`, are listed as
 * `unversioned` as well, so that browsers do not keep them for good.
 * The manifest is written last, through a rename, so that it never names a file that is not
 * there yet.
 *
 * @return the path of the manifest
 */
export async function writeIslandsManifest(workspaceRoot: string, project: string | undefined,
	options: BuildOptions, globalCss: GlobalCss = 'plain'): Promise<string> {
	if (options.localize) {
		throw new Error('A build per locale (the option "localize") is not supported. Load the '
			+ 'translations at run time, in beforeStart.');
	}
	if (!options.browser) {
		throw new Error('The build has no "browser" entry.');
	}
	const dirs = outputDirectories(workspaceRoot, project, options);
	const metafile = await readMetafile(path.join(dirs.base, STATS));
	const files = (await listFiles(dirs.browser))
		.filter(file => dirs.browser !== dirs.base || !BUILD_FILES.has(file))
		.filter(file => !LAYERED.test(file));
	const written = new Set(files);
	const outputs = Object.entries(metafile.outputs).filter(([file]) => written.has(file));
	const browserEntry = path.posix.normalize(options.browser.replaceAll('\\', '/'));
	const main = outputs.find(([file, output]) => file.endsWith('.js')
		&& output.entryPoint !== undefined
		&& path.posix.normalize(output.entryPoint) === browserEntry)?.[0];
	if (!main) {
		throw new Error(`The build has no output for its entry "${options.browser}".`);
	}
	const polyfills = outputs.find(([file, output]) => file.endsWith('.js')
		&& output.entryPoint?.startsWith('angular:polyfills'))?.[0];
	const built = globalStyles(options.styles ?? [], outputs);
	const styles = globalCss === 'layered' ? await writeLayered(dirs.browser, built) : built;

	const loader = await writeLoader(dirs.browser, [polyfills, main]);
	const scripts = files.filter(file => file.endsWith('.js') && !LOADER.test(file));
	const manifest: Record<string, ManifestChunk> = {
		[CATCH_ALL]: {
			file: loader,
			name: CATCH_ALL,
			isEntry: true,
			imports: [polyfills, main].filter(file => file !== undefined).map(chunkKey),
			css: [],
			globalCss: styles
		}
	};
	for (const script of scripts) {
		manifest[chunkKey(script)] = { file: script };
	}
	const listed = new Set([loader, ...scripts, ...styles]);
	const hashed = new Set(outputs.map(([file]) => file).filter(file => HASHED.test(file)));
	const others = files.filter(file => !LOADER.test(file));
	manifest._files = {
		assets: others.filter(file => !listed.has(file)),
		unversioned: others.filter(file => !hashed.has(file))
	};

	const target = path.join(dirs.browser, MANIFEST);
	await mkdir(path.dirname(target), { recursive: true });
	const temporary = `${target}.${process.pid}.tmp`;
	await writeFile(temporary, `${JSON.stringify(manifest, null, 2)}\n`);
	await rename(temporary, target);
	await removeEarlier(dirs.browser, [loader, ...styles]);
	return target;
}

function chunkKey(file: string): string {
	return `_${file}`;
}

async function readMetafile(file: string): Promise<Metafile> {
	let text: string;
	try {
		text = await readFile(file, 'utf8');
	} catch {
		throw new Error(`The build wrote no ${path.basename(file)}; it needs "statsJson": true.`);
	}
	return JSON.parse(text) as Metafile;
}

/**
 * The global CSS of the build, in the order of its `styles`: the sheets of the bundles Angular
 * injects, not those it leaves for the application to load (`inject: false`).
 */
function globalStyles(styles: readonly (string | StyleEntry)[],
	outputs: [string, { readonly entryPoint?: string }][]): string[] {
	const bundles: string[] = [];
	for (const style of styles) {
		const entry = typeof style === 'string' ? { input: style } : style;
		if (entry.inject === false) {
			continue;
		}
		const bundle = entry.bundleName ?? 'styles';
		if (!bundles.includes(bundle)) {
			bundles.push(bundle);
		}
	}
	return bundles.flatMap(bundle => outputs
		.filter(([file, output]) => file.endsWith('.css')
			&& output.entryPoint === `angular:styles/global:${bundle}`)
		.map(([file]) => file));
}

/**
 * Writes a copy of each sheet wrapped in the global layer, under a name that changes with it: the
 * hash in the name the build gave the sheet does not tell whether it is wrapped.
 */
async function writeLayered(dir: string, sheets: readonly string[]): Promise<string[]> {
	return Promise.all(sheets.map(async sheet => {
		const css = wrapInLayer(await readFile(path.join(dir, sheet), 'utf8'));
		const layered = sheet.replace(/\.css$/, `.layered-${contentHash(css)}.css`);
		await writeFile(path.join(dir, layered), css);
		return layered;
	}));
}

/**
 * Writes the module that imports the given scripts in order, under a name that changes with
 * them.
 */
async function writeLoader(dir: string, scripts: (string | undefined)[]): Promise<string> {
	const content = scripts.filter(file => file !== undefined)
		.map(file => `import './${file}';\n`).join('');
	const loader = `islands-${contentHash(content)}.js`;
	await writeFile(path.join(dir, loader), content);
	return loader;
}

function contentHash(content: string): string {
	return createHash('sha256').update(content).digest('hex').slice(0, 12);
}

/**
 * Removes the loaders and layered sheets of earlier builds, once no manifest names them.
 */
async function removeEarlier(dir: string, current: readonly string[]): Promise<void> {
	for (const file of await listFiles(dir)) {
		if ((LOADER.test(file) || LAYERED.test(file)) && !current.includes(file)) {
			await rm(path.join(dir, file), { force: true });
		}
	}
}

/**
 * The files of a directory and its subdirectories, as relative URLs, without the manifest's
 * directory.
 */
async function listFiles(dir: string): Promise<string[]> {
	const entries = await readdir(dir, { recursive: true, withFileTypes: true });
	return entries.filter(entry => entry.isFile())
		.map(entry => path.relative(dir, path.join(entry.parentPath, entry.name))
			.split(path.sep).join('/'))
		.filter(file => !file.startsWith('.vite/'))
		.sort();
}
