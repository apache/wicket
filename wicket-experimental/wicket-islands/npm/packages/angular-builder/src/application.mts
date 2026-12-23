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

import { createBuilder, type BuilderContext, type BuilderOutput,
	type BuilderRun } from '@angular-devkit/architect';
import { writeIslandsManifest, type BuildOptions, type GlobalCss } from './manifest.mts';

/**
 * The options of the application builder: those of its delegate, and its own.
 */
export interface ApplicationOptions extends BuildOptions {
	/**
	 * The builder that builds the application, `@angular/build:application` by default.
	 */
	readonly delegate?: string;

	/**
	 * How the global CSS is written.
	 */
	readonly globalCss?: GlobalCss;

	readonly index?: unknown;

	readonly [option: string]: unknown;
}

/**
 * Builds the application with its delegate and then writes what Wicket needs to load it: the
 * loader module and the manifest. In watch mode it writes them again after every build.
 */
export default createBuilder<ApplicationOptions>(async function* build(options, context) {
	const { delegate = '@angular/build:application', globalCss = 'plain',
		...delegateOptions } = options;
	if (delegateOptions.localize) {
		yield failure(context, 'A build per locale (the option "localize") is not supported. '
			+ 'Load the translations at run time, in beforeStart.');
		return;
	}
	const run = await context.scheduleBuilder(delegate, {
		...delegateOptions,
		index: delegateOptions.index ?? false,
		statsJson: true
	} as unknown as DelegateOptions, { target: context.target });
	try {
		for await (const output of outputsOf(run)) {
			if (!output.success) {
				yield output;
				continue;
			}
			try {
				await writeIslandsManifest(context.workspaceRoot, context.target?.project,
					delegateOptions, globalCss);
				yield output;
			} catch (e) {
				yield failure(context, e instanceof Error ? e.message : String(e));
			}
		}
	} finally {
		await run.stop();
	}
});

type DelegateOptions = Parameters<BuilderContext['scheduleBuilder']>[1];

function failure(context: BuilderContext, error: string): BuilderOutput {
	context.logger.error(error);
	return { success: false, error };
}

/**
 * The results of a run, as an async iterable that ends when the run does.
 */
async function* outputsOf(run: BuilderRun): AsyncGenerator<BuilderOutput> {
	const queue: BuilderOutput[] = [];
	let done = false;
	let failed: unknown;
	let wake: (() => void) | undefined;
	const notify = () => {
		wake?.();
		wake = undefined;
	};
	const subscription = run.output.subscribe({
		next: output => {
			queue.push(output);
			notify();
		},
		error: e => {
			failed = e;
			done = true;
			notify();
		},
		complete: () => {
			done = true;
			notify();
		}
	});
	try {
		for (;;) {
			const next = queue.shift();
			if (next) {
				yield next;
			} else if (failed !== undefined) {
				throw failed;
			} else if (done) {
				return;
			} else {
				await new Promise<void>(resolve => {
					wake = resolve;
				});
			}
		}
	} finally {
		subscription.unsubscribe();
	}
}
