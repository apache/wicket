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

import { Component, input, output } from '@angular/core';
import { injectIsland } from '@apache-wicket/islands-angular';
import { mountIsland } from '@apache-wicket/islands-angular/testing';
import { expect, it } from '@jest/globals';

@Component({
	template: '<p>{{ question() }} ({{ island.key }})</p>'
		+ '<button (click)="vote.emit({ id: 1 })">Vote</button>'
})
class Poll {
	readonly island = injectIsland();
	readonly question = input.required<string>();
	readonly vote = output<{ id: number }>();
}

it('loads the packed packages, not the workspace', () => {
	for (const name of ['@apache-wicket/islands', '@apache-wicket/islands-angular/testing']) {
		expect(require.resolve(name)).toContain(`${__dirname.replace(/src$/, '')}node_modules`);
	}
});

it('mounts an island with signal inputs, and forwards its output', async () => {
	const island = await mountIsland(Poll, {
		props: { question: 'Tabs?' },
		key: 'k1',
		calls: { vote: () => undefined }
	});

	expect(island.element.querySelector('p')!.textContent).toBe('Tabs? (k1)');
	island.element.querySelector('button')!.click();
	await island.whenStable();

	expect(island.calls).toEqual([{ name: 'vote', payload: { id: 1 } }]);
	island.update({ question: 'Spaces?' });
	expect(island.element.querySelector('p')!.textContent).toBe('Spaces? (k1)');
	island.unmount();
});
