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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.wicket.ajax.AjaxRequestTarget;
import org.apache.wicket.ajax.markup.html.AjaxLink;
import org.apache.wicket.markup.head.PriorityFirstComparator;
import org.apache.wicket.model.Model;
import org.junit.jupiter.api.Test;

/**
 * Builds the application adds next to its own, and the one of them serving every type that no
 * other build names.
 */
class IslandBuildTest extends IslandTestCase
{
	private static final String ANGULAR = "org/apache/wicket/islands/testangular/";

	private static final String LIBRARY = "org/apache/wicket/islands/testlibrary/";

	private static final Pattern BUILD_ATTRIBUTE = Pattern.compile(
		Island.ATTR_BUILD + "=\"([^\"]*)\"");

	private IslandBuild angular;

	@Override
	protected void configureIslands(IslandSettings settings)
	{
		super.configureIslands(settings);
		angular = settings.addBuild("angular", ANGULAR, "manifest.json");
	}

	@Test
	void routesTypesNobodyNamesToTheCatchAll()
	{
		IslandSettings settings = IslandSettings.get();

		assertSame(angular.getManifestModuleLoader(), settings.getModuleLoader("screen-list"));
		assertSame(angular.getManifestModuleLoader(), settings.getModuleLoader("screen-edit"));
	}

	@Test
	void keepsTheTypesOfTheApplicationsOwnBuildThere()
	{
		IslandSettings settings = IslandSettings.get();

		assertSame(settings.getModuleLoader(), settings.getModuleLoader("test-island"));
	}

	@Test
	void routesATypeToTheBuildNamingItRatherThanToTheCatchAll()
	{
		IslandSettings settings = IslandSettings.get();
		IslandBuild charts = settings.addBuild("charts", LIBRARY, "manifest.json");

		assertSame(charts.getManifestModuleLoader(), settings.getModuleLoader("charts-bar"));
		assertSame(angular.getManifestModuleLoader(), settings.getModuleLoader("screen-list"));
	}

	@Test
	void routesATypeOfALibraryToTheLibraryRatherThanToABuild()
	{
		IslandSettings settings = IslandSettings.get();
		IslandBuild charts = settings.addBuild("charts", LIBRARY, "manifest.json");
		settings.addLibrary("charts", LIBRARY, "manifest.json");

		assertFalse(settings.getModuleLoader("charts-bar") == charts.getManifestModuleLoader());
		assertFalse(settings.getModuleLoader("charts-bar") == settings.getModuleLoader());
	}

	@Test
	void refusesASecondBuildServingAllTypes()
	{
		IslandSettings settings = IslandSettings.get();
		settings.addBuild("angular2", ANGULAR, "manifest.json");

		IllegalStateException e = assertThrows(IllegalStateException.class,
			() -> settings.getModuleLoader("screen-list"));

		assertTrue(e.getMessage().contains("'angular' and 'angular2'"), e.getMessage());
	}

	@Test
	void refusesASecondBuildWithTheSameName()
	{
		IslandSettings settings = IslandSettings.get();

		assertThrows(IllegalArgumentException.class,
			() -> settings.addBuild("angular", LIBRARY, "manifest.json"));
	}

	@Test
	void refusesALibraryWithACatchAll()
	{
		IslandSettings settings = IslandSettings.get();

		IllegalStateException e = assertThrows(IllegalStateException.class,
			() -> settings.addLibrary("screens", ANGULAR, "manifest.json"));

		assertTrue(e.getMessage().contains("catch-all"), e.getMessage());
	}

	@Test
	void rendersTheCatchAllEntryWithTheGlobalStyles()
	{
		tester.startPage(new IslandsPage("", new Island<>("screen", "screen-list", Model.of(1))));

		String response = tester.getLastResponseAsString();
		String module = module(response);
		assertTrue(module.endsWith("/wicket-islands-build/angular/islands-3fa9.js"), module);
		assertTrue(response.contains("<link rel=\"stylesheet\" type=\"text/css\" href=\"" +
			module.replace("islands-3fa9.js", "styles-91c2.css") + "\""), response);
		assertEquals(module, buildAttribute(response));
		assertTrue(response.contains(Island.ATTR_GLOBAL_STYLES + "=\"\""), response);
	}

	@Test
	void leavesTheGlobalStylesOutForAnIslandThatDoesNotWantThem()
	{
		tester.startPage(new IslandsPage("",
			new Island<>("field", "date-range", Model.of(1)).setGlobalStyles(false)));

		String response = tester.getLastResponseAsString();
		assertFalse(response.contains("styles-91c2.css"), response);
		assertFalse(response.contains(Island.ATTR_GLOBAL_STYLES), response);
		assertEquals(module(response), buildAttribute(response));
	}

	@Test
	void rendersTheGlobalStylesOnceForAnyIslandThatWantsThem()
	{
		tester.startPage(new IslandsPage("",
			new Island<>("field", "date-range", Model.of(1)).setGlobalStyles(false),
			new Island<>("screen", "screen-list", Model.of(2))));

		String response = tester.getLastResponseAsString();
		assertEquals(1, count(response, "styles-91c2.css\""));
		assertEquals(1, count(response, Island.ATTR_GLOBAL_STYLES));
	}

	@Test
	void rendersNoBuildAttributeAndNoGlobalStylesForAViteBuild()
	{
		tester.startPage(new IslandsPage("", new Island<>("own", "test-island", Model.of(1))));

		String response = tester.getLastResponseAsString();
		assertFalse(response.contains(Island.ATTR_BUILD), response);
		assertFalse(response.contains(Island.ATTR_GLOBAL_STYLES), response);
	}

	@Test
	void loadsTheCatchAllEntryOnceForIslandsOfSeveralTypes()
	{
		tester.startPage(new IslandsPage("", new Island<>("list", "screen-list", Model.of(1)),
			new Island<>("edit", "screen-edit", Model.of(2))));

		assertEquals(1, count(tester.getLastResponseAsString(), "islands-3fa9.js\"></script>"));
	}

	@Test
	void rendersTheCatchAllEntryWithTheSameUrlForAnIslandAddedByAjax()
	{
		IslandsPage page = new IslandsPage("", new Island<>("list", "screen-list", Model.of(1)));
		AjaxLink<Void> add = new AjaxLink<>("add")
		{
			private static final long serialVersionUID = 1L;

			@Override
			public void onClick(AjaxRequestTarget target)
			{
				Island<Integer> edit = new Island<>("list", "screen-edit", Model.of(2));
				getPage().replace(edit);
				target.add(edit);
			}
		};
		page.add(add.setOutputMarkupId(true));
		tester.startPage(page);
		String module = module(tester.getLastResponseAsString());

		tester.executeAjaxEvent(add, "click");

		String response = tester.getLastResponseAsString();
		assertTrue(response.contains("src=\"" + module + "\""), response);
		assertEquals(module, buildAttribute(response));
	}

	@Test
	void rendersTheGlobalStylesBeforeThePagesOwnStyleSheetsByDefault()
	{
		tester.startPage(new IslandsPage(
			"<link rel=\"stylesheet\" type=\"text/css\" href=\"page.css\"/>",
			new Island<>("screen", "screen-list", Model.of(1))));

		String response = tester.getLastResponseAsString();
		assertTrue(response.indexOf("styles-91c2.css") < response.indexOf("page.css"), response);
	}

	@Test
	void rendersTheGlobalStylesAfterThePagesOwnStyleSheetsWhenThePageComesFirst()
	{
		tester.getApplication()
			.getResourceSettings()
			.setHeaderItemComparator(new PriorityFirstComparator(true));

		tester.startPage(new IslandsPage(
			"<link rel=\"stylesheet\" type=\"text/css\" href=\"page.css\"/>",
			new Island<>("screen", "screen-list", Model.of(1))));

		String response = tester.getLastResponseAsString();
		assertTrue(response.indexOf("styles-91c2.css") > response.indexOf("page.css"), response);
	}

	@Test
	void servesTheFilesOfTheBuild()
	{
		tester.executeUrl("wicket-islands-build/angular/chunk-QX2.js");
		assertEquals(200, tester.getLastResponse().getStatus());
		assertEquals("export const chunk = 1;\n", tester.getLastResponseAsString());

		tester.executeUrl("wicket-islands-build/angular/media/logo-5b6c.svg");
		assertEquals(200, tester.getLastResponse().getStatus());

		tester.executeUrl("wicket-islands-build/angular/manifest.json");
		assertEquals(404, tester.getLastResponse().getStatus());
	}

	@Test
	void letsBrowsersKeepAFileWithAHashInItsName()
	{
		tester.executeUrl("wicket-islands-build/angular/media/logo-5b6c.svg");

		assertEquals("public", tester.getLastResponse().getHeader("Cache-Control"));
		assertNull(tester.getLastResponse().getHeader("ETag"));
	}

	@Test
	void asksAgainForAFileWithoutAHashInItsName()
	{
		tester.executeUrl("wicket-islands-build/angular/i18n/messages.json");

		assertEquals(200, tester.getLastResponse().getStatus());
		assertEquals("{ \"title\": \"Rooms\" }\n", tester.getLastResponseAsString());
		assertEquals("no-cache", tester.getLastResponse().getHeader("Cache-Control"));
		String etag = tester.getLastResponse().getHeader("ETag");

		tester.getRequest().setHeader("If-None-Match", etag);
		tester.executeUrl("wicket-islands-build/angular/i18n/messages.json");

		assertEquals(304, tester.getLastResponse().getStatus());
		assertEquals("", tester.getLastResponseAsString());
		assertEquals("no-cache", tester.getLastResponse().getHeader("Cache-Control"));
		assertEquals(etag, tester.getLastResponse().getHeader("ETag"));

		tester.getRequest().setHeader("If-None-Match", "W/\"earlier\"");
		tester.executeUrl("wicket-islands-build/angular/i18n/messages.json");

		assertEquals(200, tester.getLastResponse().getStatus());
		assertEquals("{ \"title\": \"Rooms\" }\n", tester.getLastResponseAsString());
	}

	@Test
	void loadsAllOtherTypesFromTheDevServer() throws IOException
	{
		try (ServerSocket server = new ServerSocket(0))
		{
			Thread devServer = new Thread(() -> serve(server, "/polyfills.js"));
			devServer.setDaemon(true);
			devServer.start();
			String url = "http://localhost:" + server.getLocalPort();
			angular.setDevServerUrl(url + "/");

			tester.startPage(new IslandsPage("", new Island<>("screen", "screen-list", Model.of(1)),
				new Island<>("own", "test-island", Model.of(2))));

			String response = tester.getLastResponseAsString();
			assertTrue(response.indexOf("src=\"" + url + "/polyfills.js\"") < response.indexOf(
				"src=\"" + url + "/main.js\""), response);
			assertTrue(response.contains("src=\"" + url + "/main.js\""), response);
			assertFalse(response.contains(url + "/styles.css"), response);
			assertFalse(response.contains(Island.ATTR_GLOBAL_STYLES), response);
			assertEquals(url + "/main.js", buildAttribute(response));
			assertTrue(response.contains("wicket-islands/assets/test-island-abc123.js"), response);
		}
	}

	/**
	 * Answers requests for the given path with 200 and any other with 404, until the socket is
	 * closed.
	 */
	private static void serve(ServerSocket server, String path)
	{
		while (!server.isClosed())
		{
			try (Socket socket = server.accept())
			{
				BufferedReader in = new BufferedReader(
					new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII));
				String requested = in.readLine().split(" ")[1];
				for (String line = in.readLine(); line != null && !line.isEmpty();
					line = in.readLine())
				{
				}
				String status = requested.equals(path) ? "200 OK" : "404 Not Found";
				OutputStream out = socket.getOutputStream();
				out.write(("HTTP/1.1 " + status +
					"\r\nContent-Length: 1\r\nConnection: close\r\n\r\nx").getBytes(
						StandardCharsets.US_ASCII));
				out.flush();
			}
			catch (IOException e)
			{
				return;
			}
		}
	}

	@Test
	void rendersEveryFileOfADevServerItCannotReach() throws IOException
	{
		String url;
		try (ServerSocket socket = new ServerSocket(0))
		{
			url = "http://localhost:" + socket.getLocalPort();
		}
		angular.setDevServerUrl(url);

		tester.startPage(new IslandsPage("", new Island<>("screen", "screen-list", Model.of(1))));

		String response = tester.getLastResponseAsString();
		assertTrue(response.contains("src=\"" + url + "/polyfills.js\""), response);
		assertTrue(response.contains("src=\"" + url + "/main.js\""), response);
		assertTrue(response.contains("href=\"" + url + "/styles.css\""), response);
		assertTrue(response.contains(Island.ATTR_GLOBAL_STYLES), response);
	}

	private static String module(String response)
	{
		Matcher matcher = Pattern
			.compile("<script type=\"module\" src=\"([^\"]*islands-3fa9\\.js)\"")
			.matcher(response);
		assertTrue(matcher.find(), response);
		return matcher.group(1);
	}

	private static String buildAttribute(String response)
	{
		Matcher matcher = BUILD_ATTRIBUTE.matcher(response);
		assertTrue(matcher.find(), response);
		return matcher.group(1);
	}

	private static int count(String text, String part)
	{
		int count = 0;
		for (int i = text.indexOf(part); i >= 0; i = text.indexOf(part, i + 1))
		{
			count++;
		}
		return count;
	}
}
