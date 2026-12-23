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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.apache.wicket.RuntimeConfigurationType;
import org.apache.wicket.islands.modules.ViteManifestModuleLoader;
import org.apache.wicket.request.resource.PackageResourceReference;
import org.junit.jupiter.api.Test;

/**
 * Islands in deployment mode.
 */
class IslandDeploymentModeTest extends IslandTestCase
{
	@Override
	protected RuntimeConfigurationType configurationType()
	{
		return RuntimeConfigurationType.DEPLOYMENT;
	}

	@Test
	@SuppressWarnings("unchecked")
	void failingHandlerDoesNotRevealDetails()
	{
		tester.startPage(IslandTestPage.class);

		Map<String, Object> error = error(call("boom", "1", null));

		assertEquals("error", error.get("kind"));
		assertFalse(((List<String>)error.get("messages")).get(0).contains("secret detail"));
	}

	@Test
	void loadsABuildFromTheClasspathWhateverItsDevServer()
	{
		IslandBuild angular = IslandSettings.get()
			.addBuild("angular", "org/apache/wicket/islands/testangular/", "manifest.json")
			.setDevServerUrl("http://localhost:4200");

		assertSame(angular.getManifestModuleLoader(),
			IslandSettings.get().getModuleLoader("screen-list"));
	}

	@Test
	void looksForAMissingManifestOnce()
	{
		AtomicInteger lookups = new AtomicInteger();
		ViteManifestModuleLoader loader = new ViteManifestModuleLoader("missing/", "manifest.json",
			new PackageResourceReference(IslandDeploymentModeTest.class, "missing"))
		{
			@Override
			protected ClassLoader getClassLoader()
			{
				lookups.incrementAndGet();
				return super.getClassLoader();
			}
		};

		assertFalse(loader.hasEntry("test-island"));
		assertFalse(loader.hasEntry("test-island"));
		assertNull(loader.getManifest());

		assertEquals(1, lookups.get());
	}
}
