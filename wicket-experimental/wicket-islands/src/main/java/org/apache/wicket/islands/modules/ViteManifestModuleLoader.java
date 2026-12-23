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
import java.net.URL;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

import org.apache.wicket.Application;
import org.apache.wicket.WicketRuntimeException;
import org.apache.wicket.markup.head.CssHeaderItem;
import org.apache.wicket.markup.head.IHeaderResponse;
import org.apache.wicket.markup.head.JavaScriptHeaderItem;
import org.apache.wicket.markup.head.JavaScriptReferenceType;
import org.apache.wicket.request.cycle.RequestCycle;
import org.apache.wicket.request.mapper.parameter.PageParameters;
import org.apache.wicket.request.resource.ResourceReference;
import org.apache.wicket.util.io.Connections;
import org.apache.wicket.util.lang.Args;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Loads island modules from a Vite production build on the classpath.
 * <p>
 * The build's output directory is expected under a base path on the classpath, with Vite's
 * manifest in it. Each island type is an input of the build whose name is the island type; its
 * entry module and style sheets are rendered from the manifest, and served by an
 * {@link IslandAssetResource} mounted under the given reference. A build with a
 * {@linkplain ViteManifest#CATCH_ALL catch-all} entry serves every other type from that entry.
 *
 * @since 12.0.0
 */
public class ViteManifestModuleLoader implements IIslandModuleLoader
{
	private static final Logger LOG = LoggerFactory.getLogger(ViteManifestModuleLoader.class);

	private final String basePath;

	private final String manifestFile;

	private final ResourceReference assets;

	private volatile ViteManifest manifest;

	private volatile Instant manifestModified;

	private volatile boolean manifestMissing;

	private volatile boolean manifestMissingLogged;

	/**
	 * @param basePath
	 *            the classpath location of the build's output directory, ending in a slash
	 * @param manifestFile
	 *            the manifest, relative to the base path
	 * @param assets
	 *            the mounted reference of the {@link IslandAssetResource} serving the files; the
	 *            path of a file is passed as its indexed parameters
	 */
	public ViteManifestModuleLoader(String basePath, String manifestFile, ResourceReference assets)
	{
		this.basePath = Args.notEmpty(basePath, "basePath");
		this.manifestFile = Args.notEmpty(manifestFile, "manifestFile");
		this.assets = Args.notNull(assets, "assets");
	}

	/**
	 * @return the classpath location of the build's output directory
	 */
	public String getBasePath()
	{
		return basePath;
	}

	/**
	 * Reads the manifest once in deployment mode. In development mode it is read again whenever it
	 * changes, so a build made while the application runs is picked up.
	 *
	 * @return the manifest, {@code null} if there is no build on the classpath
	 */
	public ViteManifest getManifest()
	{
		ViteManifest current = readManifest();
		if (current == null && !manifestMissingLogged)
		{
			manifestMissingLogged = true;
			LOG.warn("No Vite manifest at '{}{}' on the classpath: islands are rendered without "
				+ "their JavaScript modules.", basePath, manifestFile);
		}
		return current;
	}

	/**
	 * @param islandType
	 *            an island type
	 * @return whether the build has an entry of its own for the type, not counting a
	 *         {@linkplain ViteManifest#CATCH_ALL catch-all}; {@code false} without a build, which
	 *         is not logged
	 */
	public boolean hasEntry(String islandType)
	{
		ViteManifest current = readManifest();
		return current != null && current.findEntry(islandType) != null;
	}

	private ViteManifest readManifest()
	{
		boolean development = Application.get().usesDevelopmentConfig();
		if (!development && (manifest != null || manifestMissing))
		{
			return manifest;
		}

		URL url = getClassLoader().getResource(basePath + manifestFile);
		if (url == null)
		{
			manifestMissing = true;
			manifest = null;
			return null;
		}
		manifestMissing = false;
		manifestMissingLogged = false;
		try
		{
			Instant modified = development ? Connections.getLastModified(url) : null;
			if (manifest == null || !Objects.equals(modified, manifestModified))
			{
				try (InputStream in = url.openStream())
				{
					manifest = ViteManifest.read(in);
				}
				manifestModified = modified;
			}
		}
		catch (IOException e)
		{
			throw new WicketRuntimeException("Cannot read the Vite manifest at " + url, e);
		}
		return manifest;
	}

	/**
	 * @return the class loader to read the build from
	 */
	protected ClassLoader getClassLoader()
	{
		return Application.get().getApplicationSettings().getClassResolver().getClassLoader();
	}

	@Override
	public void renderHead(String islandType, IHeaderResponse response)
	{
		ViteManifest current = getManifest();
		if (current == null)
		{
			return;
		}

		String key = findEntry(current, islandType);
		for (String css : current.collectCss(key))
		{
			response.render(CssHeaderItem.forReference(assets, toParameters(css), null));
		}
		response.render(JavaScriptHeaderItem
			.forReference(assets, toParameters(current.getChunk(key).file()), null)
			.setType(JavaScriptReferenceType.MODULE));
	}

	@Override
	public void renderGlobalStyles(String islandType, IHeaderResponse response)
	{
		ViteManifest current = getManifest();
		if (current == null)
		{
			return;
		}
		for (String css : globalCss(current, islandType))
		{
			response.render(CssHeaderItem.forReference(assets, toParameters(css), null));
		}
	}

	@Override
	public boolean hasGlobalStyles(String islandType)
	{
		ViteManifest current = getManifest();
		return current != null && !globalCss(current, islandType).isEmpty();
	}

	/**
	 * The URL of the catch-all entry, for a build that has one: such a build registers all its
	 * island types at once.
	 */
	@Override
	public CharSequence getBuildUrl(String islandType)
	{
		ViteManifest current = getManifest();
		if (current == null || !current.hasCatchAll())
		{
			return null;
		}
		String file = current.getChunk(current.findEntry(ViteManifest.CATCH_ALL)).file();
		return RequestCycle.get().urlFor(assets, toParameters(file));
	}

	private List<String> globalCss(ViteManifest current, String islandType)
	{
		List<String> css = current.getChunk(findEntry(current, islandType)).globalCss();
		return css != null ? css : List.of();
	}

	private String findEntry(ViteManifest current, String islandType)
	{
		String key = current.findEntryServing(islandType);
		if (key == null)
		{
			throw new IllegalStateException("The Vite manifest at '" + basePath + manifestFile +
				"' has no entry for island type '" + islandType + "'");
		}
		return key;
	}

	private static PageParameters toParameters(String file)
	{
		PageParameters parameters = new PageParameters();
		String[] segments = file.split("/");
		for (int i = 0; i < segments.length; i++)
		{
			parameters.set(i, segments[i]);
		}
		return parameters;
	}
}
