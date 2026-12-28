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

import { ApplicationRef, Component, EnvironmentInjector, forwardRef, input, model, signal,
	viewChild } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { type ControlValueAccessor, NG_VALUE_ACCESSOR, ReactiveFormsModule } from '@angular/forms';
import { IslandCallError } from '@apache-wicket/islands';
import { injectFormState, injectFormValue, injectIslandInvalidation, injectIslandStore,
	islandResource } from '@apache-wicket/islands-angular';
import { type IslandFormCodec, islandFormControl } from '@apache-wicket/islands-angular/forms';
import { createTestContext, mountIsland } from '@apache-wicket/islands-angular/testing';
import { Temporal } from 'temporal-polyfill';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { createIslandModule } from '../src/mount.mts';

type Props = Record<string, unknown>;

const localDay: IslandFormCodec<string, Date> = {
	toControl: value => {
		const day = Temporal.PlainDate.from(value);
		return new Date(day.year, day.month - 1, day.day);
	},
	fromControl: date => Temporal.PlainDate.from({ year: date.getFullYear(),
		month: date.getMonth() + 1, day: date.getDate() }).toString()
};

const text = (element: HTMLElement) => element.textContent?.replace(/\s+/g, ' ').trim();

afterEach(() => {
	document.body.innerHTML = '';
});

describe('the client store', () => {
	@Component({ template: '{{ hover() }}' })
	class Board {
		readonly hover = injectIslandStore<string>('hover');
	}

	it('follows the store, and sets it', async () => {
		const mounted = await mountIsland<Props>(Board, { props: {}, stores: { hover: 'a1' } });
		const board = mounted.componentRef!.instance as Board;
		expect(text(mounted.element)).toBe('a1');

		mounted.store<string>('hover').set('b2');
		await mounted.whenStable();
		expect(text(mounted.element)).toBe('b2');

		board.hover.set('c3');
		expect(mounted.store<string>('hover').get()).toBe('c3');
		board.hover.update(value => `${value}!`);
		expect(mounted.store<string>('hover').get()).toBe('c3!');
	});
});

describe('invalidations', () => {
	it('calls the listener with the names it listens to', async () => {
		const seen: (readonly string[])[] = [];

		@Component({ template: '' })
		class Grid {
			constructor() {
				injectIslandInvalidation(['rows', 'totals'], names => seen.push(names));
			}
		}

		const mounted = await mountIsland<Props>(Grid, { props: {} });
		mounted.invalidate('other');
		mounted.invalidate('rows', 'other');
		mounted.unmount();
		mounted.invalidate('rows');

		expect(seen).toEqual([['rows']]);
	});
});

describe('islandResource', () => {
	@Component({ template: '@if (scores.hasValue()) { {{ scores.value() }} }' })
	class Scores {
		readonly size = signal(2);
		readonly scores = islandResource<string>('scores', () => ({ size: this.size() }));
	}

	it('fetches with a call, again on new params and when the server marks it stale', async () => {
		let answer = 'first';
		const mounted = await mountIsland<Props>(Scores, {
			props: {},
			calls: { scores: () => answer }
		});
		const scores = mounted.componentRef!.instance as Scores;
		await mounted.whenStable();
		expect(text(mounted.element)).toBe('first');

		answer = 'second';
		mounted.invalidate('scores');
		await mounted.whenStable();
		expect(text(mounted.element)).toBe('second');

		scores.size.set(3);
		await mounted.whenStable();
		expect(mounted.calls.map(call => call.payload)).toEqual([{ size: 2 }, { size: 2 },
			{ size: 3 }]);
	});

	it('fetches again when the island is rendered with another handle for the call', async () => {
		let handle = 'h1';
		const test = createTestContext<Props>({ props: {}, calls: { scores: () => handle } });
		const context = Object.create(test.context, {
			queryKey: { value: (name: string) => [name, `handle:${handle}`] }
		});
		const root = document.createElement('div');
		document.body.append(root);
		const appRef = TestBed.inject(ApplicationRef);
		const instance = createIslandModule(Scores, () => ({
			injector: TestBed.inject(EnvironmentInjector),
			appRef
		})).mount(root, context);
		await vi.waitFor(() => expect(text(root)).toBe('h1'));

		handle = 'h2';
		instance.update({});
		await appRef.whenStable();

		await vi.waitFor(() => expect(text(root)).toBe('h2'));
		instance.update({});
		await appRef.whenStable();
		expect(test.calls).toHaveLength(2);
		instance.unmount();
	});

	it('holds a rejection as its error', async () => {
		const rejection = new IslandCallError('forbidden', ['No.']);
		const mounted = await mountIsland<Props>(Scores, {
			props: {},
			calls: { scores: () => { throw rejection; } }
		});
		await mounted.whenStable();

		expect((mounted.componentRef!.instance as Scores).scores.error()).toBe(rejection);
	});

	it('fetches again after a call the page was left with', async () => {
		let left = true;
		const mounted = await mountIsland<Props>(Scores, {
			props: {},
			calls: {
				scores: () => {
					if (left) {
						left = false;
						throw new IslandCallError('navigated', ['Left.']);
					}
					return 'again';
				}
			}
		});
		await mounted.whenStable();

		const scores = (mounted.componentRef!.instance as Scores).scores;
		expect(scores.error()).toBeUndefined();
		expect(text(mounted.element)).toBe('again');
	});
});

describe('form islands', () => {
	it('binds a model input named value to the form value', async () => {
		@Component({ template: '{{ value() }}' })
		class Field {
			readonly value = model<string | undefined>();
		}

		const mounted = await mountIsland<Props>(Field, { props: {}, form: { value: 'start' } });
		const field = mounted.componentRef!.instance as Field;
		expect(text(mounted.element)).toBe('start');

		field.value.set('typed');

		expect(mounted.context.form!.getValue()).toBe('typed');
		mounted.context.form!.setValue('server');
		await mounted.whenStable();
		expect(field.value()).toBe('server');
	});

	it('gives the form value and state as signals', async () => {
		@Component({ template: '{{ value() }} {{ state().required }} {{ state().errors }}' })
		class Field {
			readonly value = injectFormValue<number>();
			readonly state = injectFormState();
		}

		const mounted = await mountIsland<Props>(Field, {
			props: {},
			form: { value: 1, state: { required: true, errors: ['Too small.'] } }
		});

		expect(text(mounted.element)).toBe('1 true Too small.');
		(mounted.componentRef!.instance as Field).value.set(2);
		expect(mounted.context.form!.getValue()).toBe(2);
	});

	it('keeps a form control in sync, through a codec', async () => {
		@Component({ template: '', imports: [ReactiveFormsModule] })
		class Picker {
			readonly date = islandFormControl(localDay);
		}

		const mounted = await mountIsland<Props>(Picker, {
			props: {},
			form: { value: '2026-12-16' }
		});
		const control = (mounted.componentRef!.instance as Picker).date;
		expect(control.value?.getDate()).toBe(16);

		control.setValue(new Date(2026, 11, 24, 0, 30));
		expect(mounted.context.form!.getValue()).toBe('2026-12-24');

		mounted.context.form!.setValue('2027-01-02');
		await mounted.whenStable();
		expect(control.value?.getFullYear()).toBe(2027);
	});

	it('writes a value to the form only when it changes', async () => {
		@Component({ template: '' })
		class Field {
			readonly value = injectFormValue<{ day: string }>();
		}

		const mounted = await mountIsland<Props>(Field, { props: {}, form: { value: null } });
		const setValue = vi.spyOn(mounted.context.form!, 'setValue');
		const field = mounted.componentRef!.instance as Field;

		field.value.set({ day: '2026-12-24' });
		field.value.set({ day: '2026-12-24' });

		expect(setValue).toHaveBeenCalledTimes(1);
	});

	it('writes each date of a control without a codec to the form', async () => {
		@Component({ template: '', imports: [ReactiveFormsModule] })
		class Picker {
			readonly date = islandFormControl<Date>();
		}

		const mounted = await mountIsland<Props>(Picker, { props: {}, form: { value: null } });
		const setValue = vi.spyOn(mounted.context.form!, 'setValue');
		const control = (mounted.componentRef!.instance as Picker).date;

		control.setValue(new Date('2026-12-24T00:00:00Z'));
		control.setValue(new Date('2027-01-02T00:00:00Z'));
		control.setValue(new Date('2027-01-02T00:00:00Z'));

		expect(mounted.context.form!.getValue()).toEqual(new Date('2027-01-02T00:00:00Z'));
		expect(setValue).toHaveBeenCalledTimes(2);
	});

	it('leaves a control alone whose codec gives an object with a JSON form', async () => {
		@Component({ template: '', imports: [ReactiveFormsModule] })
		class Picker {
			readonly date = islandFormControl<Temporal.PlainDate, string>({
				toControl: day => day.toString(),
				fromControl: typed => Temporal.PlainDate.from(typed.trim())
			});
		}

		const mounted = await mountIsland<Props>(Picker, { props: {}, form: { value: null } });
		const control = (mounted.componentRef!.instance as Picker).date;

		control.setValue('2026-12-24 ');
		await mounted.whenStable();

		expect(control.value).toBe('2026-12-24 ');
		expect(JSON.stringify(mounted.context.form!.getValue())).toBe('"2026-12-24"');
	});

	it('leaves a control alone that reports back what it is given', async () => {
		@Component({
			selector: 'app-echo',
			template: '',
			providers: [
				{ provide: NG_VALUE_ACCESSOR, useExisting: forwardRef(() => Echo), multi: true }
			]
		})
		class Echo implements ControlValueAccessor {
			readonly written: unknown[] = [];

			onChange: (value: unknown) => void = () => undefined;

			writeValue(value: unknown): void {
				this.written.push(value);
				if (this.written.length > 10) {
					throw new Error('written again and again');
				}
				this.onChange(value);
			}

			registerOnChange(onChange: (value: unknown) => void): void {
				this.onChange = onChange;
			}

			registerOnTouched(): void {
				// not needed
			}
		}

		@Component({ template: '<app-echo [formControl]="date" />',
			imports: [Echo, ReactiveFormsModule] })
		class Picker {
			readonly date = islandFormControl(localDay);

			readonly echo = viewChild.required(Echo);
		}

		const mounted = await mountIsland<Props>(Picker, {
			props: {},
			form: { value: '2026-12-16' }
		});
		await mounted.whenStable();
		const echo = (mounted.componentRef!.instance as Picker).echo();
		const written = echo.written.length;

		echo.onChange(new Date(2026, 11, 24));
		await mounted.whenStable();

		expect(mounted.context.form!.getValue()).toBe('2026-12-24');
		expect(echo.written.length).toBe(written);

		mounted.context.form!.setValue('2027-01-02');
		await mounted.whenStable();

		expect(echo.written.length).toBe(written + 1);
		expect(mounted.context.form!.getValue()).toBe('2027-01-02');
	});

	it('disables the control and shows the server\'s messages as its error', async () => {
		@Component({ template: '' })
		class Picker {
			readonly date = islandFormControl<string>();
		}

		const mounted = await mountIsland<Props>(Picker, {
			props: {},
			form: { value: 'x', state: { enabled: false, errors: ['Invalid date.'] } }
		});
		await mounted.whenStable();
		const control = (mounted.componentRef!.instance as Picker).date;

		expect(control.disabled).toBe(true);
		expect(control.errors).toEqual({ wicket: ['Invalid date.'] });

		mounted.setFormState({ enabled: true, errors: [] });
		await mounted.whenStable();

		expect(control.enabled).toBe(true);
		expect(control.errors).toBeNull();
	});
});

describe('dates', () => {
	it('keeps the value of a date input across a render with the same string', async () => {
		let transforms = 0;

		@Component({ template: '{{ from().day }}' })
		class Range {
			readonly from = input.required({
				transform: (value: string) => {
					transforms++;
					return Temporal.PlainDate.from(value);
				}
			});
		}

		const mounted = await mountIsland<Props>(Range, { props: { from: '2026-12-16' } });
		const range = mounted.componentRef!.instance as Range;
		const from = range.from();

		mounted.update({ from: '2026-12-16' });

		expect(range.from()).toBe(from);
		expect(transforms).toBe(1);
		expect(text(mounted.element)).toBe('16');
	});
});
