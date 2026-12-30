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

/**
 * What the browser forgets about the content of an island root when it leaves the document for a
 * moment: the focused element with its text selection, and the scroll offsets.
 */
export interface ViewState {
	readonly focus?: HTMLElement;
	readonly selection?: { start: number; end: number; direction: 'forward' | 'backward' | 'none' };
	readonly scroll: readonly { element: Element; top: number; left: number }[];
}

export function captureViewState(root: HTMLElement): ViewState {
	const scroll: { element: Element; top: number; left: number }[] = [];
	for (const element of [root, ...root.querySelectorAll('*')]) {
		if (element.scrollTop !== 0 || element.scrollLeft !== 0) {
			scroll.push({ element, top: element.scrollTop, left: element.scrollLeft });
		}
	}
	const active = root.ownerDocument.activeElement;
	if (!(active instanceof HTMLElement) || !root.contains(active)) {
		return { scroll };
	}
	if ((active instanceof HTMLInputElement || active instanceof HTMLTextAreaElement)
		&& active.selectionStart !== null && active.selectionEnd !== null) {
		return {
			focus: active,
			selection: {
				start: active.selectionStart,
				end: active.selectionEnd,
				direction: active.selectionDirection ?? 'none'
			},
			scroll
		};
	}
	return { focus: active, scroll };
}

/**
 * Restores what {@link captureViewState} recorded, for the elements still inside the root. The
 * focus is only restored when nothing else took it in the meantime.
 */
export function restoreViewState(root: HTMLElement, state: ViewState): void {
	for (const { element, top, left } of state.scroll) {
		if (root.contains(element)) {
			element.scrollTop = top;
			element.scrollLeft = left;
		}
	}
	const { focus, selection } = state;
	const active = root.ownerDocument.activeElement;
	if (!focus || !root.contains(focus) || (active && active !== root.ownerDocument.body)) {
		return;
	}
	focus.focus({ preventScroll: true });
	if (selection && (focus instanceof HTMLInputElement || focus instanceof HTMLTextAreaElement)) {
		focus.setSelectionRange(selection.start, selection.end, selection.direction);
	}
}
