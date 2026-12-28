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

import type { IslandContext, IslandInstance } from './types.mts';

/**
 * The two steps of a mount that may have to wait: deciding whether the island is shown, and
 * loading what its creation needs, then creating it.
 */
export interface MountSteps<P, T> {
	/**
	 * Decides whether the island is shown and prepares its creation, such as by loading its
	 * component. `false` leaves the island empty.
	 */
	prepare(): T | false | PromiseLike<T | false>;

	/**
	 * Creates the island in its root, which has been emptied, with the latest props.
	 */
	create(prepared: T, props: P): IslandInstance<P>;

	/**
	 * Releases what the preparation holds, when the island was unmounted before it could be
	 * created.
	 */
	discard?(prepared: T): void;
}

/**
 * Mounts an island whose creation may have to wait, as `IslandModule.mount` expects:
 * the instance it returns takes props and an unmount before the island exists. Only the latest
 * props are used, and an island unmounted while it waits is never created.
 *
 * The root keeps its content, a placeholder the server rendered, while the island waits, and
 * is emptied right before the island is created. It is emptied too when the island is not
 * shown, or its preparation or creation fails, which is then logged. When nothing has to wait,
 * the island is created at once, and a failure is thrown to the caller.
 */
export function mountWhenReady<P, T>(root: HTMLElement, context: IslandContext<P>,
	steps: MountSteps<P, T>): IslandInstance<P> {
	let props = context.props;
	let instance: IslandInstance<P> | undefined;
	let unmounted = false;

	const create = (prepared: T | false) => {
		root.replaceChildren();
		if (prepared !== false) {
			instance = steps.create(prepared, props);
		}
	};

	const prepared = steps.prepare();
	if (isThenable(prepared)) {
		const fail = (error: unknown) => {
			if (unmounted) {
				return;
			}
			root.replaceChildren();
			console.error(`Wicket Islands: cannot mount island ${root.parentElement?.id} of type ` +
				`'${context.type}'`, error);
		};
		Promise.resolve(prepared).then(ready => {
			if (unmounted) {
				if (ready !== false) {
					steps.discard?.(ready);
				}
				return;
			}
			try {
				create(ready);
			} catch (e) {
				fail(e);
			}
		}, fail);
	} else {
		create(prepared);
	}

	return {
		update(next) {
			if (instance) {
				instance.update(next);
			} else {
				props = next;
			}
		},
		unmount() {
			unmounted = true;
			instance?.unmount();
		}
	};
}

function isThenable<T>(value: T | PromiseLike<T>): value is PromiseLike<T> {
	return typeof (value as PromiseLike<T> | null)?.then === 'function';
}
