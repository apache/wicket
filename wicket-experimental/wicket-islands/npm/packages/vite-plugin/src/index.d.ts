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

import type { Plugin } from 'vite';

/**
 * An island module with the adapter of its framework, for a build with islands of several
 * frameworks.
 */
export interface WicketIsland {
	/**
	 * The island module, relative to Vite's root.
	 */
	module: string;

	/**
	 * The framework adapter of the module, e.g. `@apache-wicket/islands-svelte`; the plugin's
	 * {@link WicketIslandsOptions.adapter} when absent.
	 */
	adapter?: string;

	/**
	 * The module deciding whether islands of this type are shown, relative to Vite's root; the
	 * plugin's {@link WicketIslandsOptions.canMount} when absent.
	 */
	canMount?: string;
}

export interface WicketIslandsOptions {
	/**
	 * The island modules by island type, relative to Vite's root, each with the adapter of
	 * {@link adapter} or one of its own. With an adapter, a module's default export is a component
	 * of the adapter's framework; without one, it is an island module made by an adapter's
	 * `defineIsland`.
	 */
	islands: Record<string, string | WicketIsland>;

	/**
	 * The framework adapter whose `defineIsland` turns a module's default export into an island,
	 * e.g. `@apache-wicket/islands-react`, for the islands that name none of their own. Exporting the
	 * plain component keeps the module eligible for the framework's hot reload.
	 */
	adapter?: string;

	/**
	 * The module deciding whether an island is shown, relative to Vite's root, for the islands
	 * that name none of their own: its default export is a `CanMount` function, which the
	 * adapter's `defineIsland` receives. Typically one application-wide check, such as the
	 * user's rights. It decides what is shown, not what is sent: whatever the user may not see,
	 * Wicket must not render. Needs an adapter.
	 */
	canMount?: string;

	/**
	 * Code run before any island module in development, e.g. React Fast Refresh's preamble.
	 */
	devPreamble?: string;
}

/**
 * Builds the islands of a Wicket application and serves them to it in development. A framework
 * adapter provides the `adapter` and `devPreamble` options as a preset, e.g. `reactIslands` of
 * @apache-wicket/islands-react/vite.
 */
export default function wicketIslands(options: WicketIslandsOptions): Plugin;
