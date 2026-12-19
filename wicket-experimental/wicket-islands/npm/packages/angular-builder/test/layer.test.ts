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

import { describe, expect, it } from 'vitest';
import { wrapInLayer } from '../src/layer.mts';

describe('wrapInLayer', () => {
	it('wraps a sheet in the global layer', () => {
		expect(wrapInLayer('body{margin:0}'))
			.toBe('@layer wicket-islands.global{body{margin:0}\n}\n');
	});

	it('keeps the statements allowed only at the top outside the layer', () => {
		const css = '@charset "UTF-8";\n/* theme */\n@import url("https://x.test/a;b.css") screen;'
			+ '@namespace svg url(http://www.w3.org/2000/svg);\n@font-face{font-family:a}'
			+ '@keyframes spin{to{rotate:1turn}}';

		expect(wrapInLayer(css)).toBe('@charset "UTF-8";\n/* theme */\n'
			+ '@import url("https://x.test/a;b.css") screen;'
			+ '@namespace svg url(http://www.w3.org/2000/svg);'
			+ '@layer wicket-islands.global{'
			+ '@font-face{font-family:a}@keyframes spin{to{rotate:1turn}}\n}\n');
	});

	it('leaves a sheet it wrapped before as it is', () => {
		const once = wrapInLayer('@import "a.css";a{color:red}');

		expect(wrapInLayer(once)).toBe(once);
	});
});
