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

import java.nio.file.Path;
import java.util.List;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.xpath.XPathFactory;

import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The npm packages of Wicket Islands are released with Wicket and have the version of this module.
 */
class NpmPackagesTest
{
	@Test
	void packagesHaveTheVersionOfTheModule() throws Exception
	{
		String version = moduleVersion();
		for (String name : List.of("runtime", "angular", "angular-builder", "react", "svelte",
			"vite-plugin"))
		{
			JsonNode manifest = new JsonMapper().readTree(
				Path.of("npm/packages", name, "package.json").toFile());

			assertEquals(version, manifest.get("version").asString(), name);
			JsonNode runtime = manifest.path("peerDependencies").get("@apache-wicket/islands");
			if (runtime != null)
			{
				assertEquals(version, runtime.asString(), name);
			}
		}
	}

	private static String moduleVersion() throws Exception
	{
		Document pom = DocumentBuilderFactory.newInstance()
			.newDocumentBuilder()
			.parse(Path.of("pom.xml").toFile());
		return XPathFactory.newInstance().newXPath().evaluate("/project/version", pom);
	}
}
