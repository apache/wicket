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

import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Pattern;

import org.apache.wicket.Application;
import org.apache.wicket.MetaDataKey;
import org.apache.wicket.ajax.AbstractDefaultAjaxBehavior;
import org.apache.wicket.ajax.AjaxRequestTarget;
import org.apache.wicket.ajax.attributes.AjaxRequestAttributes;
import org.apache.wicket.islands.modules.IIslandModuleLoader;
import org.apache.wicket.islands.modules.IslandAssetResource;
import org.apache.wicket.islands.modules.ViteManifest;
import org.apache.wicket.islands.modules.ViteDevServerModuleLoader;
import org.apache.wicket.islands.modules.ViteManifestModuleLoader;
import org.apache.wicket.islands.serializer.IIslandSerializer;
import org.apache.wicket.islands.serializer.IslandSerializationException;
import org.apache.wicket.islands.serializer.JacksonIslandSerializer;
import org.apache.wicket.protocol.http.WebApplication;
import org.apache.wicket.request.resource.IResource;
import org.apache.wicket.request.resource.ResourceReference;
import org.apache.wicket.util.lang.Args;

/**
 * Application-wide settings for islands. Install them once, in
 * {@link WebApplication#init()}:
 *
 * <pre>
 * IslandSettings.install(this).setDevServerUrl("http://localhost:5173");
 * </pre>
 *
 * @since 12.0.0
 */
public class IslandSettings
{
	/**
	 * The default classpath location of the Vite build.
	 */
	public static final String DEFAULT_BASE_PATH = "META-INF/wicket-islands/";

	/**
	 * The default location of the Vite manifest, relative to the base path.
	 */
	public static final String DEFAULT_MANIFEST_FILE = ".vite/manifest.json";

	/**
	 * The path the built files are served under.
	 */
	public static final String MOUNT_PATH = "wicket-islands";

	/**
	 * The path the files of a library are served under, followed by the library's name.
	 */
	public static final String LIBRARY_MOUNT_PATH = "wicket-islands-library";

	/**
	 * The path the files of a {@linkplain #addBuild(String, String) build} are served under,
	 * followed by the build's name.
	 */
	public static final String BUILD_MOUNT_PATH = "wicket-islands-build";

	/**
	 * The path page-less endpoints are served under.
	 */
	public static final String ENDPOINT_PATH = "wicket-islands-call";

	private static final Pattern LIBRARY_NAME = Pattern.compile("[A-Za-z0-9_-]+");

	/**
	 * The names of the page properties every page with islands has.
	 */
	static final Set<String> STANDARD_PAGE_PROPERTIES = Set.of("contextPath", "filterPath",
		"locale", "development");

	private static final MetaDataKey<IslandSettings> KEY = new MetaDataKey<>()
	{
		private static final long serialVersionUID = 1L;
	};

	private IIslandSerializer serializer = new JacksonIslandSerializer();

	private String basePath = DEFAULT_BASE_PATH;

	private String manifestFile = DEFAULT_MANIFEST_FILE;

	private String devServerUrl;

	private IIslandModuleLoader moduleLoader;

	private volatile ViteManifestModuleLoader manifestModuleLoader;

	private ResourceReference assets;

	private ResourceReference endpoints;

	private final PagelessEndpoints pagelessEndpoints = new PagelessEndpoints();

	private IIslandHandleStore handleStore = new SessionHandleStore();

	private WebApplication application;

	private final Map<String, ViteManifestModuleLoader> libraries = new ConcurrentHashMap<>();

	private final Map<String, String> libraryTypes = new ConcurrentHashMap<>();

	private final List<IslandBuild> builds = new CopyOnWriteArrayList<>();

	private final SortedMap<String, Object> pageProperties = new ConcurrentSkipListMap<>();

	/**
	 * Installs the settings in an application, mounts the resource serving the built files,
	 * registers the listener that answers island calls failing before they reach their island, and
	 * makes Ajax behaviors on a {@link FormIsland} send the hidden input holding its value. When the
	 * settings are installed already, returns them unchanged, so a library can install them from
	 * its {@link org.apache.wicket.IInitializer} as well as the application in its {@code init()}.
	 *
	 * @param application
	 *            the application
	 * @return the settings, for further configuration
	 */
	public static IslandSettings install(WebApplication application)
	{
		Args.notNull(application, "application");

		IslandSettings installed = application.getMetaData(KEY);
		if (installed != null)
		{
			return installed;
		}
		IslandSettings settings = new IslandSettings();
		settings.application = application;
		settings.assets = new ResourceReference(IslandSettings.class, "assets")
		{
			private static final long serialVersionUID = 1L;

			@Override
			public IResource getResource()
			{
				return new IslandAssetResource(settings::getManifestModuleLoader);
			}
		};
		settings.endpoints = new ResourceReference(IslandSettings.class, "endpoints")
		{
			private static final long serialVersionUID = 1L;

			@Override
			public IResource getResource()
			{
				return new PagelessEndpointResource();
			}
		};
		application.setMetaData(KEY, settings);
		application.mountResource(MOUNT_PATH, settings.assets);
		application.mountResource(ENDPOINT_PATH, settings.endpoints);
		application.getRequestCycleListeners().add(new IslandCallFailureListener());
		application.getAjaxRequestTargetListeners().add(new AjaxRequestTarget.IListener()
		{
			@Override
			public void updateAjaxAttributes(AbstractDefaultAjaxBehavior behavior,
				AjaxRequestAttributes attributes)
			{
				if (behavior.getComponent() instanceof FormIsland)
				{
					attributes.setSerializeRecursively(true);
				}
			}
		});
		return settings;
	}

	/**
	 * @return the settings of the current application
	 * @throws IllegalStateException
	 *             if they have not been installed
	 */
	public static IslandSettings get()
	{
		IslandSettings settings = Application.get().getMetaData(KEY);
		if (settings == null)
		{
			throw new IllegalStateException(
				"Islands are not installed: call IslandSettings.install(this) in Application#init()");
		}
		return settings;
	}

	/**
	 * Adds an entry to the properties of every page with islands, which the peers read with
	 * {@code pageProperties()}, next to the standard ones: {@code contextPath},
	 * {@code filterPath}, {@code locale} and {@code development}. The value is written by the
	 * island serializer when a page renders, and has to be one it can write, which is checked
	 * here: the default serializer writes records, collections, maps, arrays, enums and single
	 * values such as strings, numbers and dates, and refuses any other class.
	 * <p>
	 * <strong>Page properties are public</strong>, like props: they are written into the page,
	 * where the user can read them. Never put a secret in them, such as a token or a key.
	 *
	 * @param name
	 *            the name of the property, other than a standard one
	 * @param value
	 *            the value, or {@code null} to remove the property
	 * @return this
	 * @throws IllegalArgumentException
	 *             if the name is a standard one, or the island serializer cannot write the value
	 */
	public IslandSettings setPageProperty(String name, Object value)
	{
		Args.notEmpty(name, "name");
		if (STANDARD_PAGE_PROPERTIES.contains(name))
		{
			throw new IllegalArgumentException(
				"The page property '" + name + "' is a standard one, which islands set themselves");
		}
		if (value == null)
		{
			pageProperties.remove(name);
		}
		else
		{
			checkPageProperty(serializer, name, value);
			pageProperties.put(name, value);
		}
		return this;
	}

	private static void checkPageProperty(IIslandSerializer serializer, String name, Object value)
	{
		try
		{
			serializer.toJson(value);
		}
		catch (IslandSerializationException e)
		{
			throw new IllegalArgumentException("The page property '" + name +
				"' cannot be written by the island serializer: " + e.getMessage(), e);
		}
	}

	/**
	 * @return the page properties the application added, by name
	 */
	Map<String, Object> getPageProperties()
	{
		return pageProperties;
	}

	/**
	 * @return the page-less endpoints of the application
	 */
	public PagelessEndpoints getPagelessEndpoints()
	{
		return pagelessEndpoints;
	}

	/**
	 * @return the store of the handles islands issue for page-less calls, by default a
	 *         {@link SessionHandleStore}
	 */
	public IIslandHandleStore getHandleStore()
	{
		return handleStore;
	}

	/**
	 * @param handleStore
	 *            the store of the handles islands issue for page-less calls
	 * @return {@code this}
	 */
	public IslandSettings setHandleStore(IIslandHandleStore handleStore)
	{
		this.handleStore = Args.notNull(handleStore, "handleStore");
		return this;
	}

	ResourceReference getEndpointReference()
	{
		return endpoints;
	}

	/**
	 * @return the serializer for props, call payloads and results
	 */
	public IIslandSerializer getSerializer()
	{
		return serializer;
	}

	/**
	 * @param serializer
	 *            the serializer for props, call payloads and results
	 * @return {@code this}
	 * @throws IllegalArgumentException
	 *             if the serializer cannot write a page property that has been set
	 */
	public IslandSettings setSerializer(IIslandSerializer serializer)
	{
		Args.notNull(serializer, "serializer");
		pageProperties.forEach((name, value) -> checkPageProperty(serializer, name, value));
		this.serializer = serializer;
		return this;
	}

	/**
	 * @param basePath
	 *            the classpath location of the Vite build; a missing trailing slash is added
	 * @return {@code this}
	 */
	public IslandSettings setBasePath(String basePath)
	{
		this.basePath = directory(Args.notEmpty(basePath, "basePath"));
		manifestModuleLoader = null;
		return this;
	}

	/**
	 * @param manifestFile
	 *            the location of the Vite manifest, relative to the base path
	 * @return {@code this}
	 */
	public IslandSettings setManifestFile(String manifestFile)
	{
		this.manifestFile = Args.notEmpty(manifestFile, "manifestFile");
		manifestModuleLoader = null;
		return this;
	}

	/**
	 * Sets the URL of a Vite dev server to load island modules from. It is only used when the
	 * application runs in development mode.
	 *
	 * @param devServerUrl
	 *            the dev server's URL, {@code null} to always use the build on the classpath
	 * @return {@code this}
	 */
	public IslandSettings setDevServerUrl(String devServerUrl)
	{
		this.devServerUrl = devServerUrl;
		return this;
	}

	/**
	 * Replaces the loader of the application's own islands. Islands of a type a
	 * {@linkplain #addLibrary(String, String) library} provides keep loading from the library.
	 *
	 * @param moduleLoader
	 *            a loader to use instead of the default, {@code null} for the default
	 * @return {@code this}
	 */
	public IslandSettings setModuleLoader(IIslandModuleLoader moduleLoader)
	{
		this.moduleLoader = moduleLoader;
		return this;
	}

	/**
	 * Finds the loader of an island type: the loader of the library providing the type; otherwise
	 * of the {@linkplain #addBuild(String, String) build} whose manifest has an entry for it;
	 * otherwise the application's own loader, see {@link #getModuleLoader()}, if its build has an
	 * entry for it; otherwise the loader of the build serving all other types, if there is one;
	 * otherwise the application's own loader.
	 * <p>
	 * The entries of the application's own build are read from its manifest on the classpath,
	 * also while its modules come from a Vite dev server. An application that combines a Vite dev
	 * server with a build serving all other types therefore needs a build of its own islands on
	 * the classpath, so that their types are known.
	 *
	 * @param islandType
	 *            an island type
	 * @return the loader
	 * @throws IllegalStateException
	 *             if more than one build serves all other types
	 */
	public IIslandModuleLoader getModuleLoader(String islandType)
	{
		String library = libraryTypes.get(islandType);
		if (library != null)
		{
			return libraries.get(library);
		}
		for (IslandBuild build : builds)
		{
			if (build.names(islandType))
			{
				return build.getModuleLoader();
			}
		}
		IIslandModuleLoader own = getModuleLoader();
		IslandBuild catchAll = findCatchAll();
		if (catchAll == null || getManifestModuleLoader().hasEntry(islandType))
		{
			return own;
		}
		return catchAll.getModuleLoader();
	}

	private IslandBuild findCatchAll()
	{
		IslandBuild found = null;
		for (IslandBuild build : builds)
		{
			if (build.isCatchAll())
			{
				if (found != null)
				{
					throw new IllegalStateException("The island builds '" + found.getName() +
						"' and '" + build.getName() + "' both serve all island types that no " +
						"other build names: an application can have only one such build.");
				}
				found = build;
			}
		}
		return found;
	}

	/**
	 * Adds a build of island modules the application owns next to its own, such as the Angular
	 * islands of an application whose other islands are built with Vite. Its files are served
	 * under {@value #BUILD_MOUNT_PATH}{@code /<name>}. The build may have a catch-all entry, as
	 * the Wicket Islands builder for the Angular CLI writes: it then serves every island type no
	 * library and no other build names. Unlike a library's, the build's manifest is read when an
	 * island needs it, so it need not exist yet when the application starts.
	 *
	 * <pre>
	 * IslandSettings.install(this)
	 * 	.addBuild("angular", "META-INF/wicket-islands-angular/browser")
	 * 	.setDevServerUrl("http://localhost:4200");
	 * </pre>
	 * <p>
	 * The Angular CLI writes the files of the browser into the subdirectory {@code browser} of
	 * its output path, which is the build's base path.
	 *
	 * @param name
	 *            the name of the build, used in the URLs of its files: letters, digits, '-' and
	 *            '_'
	 * @param basePath
	 *            the classpath location of the build's output directory, with the manifest in
	 *            {@value #DEFAULT_MANIFEST_FILE}; a missing trailing slash is added
	 * @return the build, for further configuration
	 * @throws IllegalArgumentException
	 *             if the name is invalid, or another build has it
	 * @see IslandBuild
	 */
	public IslandBuild addBuild(String name, String basePath)
	{
		return addBuild(name, basePath, DEFAULT_MANIFEST_FILE);
	}

	/**
	 * Adds a build whose manifest is not in the default location.
	 *
	 * @param name
	 *            the name of the build, used in the URLs of its files: letters, digits, '-' and
	 *            '_'
	 * @param basePath
	 *            the classpath location of the build's output directory; a missing trailing slash
	 *            is added
	 * @param manifestFile
	 *            the location of the manifest, relative to the base path
	 * @return the build, for further configuration
	 * @see #addBuild(String, String)
	 */
	public synchronized IslandBuild addBuild(String name, String basePath, String manifestFile)
	{
		Args.notEmpty(name, "name");
		String directory = directory(Args.notEmpty(basePath, "basePath"));
		Args.notEmpty(manifestFile, "manifestFile");
		if (!LIBRARY_NAME.matcher(name).matches())
		{
			throw new IllegalArgumentException(
				"Invalid island build name '" + name + "': use letters, digits, '-' and '_'.");
		}
		for (IslandBuild build : builds)
		{
			if (build.getName().equals(name))
			{
				throw new IllegalArgumentException(
					"The island build '" + name + "' is added already");
			}
		}

		ResourceReference files = new ResourceReference(IslandSettings.class, "build-" + name)
		{
			private static final long serialVersionUID = 1L;

			@Override
			public IResource getResource()
			{
				return new IslandAssetResource(() -> findBuild(name).getManifestModuleLoader());
			}
		};
		IslandBuild build = new IslandBuild(name,
			new ViteManifestModuleLoader(directory, manifestFile, files));
		builds.add(build);
		application.mountResource(BUILD_MOUNT_PATH + "/" + name, files);
		return build;
	}

	private IslandBuild findBuild(String name)
	{
		for (IslandBuild build : builds)
		{
			if (build.getName().equals(name))
			{
				return build;
			}
		}
		throw new IllegalStateException("No island build '" + name + "'");
	}

	/**
	 * @return the loader of the application's own islands: the configured loader; otherwise the
	 *         dev server loader when a dev server is set and the application runs in development
	 *         mode; otherwise the loader for the build on the classpath
	 */
	public IIslandModuleLoader getModuleLoader()
	{
		if (moduleLoader != null)
		{
			return moduleLoader;
		}
		if (devServerUrl != null && Application.get().usesDevelopmentConfig())
		{
			return new ViteDevServerModuleLoader(devServerUrl);
		}
		return getManifestModuleLoader();
	}

	/**
	 * @return the loader for the build on the classpath
	 */
	public ViteManifestModuleLoader getManifestModuleLoader()
	{
		ViteManifestModuleLoader loader = manifestModuleLoader;
		if (loader == null)
		{
			loader = new ViteManifestModuleLoader(basePath, manifestFile, assets);
			manifestModuleLoader = loader;
		}
		return loader;
	}

	/**
	 * Adds a library of prebuilt islands: a Vite build of island modules on the classpath, made
	 * with the Wicket Islands Vite plugin and shipped in the jar of the library, so that an
	 * application uses its island components without a frontend build of its own.
	 * <p>
	 * Every entry of the build's manifest is an island type of the library. Islands of these types
	 * load their modules from the library's build, in development mode too; islands of any other
	 * type from the application's own build or dev server, so both can be used on one page. The
	 * files of the build are served under {@value #LIBRARY_MOUNT_PATH}{@code /<name>}.
	 * <p>
	 * A build contains everything its modules import, the framework and the islands runtime among
	 * them, so a page with islands from several builds loads a copy of the framework for each. The
	 * islands still work side by side, since each is mounted as a root of its own; they share the
	 * client stores and the invalidations of the server, but not the context of a framework or the
	 * query cache of an adapter. A build made against another {@link Island#PROTOCOL protocol}
	 * than this module's is refused by the runtime: its islands are not mounted, and the browser
	 * console says why.
	 * <p>
	 * Island types are global, so a library should prefix its types with its name. An island type
	 * of a library takes precedence over the application's own: when the application's build has
	 * an entry of the same name, its islands of that type load the library's module, without a
	 * warning. A library adds itself from an {@link org.apache.wicket.IInitializer}, which runs
	 * before the application's {@code init()}:
	 *
	 * <pre>
	 * public void init(Application application)
	 * {
	 * 	IslandSettings.install((WebApplication)application)
	 * 		.addLibrary("charts", "META-INF/charts-islands/");
	 * }
	 * </pre>
	 *
	 * @param name
	 *            the name of the library, used in the URLs of its files: letters, digits, '-' and
	 *            '_'
	 * @param basePath
	 *            the classpath location of the build's output directory, with the manifest in
	 *            {@value #DEFAULT_MANIFEST_FILE}; a missing trailing slash is added
	 * @return {@code this}
	 * @throws IllegalArgumentException
	 *             if the name is invalid, or another library has it
	 * @throws IllegalStateException
	 *             if the build has no manifest, has a catch-all entry, or another library provides
	 *             one of its island types
	 */
	public IslandSettings addLibrary(String name, String basePath)
	{
		return addLibrary(name, basePath, DEFAULT_MANIFEST_FILE);
	}

	/**
	 * Adds a library of prebuilt islands whose manifest is not in the default location.
	 *
	 * @param name
	 *            the name of the library, used in the URLs of its files: letters, digits, '-' and
	 *            '_'
	 * @param basePath
	 *            the classpath location of the build's output directory; a missing trailing slash
	 *            is added
	 * @param manifestFile
	 *            the location of the manifest, relative to the base path
	 * @return {@code this}
	 * @see #addLibrary(String, String)
	 */
	public synchronized IslandSettings addLibrary(String name, String basePath,
		String manifestFile)
	{
		Args.notEmpty(name, "name");
		String directory = directory(Args.notEmpty(basePath, "basePath"));
		Args.notEmpty(manifestFile, "manifestFile");
		if (!LIBRARY_NAME.matcher(name).matches())
		{
			throw new IllegalArgumentException(
				"Invalid island library name '" + name + "': use letters, digits, '-' and '_'.");
		}
		if (libraries.containsKey(name))
		{
			throw new IllegalArgumentException(
				"The island library '" + name + "' is added already");
		}

		Set<String> types = readLibraryTypes(name, directory + manifestFile);
		for (String type : types)
		{
			String other = libraryTypes.get(type);
			if (other != null)
			{
				throw new IllegalStateException("The island type '" + type + "' of library '" +
					name + "' is provided by library '" + other + "' already");
			}
		}

		ResourceReference files = new ResourceReference(IslandSettings.class, "library-" + name)
		{
			private static final long serialVersionUID = 1L;

			@Override
			public IResource getResource()
			{
				return new IslandAssetResource(() -> libraries.get(name));
			}
		};
		libraries.put(name, new ViteManifestModuleLoader(directory, manifestFile, files));
		types.forEach(type -> libraryTypes.put(type, name));
		application.mountResource(LIBRARY_MOUNT_PATH + "/" + name, files);
		return this;
	}

	private static String directory(String path)
	{
		return path.endsWith("/") ? path : path + "/";
	}

	private Set<String> readLibraryTypes(String name, String manifest)
	{
		ClassLoader classLoader = application.getApplicationSettings()
			.getClassResolver()
			.getClassLoader();
		InputStream in = classLoader.getResourceAsStream(manifest);
		if (in == null)
		{
			throw new IllegalStateException(
				"No Vite manifest at '" + manifest + "' on the classpath for island library '" +
					name + "'");
		}
		ViteManifest read = ViteManifest.read(in);
		if (read.hasCatchAll())
		{
			throw new IllegalStateException("The Vite manifest at '" + manifest +
				"' of island library '" + name + "' has a catch-all entry '" +
				ViteManifest.CATCH_ALL + "': a library has to name the island types it provides.");
		}
		return read.getEntryNames();
	}
}
