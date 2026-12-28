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

const SELECTOR_PAGE = 'meta[name="wicket-islands-page"]';

/**
 * What the server says about the page the islands are on. Everything here is in the page source,
 * so it is public, like props.
 */
export interface PageProperties {
	/**
	 * The context path of the web application, such as `/shop`; empty at the root.
	 */
	readonly contextPath?: string;

	/**
	 * The path Wicket's filter is mapped to within the context, such as `/app`; empty when it is
	 * mapped to the root of the context.
	 */
	readonly filterPath?: string;

	/**
	 * The locale of the page, as a BCP 47 language tag such as `nl-NL`.
	 */
	readonly locale?: string;

	/**
	 * Whether the application runs in development mode.
	 */
	readonly development?: boolean;

	/**
	 * The entries the application adds, by name.
	 */
	readonly [name: string]: unknown;
}

/**
 * The properties of the page, which Wicket renders for every page with islands; empty when there
 * are none.
 */
export function pageProperties(): PageProperties {
	const content = document.querySelector<HTMLMetaElement>(SELECTOR_PAGE)?.content;
	if (!content) {
		return {};
	}
	try {
		return JSON.parse(content) as PageProperties;
	} catch (e) {
		console.error('Wicket Islands: cannot read the page properties', e);
		return {};
	}
}

/**
 * The locale of the page as a BCP 47 language tag, or undefined when the page has none.
 */
export function pageLocale(): string | undefined {
	return pageProperties().locale;
}
