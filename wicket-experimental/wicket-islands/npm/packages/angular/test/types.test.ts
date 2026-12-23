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

import { Component, input, model } from '@angular/core';
import type { Route } from '@angular/router';
import { island, type IslandDefinition, type IslandInputsOf } from '@apache-wicket/islands-angular';
import { expect, expectTypeOf, it } from 'vitest';

@Component({ template: '' })
class Organisation {
	readonly organisation = input.required<{ name: string }>();
	readonly count = input(0, { alias: 'total' });
	readonly since = input.required({ transform: (value: string) => new Date(value) });
	readonly selected = model<boolean>(false);
	readonly plain = 'not an input';
}

interface OrganisationDto {
	name: string;
	members: number;
}

it('describes the signal inputs and models of a component by property name', () => {
	expectTypeOf<IslandInputsOf<Organisation>>().toEqualTypeOf<{
		organisation: { name: string };
		count: number;
		since: string;
		selected: boolean;
	}>();
});

it('checks a mapping against the inputs of the component it loads', () => {
	island(() => Promise.resolve(Organisation), {
		inputs: (dto: OrganisationDto) => ({ organisation: dto, count: dto.members })
	});
	island(() => Promise.resolve({ default: Organisation }), {
		inputs: (dto: OrganisationDto) => ({ since: '2026-12-16', selected: dto.members > 0 })
	});

	island(() => Promise.resolve(Organisation), {
		// @ts-expect-error an unknown input
		inputs: (dto: OrganisationDto) => ({ organization: dto })
	});
	island(() => Promise.resolve(Organisation), {
		// @ts-expect-error a value of the wrong type
		inputs: (dto: OrganisationDto) => ({ count: dto.name })
	});
	island(() => Promise.resolve(Organisation), {
		// @ts-expect-error the template name of an aliased input, not its property name
		inputs: (dto: OrganisationDto) => ({ total: dto.members })
	});
	expect(true).toBe(true);
});

it('loads components as a route does', () => {
	const definition = island(() => import('./types.test').then(() => Organisation));

	expectTypeOf<NonNullable<IslandDefinition['loadComponent']>>()
		.toExtend<NonNullable<Route['loadComponent']>>();
	expectTypeOf<NonNullable<Route['loadComponent']>>()
		.toExtend<NonNullable<IslandDefinition['loadComponent']>>();
	expect(definition.loadComponent).toBeTypeOf('function');
});

