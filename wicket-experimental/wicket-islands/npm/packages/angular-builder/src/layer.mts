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
 * The cascade layer the global CSS is wrapped in with `globalCss: 'layered'`.
 */
export const GLOBAL_LAYER = 'wicket-islands.global';

const OPENING = `@layer ${GLOBAL_LAYER}{`;

/**
 * Wraps a style sheet in the global layer, keeping the statements CSS allows only at the top of a
 * sheet, `@charset`, `@import` and `@namespace`, outside it. A sheet already wrapped is returned
 * as it is.
 */
export function wrapInLayer(css: string): string {
	const top = leadingStatements(css);
	const rest = css.slice(top.length);
	if (rest.trimStart().startsWith(OPENING)) {
		return css;
	}
	return `${top}${OPENING}${rest.trim()}\n}\n`;
}

function leadingStatements(css: string): string {
	let end = 0;
	for (;;) {
		const start = skipSpaceAndComments(css, end);
		const keyword = /^@(charset|import|namespace)\b/i.exec(css.slice(start));
		if (!keyword) {
			return css.slice(0, end);
		}
		end = statementEnd(css, start + keyword[0].length);
	}
}

function skipSpaceAndComments(css: string, from: number): number {
	let at = from;
	for (;;) {
		while (at < css.length && /\s/.test(css[at])) {
			at++;
		}
		if (!css.startsWith('/*', at)) {
			return at;
		}
		const close = css.indexOf('*/', at + 2);
		at = close < 0 ? css.length : close + 2;
	}
}

/**
 * The index after the semicolon ending a statement, skipping strings and parentheses, such as
 * those of `url(…)`.
 */
function statementEnd(css: string, from: number): number {
	let depth = 0;
	for (let at = from; at < css.length; at++) {
		const c = css[at];
		if (c === '"' || c === '\'') {
			at = stringEnd(css, at);
		} else if (c === '(') {
			depth++;
		} else if (c === ')') {
			depth = Math.max(0, depth - 1);
		} else if (c === ';' && depth === 0) {
			return at + 1;
		}
	}
	return css.length;
}

function stringEnd(css: string, from: number): number {
	const quote = css[from];
	for (let at = from + 1; at < css.length; at++) {
		if (css[at] === '\\') {
			at++;
		} else if (css[at] === quote) {
			return at;
		}
	}
	return css.length;
}
