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
package org.apache.wicket.islands;

import org.apache.wicket.Application;
import org.apache.wicket.islands.modules.AngularDevServerModuleLoader;
import org.apache.wicket.islands.modules.IIslandModuleLoader;
import org.apache.wicket.islands.modules.ViteManifest;
import org.apache.wicket.islands.modules.ViteManifestModuleLoader;

/**
 * A build of island modules the application owns next to its own: for example the Angular
 * islands of an application whose other islands are built with Vite. It is added with
 * {@link IslandSettings#addBuild(String, String)}, and its files are served under
 * {@value IslandSettings#BUILD_MOUNT_PATH}{@code /<name>}.
 * <p>
 * The build serves the island types its manifest has an entry for. A build with a
 * {@linkplain ViteManifest#CATCH_ALL catch-all} entry, as the Wicket Islands builder for the
 * Angular CLI writes, also serves every type that no library and no other build has an entry
 * for, the application's own build included. An application can have one such build.
 *
 * @since 12.0.0
 */
public final class IslandBuild
{
	private final String name;

	private final ViteManifestModuleLoader manifestLoader;

	private volatile String devServerUrl;

	private volatile AngularDevServerModuleLoader devServerLoader;

	IslandBuild(String name, ViteManifestModuleLoader manifestLoader)
	{
		this.name = name;
		this.manifestLoader = manifestLoader;
	}

	/**
	 * @return the name of the build, used in the URLs of its files
	 */
	public String getName()
	{
		return name;
	}

	/**
	 * Sets the URL of the Angular CLI dev server, <code>ng serve</code>, to load the build's
	 * islands from when the application runs in development mode. The build then serves every
	 * island type no library and no other build has an entry for: the dev server has no manifest
	 * that names them.
	 * <p>
	 * The page loads the modules from the dev server's origin. The dev server allows any
	 * <code>localhost</code> origin by default; for an application on another host, name its
	 * origin in the <code>headers</code> option of the <code>serve</code> target
	 * ({@code "Access-Control-Allow-Origin": "http://myhost:8080"}). The Content Security Policy
	 * has to allow connections to the dev server, over HTTP and WebSocket, for live reload.
	 *
	 * @param devServerUrl
	 *            the URL of the dev server, {@code null} to always use the build on the classpath
	 * @return {@code this}
	 */
	public IslandBuild setDevServerUrl(String devServerUrl)
	{
		this.devServerUrl = devServerUrl;
		devServerLoader = null;
		return this;
	}

	/**
	 * @return the URL of the dev server, {@code null} if none is set
	 */
	public String getDevServerUrl()
	{
		return devServerUrl;
	}

	/**
	 * @return the loader for the build on the classpath
	 */
	public ViteManifestModuleLoader getManifestModuleLoader()
	{
		return manifestLoader;
	}

	/**
	 * @return the loader of the build's islands: the dev server's in development mode, when one
	 *         is set, otherwise the one of the build on the classpath
	 */
	public IIslandModuleLoader getModuleLoader()
	{
		if (!usesDevServer())
		{
			return manifestLoader;
		}
		AngularDevServerModuleLoader loader = devServerLoader;
		if (loader == null)
		{
			loader = new AngularDevServerModuleLoader(devServerUrl);
			devServerLoader = loader;
		}
		return loader;
	}

	/**
	 * @return whether the build's manifest has an entry for the type
	 */
	boolean names(String islandType)
	{
		if (usesDevServer())
		{
			return false;
		}
		ViteManifest manifest = manifestLoader.getManifest();
		return manifest != null && manifest.findEntry(islandType) != null;
	}

	/**
	 * @return whether the build serves the types nobody names
	 */
	boolean isCatchAll()
	{
		if (usesDevServer())
		{
			return true;
		}
		ViteManifest manifest = manifestLoader.getManifest();
		return manifest != null && manifest.hasCatchAll();
	}

	private boolean usesDevServer()
	{
		return devServerUrl != null && Application.get().usesDevelopmentConfig();
	}
}
