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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.wicket.islands.serializer.IIslandSerializer;
import org.apache.wicket.islands.serializer.IslandSerializationException;
import org.apache.wicket.util.string.Strings;
import org.junit.jupiter.api.Test;

import tools.jackson.databind.json.JsonMapper;

/**
 * The properties of a page with islands, rendered for the peers in a meta tag.
 */
class IslandPagePropertiesTest extends IslandTestCase
{
	private static final Pattern META = Pattern
		.compile("<meta name=\"wicket-islands-page\" content=\"([^\"]*)\"");

	public record Api(String url)
	{
	}

	public static class Bean
	{
		public String getUrl()
		{
			return "/api/v1";
		}
	}

	@Override
	protected void configureIslands(IslandSettings settings)
	{
		super.configureIslands(settings);
		settings.setPageProperty("api", new Api("/api/v1"));
	}

	@Test
	void rendersThePropertiesOnceForAllIslandsOfThePage()
	{
		tester.startPage(new MarkupIslandPage(
			"<div wicket:id=\"one\"></div><div wicket:id=\"two\"></div>", "one", "two"));

		List<Map<?, ?>> properties = properties(tester.getLastResponseAsString());
		assertEquals(1, properties.size());
		assertEquals(Map.of("url", "/api/v1"), properties.get(0).get("api"));
	}

	@Test
	void rendersTheStandardProperties()
	{
		tester.getSession().setLocale(Locale.forLanguageTag("nl-NL"));

		tester.startPage(new MarkupIslandPage("<div wicket:id=\"one\"></div>", "one"));

		Map<?, ?> page = properties(tester.getLastResponseAsString()).get(0);
		assertEquals("/context", page.get("contextPath"));
		assertEquals("/servlet", page.get("filterPath"));
		assertEquals("nl-NL", page.get("locale"));
		assertEquals(true, page.get("development"));
	}

	@Test
	void replacesAPropertyThatIsSetAgain()
	{
		IslandSettings settings = IslandSettings.get();

		settings.setPageProperty("theme", "dark").setPageProperty("theme", "light");

		assertEquals("light", settings.getPageProperties().get("theme"));
	}

	@Test
	void removesAPropertySetToNull()
	{
		IslandSettings settings = IslandSettings.get();

		settings.setPageProperty("api", null);

		assertFalse(settings.getPageProperties().containsKey("api"),
			settings.getPageProperties().toString());
	}

	@Test
	void refusesAValueTheSerializerCannotWrite()
	{
		IslandSettings settings = IslandSettings.get();

		assertThrows(IllegalArgumentException.class,
			() -> settings.setPageProperty("bean", new Bean()));
		assertFalse(settings.getPageProperties().containsKey("bean"),
			settings.getPageProperties().toString());
	}

	@Test
	void refusesASerializerThatCannotWriteAPropertyThatIsSet()
	{
		IslandSettings settings = IslandSettings.get();
		IIslandSerializer serializer = settings.getSerializer();

		assertThrows(IllegalArgumentException.class,
			() -> settings.setSerializer(new RefusingSerializer()));
		assertSame(serializer, settings.getSerializer());
	}

	@Test
	void takesTheLocaleOfThePageAndNotOfAnIsland()
	{
		tester.getSession().setLocale(Locale.forLanguageTag("nl-NL"));
		MarkupIslandPage page = new MarkupIslandPage(
			"<div wicket:id=\"one\"></div><div wicket:id=\"german\"></div>", "one");
		page.add(new GermanIsland("german"));

		tester.startPage(page);

		List<Map<?, ?>> properties = properties(tester.getLastResponseAsString());
		assertEquals(1, properties.size());
		assertEquals("nl-NL", properties.get(0).get("locale"));
	}

	@Test
	void refusesToReplaceAStandardProperty()
	{
		IslandSettings settings = IslandSettings.get();

		assertThrows(IllegalArgumentException.class,
			() -> settings.setPageProperty("locale", "en"));
	}

	private static class GermanIsland extends Island<Void>
	{
		private static final long serialVersionUID = 1L;

		GermanIsland(String id)
		{
			super(id, "test-island");
		}

		@Override
		public Locale getLocale()
		{
			return Locale.GERMANY;
		}
	}

	private static class RefusingSerializer implements IIslandSerializer
	{
		@Override
		public String toJson(Object value)
		{
			throw new IslandSerializationException("refused", null);
		}

		@Override
		public <T> T fromJson(String json, Class<T> type)
		{
			throw new IslandSerializationException("refused", null);
		}
	}

	private static List<Map<?, ?>> properties(String response)
	{
		List<Map<?, ?>> found = new ArrayList<>();
		Matcher matcher = META.matcher(response);
		while (matcher.find())
		{
			String json = Strings.unescapeMarkup(matcher.group(1)).toString();
			found.add(JsonMapper.builder().build().readValue(json, Map.class));
		}
		return found;
	}
}
