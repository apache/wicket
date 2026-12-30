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
package org.apache.wicket.islands.modules;

import org.apache.wicket.markup.head.IHeaderResponse;

/**
 * Contributes the client-side module of an island type to the page header.
 *
 * @since 12.0.0
 */
public interface IIslandModuleLoader
{
	/**
	 * Renders whatever the browser needs to load the module for an island type.
	 *
	 * @param islandType
	 *            the island type
	 * @param response
	 *            the header response to render to
	 */
	void renderHead(String islandType, IHeaderResponse response);

	/**
	 * Renders the style sheets of the island type's build that apply to the whole page, for an
	 * island that {@linkplain org.apache.wicket.islands.Island#setGlobalStyles(boolean) wants
	 * them}. They are rendered before the island's own module and style sheets. None by default.
	 *
	 * @param islandType
	 *            the island type
	 * @param response
	 *            the header response to render to
	 */
	default void renderGlobalStyles(String islandType, IHeaderResponse response)
	{
	}

	/**
	 * @param islandType
	 *            the island type
	 * @return whether {@link #renderGlobalStyles(String, IHeaderResponse)} renders anything for
	 *         the type; {@code false} by default
	 */
	default boolean hasGlobalStyles(String islandType)
	{
		return false;
	}

	/**
	 * The URL of a module in the root directory of the build serving the island type, for a build
	 * that tells the runtime when all its island types are registered, as an Angular build does.
	 * The runtime then reports an island routed to that build whose type it never registered,
	 * which would otherwise stay empty without a word. Only the directory of the URL counts.
	 *
	 * @param islandType
	 *            the island type
	 * @return the URL, rendered as Wicket renders resource URLs; {@code null}, the default, for a
	 *         build that registers its types one by one
	 */
	default CharSequence getBuildUrl(String islandType)
	{
		return null;
	}
}
