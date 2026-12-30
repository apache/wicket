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
package org.apache.wicket.core.util.template;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Map;

import org.apache.wicket.ajax.json.JSONFunction;
import org.apache.wicket.core.util.string.JavaScriptUtils;
import org.apache.wicket.util.template.JavaScriptTemplate;
import org.apache.wicket.util.template.PackageJavaScriptTemplate;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.github.openjson.JSONArray;
import com.github.openjson.JSONObject;

/**
 * Test of {@link PackageJavaScriptTemplate}
 */
class PackageJavaScriptTemplateTest extends WicketTestCase
{
	@Test
	void valueInStringIsEscaped()
	{
		assertEquals("a('it\\'s \\\"x\\\" \\\\ \\n');",
			interpolate("a('${v}');", "it's \"x\" \\ \n"));
		assertEquals("a(\"it\\'s \\\"x\\\"\");", interpolate("a(\"${v}\");", "it's \"x\""));
	}

	@Test
	void valueInCodeIsWrittenAsString()
	{
		assertEquals("a(\"1); alert(\\'x\\'\");", interpolate("a(${v});", "1); alert('x'"));
		assertEquals("/'/.test(b) ? \"x\" : 'y';", interpolate("/'/.test(b) ? ${v} : 'y';", "x"));
	}

	@Test
	void valueInTemplateLiteralCannotStartSubstitution()
	{
		assertEquals("`a \\u0024{b} \\``;", interpolate("`a ${v}`;", "${b} `"));
		assertEquals("`$\\u007Bb}`;", interpolate("`$$${v}`;", "{b}"));
	}

	@Test
	void valueInSubstitutionOfTemplateLiteralIsCode()
	{
		assertEquals("`a${ \"x\" }b` + 'x';", interpolate("`a$${ ${v} }b` + '${v}';", "x"));
	}

	@Test
	void valueInCommentCannotEndIt()
	{
		assertEquals("// a \\n alert(1)\nb();", interpolate("// a ${v}\nb();", "\n alert(1)"));
		assertEquals("/* \\u002A\\u002F alert(1) */", interpolate("/* ${v} */", "*/ alert(1)"));
		assertEquals("/* *\\u002F alert(1) */", interpolate("/* *${v} */", "/ alert(1)"));
	}

	@Test
	void valueInsideTokenThatEndsCommentOrStartsSubstitutionKeepsItApart()
	{
		assertEquals("/* *it\\'s/ it\\'s */ a('it\\'s');",
			interpolate("/* *${v}/ ${v} */ a('${v}');", "it's"));
		assertEquals("`$it\\'s{ it\\'s`;", interpolate("`$$${v}{ ${v}`;", "it's"));
	}

	@Test
	void emptyValueInsideTokenLeavesItWhole()
	{
		assertEquals("/* */ a(\"\");", interpolate("/* *${v}/ a(${v});", ""));
		assertEquals("`${ \"\" }`;", interpolate("`$$${v}{ ${v} }`;", ""));
	}

	@Test
	void valueCannotCloseScriptElement()
	{
		assertEquals("a('\\u003C/script\\u003E\\u003C!--');",
			interpolate("a('${v}');", "</script><!--"));
		assertEquals("a({\"b\":\"\\u003C!--\"});",
			interpolate("a(${v});", new JSONObject().put("b", "<!--")));
	}

	@Test
	void charactersThatEndLinesOrAreNotAllowedInXmlAreEscaped()
	{
		assertEquals("'\\u2028\\u2029\\u0000\\uFFFF\\uD83D \u00E9 \uD83D\uDE00'",
			interpolate("'${v}'", "\u2028\u2029\0\uFFFF\uD83D \u00E9 \uD83D\uDE00"));
		assertEquals("a([\"]]\\u003E\\uFFFF\"]);",
			interpolate("a(${v});", new JSONArray().put("]]>\uFFFF")));
	}

	@Test
	void numbersBooleansAndJsonAreWrittenAsLiterals()
	{
		assertEquals("a(3);", interpolate("a(${v});", 3));
		assertEquals("a(true);", interpolate("a(${v});", true));
		assertEquals("a - -3;", interpolate("a -${v};", -3));
		assertEquals("a([\"it's\",2]);", interpolate("a(${v});", new JSONArray().put("it's").put(2)));
		assertEquals("a('3');", interpolate("a('${v}');", 3));
	}

	@Test
	void jsonFunctionIsWrittenAsIsInCodeOnly()
	{
		JSONFunction function = new JSONFunction("function() { return 'x'; }");

		assertEquals("a(function() { return 'x'; });", interpolate("a(${v});", function));
		assertEquals("item1 = 2;", interpolate("item${v} = 2;", new JSONFunction("1")));
		assertEquals("a('function() { return \\'x\\'; }');", interpolate("a('${v}');", function));
	}

	@Test
	void slashIsDivisionOrRegularExpression()
	{
		assertEquals("a = (b) / 2 + 'x';", interpolate("a = (b) / 2 + '${v}';", "x"));
		assertEquals("if (a) /'/.test(b, 'x');", interpolate("if (a) /'/.test(b, '${v}');", "x"));
		assertEquals("a.return / 2 + 'x' / 1;", interpolate("a.return / 2 + '${v}' / 1;", "x"));
		assertEquals("a[0] / /[/']/ + 'x';", interpolate("a[0] / /[/']/ + '${v}';", "x"));
		assertEquals("a = \"x\" / 2 + 'x';", interpolate("a = ${v} / 2 + '${v}';", "x"));
		assertEquals("class A extends /'/.constructor { b = \"x\"; }",
			interpolate("class A extends /'/.constructor { b = ${v}; }", "x"));
	}

	@ParameterizedTest
	@ValueSource(strings = { "this.#in", "a.in", "a?.in", "1..in", "1.5.in", "a\u00B7in" })
	void nameThatEndsWithKeywordIsNoOperator(String name)
	{
		assertEquals(name + " / 2 + 'x' / 1;", interpolate(name + " / 2 + '${v}' / 1;", "x"));
	}

	@ParameterizedTest
	@ValueSource(strings = { "a = /${v}/;", "a = /[/${v}]/;", "item${v} = 1;", "a = '\\${v}';",
			"a = {} / '${v}';", "a++ / '${v}';", "a = 'b\n${v}';", "a <!-- '${v}'", "--> ${v}",
			"(a} ${v}", "for (a of /'/) { ${v} }", "\\u0061 = ${v}", "let a\n/'/.test(${v});",
			"1. in /'/.exec(${v});", "#!'\n${v}" })
	void valueIsRefusedWhereItCannotBeEscaped(String template)
	{
		assertThrows(IllegalArgumentException.class, () -> interpolate(template, "x"));
	}

	@Test
	void ambiguousScriptIsAcceptedWithoutValueAfterIt()
	{
		assertEquals("a('x'); b = {} / 2;", interpolate("a('${v}'); b = {} / 2;", "x"));
	}

	@Test
	void refusalNamesVariableAndLine()
	{
		IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
			() -> interpolate("var a;\nvar b = /${v}/;", "x"));

		assertEquals("The value of ${v} on line 2 of the JavaScript template can't be escaped, " +
			"because it is in a regular expression.", e.getMessage());
	}

	@Test
	void unknownVariablesAndEscapedDollarSignsAreKept()
	{
		assertEquals("`${a}` + '${v}' + \"x\"", interpolate("`${a}` + '$${v}' + ${v}", "x"));
	}

	@Test
	void valueIsNotInterpolatedAgain()
	{
		PackageJavaScriptTemplate template = new PackageJavaScriptTemplate(getClass(),
			"PackageJavaScriptTemplateTest.js.tmpl");

		template.interpolate(Map.of("title", "${count}"));
		template.interpolate(Map.of("text", "it's", "count", 3));

		assertEquals("show('\\u0024{count}', \"it\\'s\", 3);", template.getString().trim());
	}

	@Test
	void valueIsEscapedInScriptElement()
	{
		JavaScriptTemplate template = new JavaScriptTemplate(
			new PackageJavaScriptTemplate(getClass(), "PackageJavaScriptTemplateTest.js.tmpl"));

		String script = template.asString(Map.of("title", "it's", "text", "</script>", "count", 3));

		assertEquals("show('it\\'s', \"\\u003C/script\\u003E\", 3);",
			script.substring(JavaScriptUtils.SCRIPT_OPEN_TAG.length(),
				script.length() - JavaScriptUtils.SCRIPT_CLOSE_TAG.length()).trim());
	}

	private static String interpolate(String content, Object value)
	{
		return new PackageJavaScriptTemplate(PackageJavaScriptTemplateTest.class, "unused")
		{
			private static final long serialVersionUID = 1L;

			@Override
			public String getString()
			{
				return content;
			}
		}.asString(Map.of("v", value));
	}
}
