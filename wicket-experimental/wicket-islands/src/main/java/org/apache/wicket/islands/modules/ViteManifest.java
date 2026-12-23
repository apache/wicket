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

import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import org.apache.wicket.WicketRuntimeException;
import org.apache.wicket.util.lang.Args;

import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * The manifest Vite writes for a production build: a map from source module to the files it was
 * built into.
 * <p>
 * The Wicket Islands builder for the Angular CLI writes the same format, with three additions Vite
 * does not have: an entry named {@value #CATCH_ALL}, which serves every island type of the build
 * (an Angular build has one entry for all its islands), {@link Chunk#globalCss() global style
 * sheets}, and the {@link Chunk#unversioned() files without a content hash in their name}.
 *
 * @see <a href="https://vite.dev/guide/backend-integration">Vite backend integration</a>
 * @since 12.0.0
 */
public final class ViteManifest
{
	/**
	 * One chunk of the build.
	 *
	 * @param file
	 *            the built file, relative to the build's output directory
	 * @param name
	 *            the chunk name; for an entry the key of the build's input
	 * @param isEntry
	 *            whether the chunk is an entry
	 * @param imports
	 *            the manifest keys of the chunks this chunk imports statically
	 * @param css
	 *            the style sheets of this chunk
	 * @param assets
	 *            other files this chunk references
	 * @param globalCss
	 *            the style sheets of an entry that apply to the whole page, rendered only for
	 *            islands that want them; Vite writes none
	 * @param unversioned
	 *            the files of the build whose name does not change with their content, each listed
	 *            in one of the other properties as well; Vite writes none
	 */
	public record Chunk(String file, String name, Boolean isEntry, List<String> imports,
		List<String> css, List<String> assets, List<String> globalCss, List<String> unversioned)
	{
	}

	/**
	 * The name of the entry that serves every island type the build has no entry of its own for.
	 * It cannot be an island type.
	 */
	public static final String CATCH_ALL = "*";

	private static final JsonMapper MAPPER = JsonMapper.builder()
		.disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
		.build();

	private final Map<String, Chunk> chunks;

	private final Set<String> files;

	private final Set<String> unversioned;

	private ViteManifest(Map<String, Chunk> chunks)
	{
		this.chunks = Map.copyOf(chunks);
		files = Collections.unmodifiableSet(collectFiles(chunks));
		unversioned = chunks.values()
			.stream()
			.filter(chunk -> chunk.unversioned() != null)
			.flatMap(chunk -> chunk.unversioned().stream())
			.collect(Collectors.toUnmodifiableSet());
	}

	/**
	 * Reads a manifest.
	 *
	 * @param in
	 *            the manifest's JSON
	 * @return the manifest
	 */
	public static ViteManifest read(InputStream in)
	{
		Args.notNull(in, "in");
		try (in)
		{
			return new ViteManifest(MAPPER.readValue(in, new TypeReference<Map<String, Chunk>>()
			{
			}));
		}
		catch (JacksonException | IOException e)
		{
			throw new WicketRuntimeException("Cannot read the Vite manifest", e);
		}
	}

	/**
	 * Finds the entry chunk built for an input name.
	 *
	 * @param name
	 *            the input name
	 * @return the manifest key of the entry, {@code null} if there is none
	 */
	public String findEntry(String name)
	{
		for (Map.Entry<String, Chunk> entry : chunks.entrySet())
		{
			Chunk chunk = entry.getValue();
			if (Boolean.TRUE.equals(chunk.isEntry()) && name.equals(chunk.name()))
			{
				return entry.getKey();
			}
		}
		return null;
	}

	/**
	 * Finds the entry serving an island type: the type's own entry, otherwise the
	 * {@linkplain #CATCH_ALL catch-all}.
	 *
	 * @param islandType
	 *            the island type
	 * @return the manifest key of the entry, {@code null} if there is none
	 */
	public String findEntryServing(String islandType)
	{
		String key = findEntry(islandType);
		return key != null ? key : findEntry(CATCH_ALL);
	}

	/**
	 * @return whether the build has a {@linkplain #CATCH_ALL catch-all} entry
	 */
	public boolean hasCatchAll()
	{
		return findEntry(CATCH_ALL) != null;
	}

	/**
	 * @return the input names of the build's entries, {@value #CATCH_ALL} included
	 */
	public Set<String> getEntryNames()
	{
		Set<String> names = new TreeSet<>();
		for (Chunk chunk : chunks.values())
		{
			if (Boolean.TRUE.equals(chunk.isEntry()) && chunk.name() != null)
			{
				names.add(chunk.name());
			}
		}
		return names;
	}

	/**
	 * @param key
	 *            a manifest key
	 * @return the chunk, {@code null} if there is none
	 */
	public Chunk getChunk(String key)
	{
		return chunks.get(key);
	}

	/**
	 * Collects the style sheets of a chunk and of every chunk it imports, transitively, in
	 * dependency order.
	 *
	 * @param key
	 *            the manifest key of the chunk
	 * @return the style sheet files
	 */
	public Set<String> collectCss(String key)
	{
		Set<String> css = new LinkedHashSet<>();
		collectCss(key, new HashSet<>(), css);
		return css;
	}

	private void collectCss(String key, Set<String> visited, Set<String> css)
	{
		Chunk chunk = chunks.get(key);
		if (chunk == null || !visited.add(key))
		{
			return;
		}
		if (chunk.imports() != null)
		{
			for (String imported : chunk.imports())
			{
				collectCss(imported, visited, css);
			}
		}
		if (chunk.css() != null)
		{
			css.addAll(chunk.css());
		}
	}

	/**
	 * @return every file the build produced, relative to its output directory
	 */
	public Set<String> getFiles()
	{
		return files;
	}

	/**
	 * @param file
	 *            a file of the build, relative to its output directory
	 * @return whether the file's name changes with its content, so that it can be cached for good
	 */
	public boolean isVersioned(String file)
	{
		return !unversioned.contains(file);
	}

	private static Set<String> collectFiles(Map<String, Chunk> chunks)
	{
		Set<String> files = new HashSet<>();
		for (Chunk chunk : chunks.values())
		{
			if (chunk.file() != null)
			{
				files.add(chunk.file());
			}
			if (chunk.css() != null)
			{
				files.addAll(chunk.css());
			}
			if (chunk.assets() != null)
			{
				files.addAll(chunk.assets());
			}
			if (chunk.globalCss() != null)
			{
				files.addAll(chunk.globalCss());
			}
		}
		return files;
	}
}
