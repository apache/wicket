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
import { IslandCallError } from '../src/index.mts';
import { createTestContext } from '../src/testing.mts';

describe('createTestContext', () => {
	it('gives the island its props, type, key and declared calls', () => {
		const { context } = createTestContext({
			props: { label: 'one' },
			type: 'board',
			key: 'k1',
			calls: { probe: () => undefined, scores: () => [] }
		});

		expect(context.props).toEqual({ label: 'one' });
		expect(context.type).toBe('board');
		expect(context.key).toBe('k1');
		expect(context.calls).toEqual(['probe', 'scores']);
	});

	it('answers calls with their handlers and records them', async () => {
		const test = createTestContext({ props: {}, calls: { double: n => (n as number) * 2 } });

		expect(await test.context.call('double', 21)).toBe(42);
		expect(test.calls).toEqual([{ name: 'double', payload: 21 }]);
	});

	it('rejects a call its handler rejects, and an undeclared one as invalid', async () => {
		const test = createTestContext({
			props: {},
			calls: { save: () => {
				throw new IslandCallError('invalid', ['Name is required']);
			} }
		});

		await expect(test.context.call('save', {})).rejects.toMatchObject(
			{ kind: 'invalid', messages: ['Name is required'] });
		await expect(test.context.call('other')).rejects.toMatchObject({ kind: 'invalid' });
		expect(test.calls.map(call => call.name)).toEqual(['save', 'other']);
	});

	it('declares a call on respond, and changes how a declared one is answered', async () => {
		const test = createTestContext({ props: {}, calls: { probe: () => 'first' } });

		test.respond('probe', () => 'second');
		test.respond('added', () => 'new');

		expect(await test.context.call('probe')).toBe('second');
		expect(await test.context.call('added')).toBe('new');
		expect(test.context.calls).toEqual(['probe', 'added']);
	});

	it('plays the server: new props, invalidations and an unmount', async () => {
		const test = createTestContext({ props: { label: 'one' }, calls: { probe: () => 1 } });
		const heard: (readonly string[])[] = [];
		test.context.onInvalidate(names => heard.push(names));

		test.setProps({ label: 'two' });
		test.invalidate('scores', 'rows');
		test.abort();

		expect(test.context.props).toEqual({ label: 'two' });
		expect(heard).toEqual([['scores', 'rows']]);
		expect(test.context.signal.aborted).toBe(true);
		await expect(test.context.call('probe')).rejects.toBeInstanceOf(IslandCallError);
	});

	it('seeds the client stores', () => {
		const { context } = createTestContext({ props: {}, stores: { hover: 3 } });

		expect(context.store('hover').get()).toBe(3);
		expect(context.store('other').get()).toBeUndefined();
	});

	it('binds a form island to a value and a state the test can change', () => {
		const test = createTestContext({ props: {}, form: { value: 'a', state: { required: true } } });
		const form = test.context.form!;
		let notified = 0;
		form.subscribe(() => notified++);

		form.setValue('b');
		test.setFormState({ errors: ['Too long'] });

		expect(form.getValue()).toBe('b');
		expect(form.getState()).toEqual({ required: true, enabled: true, label: null,
			errors: ['Too long'] });
		expect(notified).toBe(2);
	});

	it('gives an island that is no form island no form binding', () => {
		const test = createTestContext({ props: {} });

		expect(test.context.form).toBeUndefined();
		expect(() => test.setFormState({})).toThrow(/not one of a form island/);
	});
});
