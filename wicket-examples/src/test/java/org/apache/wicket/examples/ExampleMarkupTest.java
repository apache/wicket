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
package org.apache.wicket.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.io.InputStream;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.ParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.apache.wicket.markup.parser.XmlPullParser;
import org.apache.wicket.markup.parser.XmlTag;
import org.junit.jupiter.api.Test;

/**
 * Checks that the markup of the examples contains nothing the default Content-Security-Policy
 * blocks: scripts, styles, event handlers and stylesheets that Wicket doesn't render a nonce for.
 */
class ExampleMarkupTest
{
	/** Shows what the policy blocks. */
	private static final String CSP_DEMO = "CspDemoPage.html";

	@Test
	void noExampleHasInlineCodeOrStyles() throws Exception
	{
		List<Path> markupFiles = markupFiles();
		assertFalse(markupFiles.isEmpty(), "no markup found");

		List<String> blocked = new ArrayList<>();
		for (Path file : markupFiles)
		{
			blocked.addAll(blockedTags(file));
		}

		assertEquals(List.of(), blocked);
	}

	private static List<Path> markupFiles() throws IOException, URISyntaxException
	{
		Path root = Path.of(WicketExamplePage.class.getResource("WicketExamplePage.class").toURI())
			.getParent();
		try (Stream<Path> files = Files.walk(root))
		{
			return files.filter(file -> file.toString().endsWith(".html"))
				.filter(file -> file.endsWith(CSP_DEMO) == false)
				.toList();
		}
	}

	private static List<String> blockedTags(Path file) throws IOException, ParseException
	{
		List<String> blocked = new ArrayList<>();
		XmlPullParser parser = new XmlPullParser();
		try (InputStream markup = Files.newInputStream(file))
		{
			parser.parse(markup);
		}

		boolean removed = false;
		for (XmlTag tag = parser.nextTag(); tag != null; tag = parser.nextTag())
		{
			if ("wicket".equals(tag.getNamespace()) && "remove".equals(tag.getName()))
			{
				removed = tag.isOpen();
			}
			else if (removed == false && tag.isClose() == false && isBlocked(tag))
			{
				blocked.add(file.getFileName() + ": " + tag);
			}
		}
		return blocked;
	}

	private static boolean isBlocked(XmlTag tag)
	{
		return switch (tag.getName())
		{
			case "script", "style" -> true;
			// stylesheets of other sites are left out: the device-bound example has one, see #1897
			case "link" -> "stylesheet".equals(tag.getAttributes().getString("rel")) &&
				tag.getAttributes().getString("href").startsWith("https://") == false;
			default -> tag.getAttributes()
				.keySet()
				.stream()
				.anyMatch(name -> name.equals("style") || name.startsWith("on"));
		};
	}
}
