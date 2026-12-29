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

import { createBuilder, targetFromTargetString,
	type BuilderOutput } from '@angular-devkit/architect';
import { writeIslandsManifest, type BuildOptions, type GlobalCss } from './manifest.mts';

/**
 * The options of the manifest builder.
 */
export interface ManifestOptions {
	/**
	 * The target whose build the manifest is written for, such as `app:build:production`.
	 */
	readonly buildTarget: string;

	/**
	 * How the global CSS is written.
	 */
	readonly globalCss?: GlobalCss;
}

/**
 * Writes the loader module and the manifest of a build the application ran itself, with
 * `statsJson`, for a setup the application builder cannot wrap.
 */
export default createBuilder<ManifestOptions>(async (options, context): Promise<BuilderOutput> => {
	const target = targetFromTargetString(options.buildTarget);
	try {
		const buildOptions = await context.getTargetOptions(target) as BuildOptions;
		await writeIslandsManifest(context.workspaceRoot, target.project, buildOptions,
			options.globalCss);
		return { success: true };
	} catch (e) {
		const error = e instanceof Error ? e.message : String(e);
		context.logger.error(error);
		return { success: false, error };
	}
});
