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
package org.apache.wicket.core.util.string;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;

import org.apache.wicket.ajax.json.JSONFunction;
import org.apache.wicket.response.StringResponse;
import org.apache.wicket.util.value.AttributeMap;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.github.openjson.JSONArray;
import com.github.openjson.JSONObject;

/**
 * @since 1.5.7
 */
class JavaScriptUtilsTest
{
	/**
	 * https://issues.apache.org/jira/browse/WICKET-4546
	 * 
	 * @throws Exception
	 */
	@Test
	public void writeJavaScript() throws Exception
	{
		AttributeMap attributes = new AttributeMap();
		attributes.putAttribute(JavaScriptUtils.ATTR_TYPE, "text/javascript");
		attributes.putAttribute(JavaScriptUtils.ATTR_ID, "some\"funny<id&%");
		attributes.putAttribute(JavaScriptUtils.ATTR_SCRIPT_DEFER, true);
		attributes.putAttribute("charset", "some\"funny<charset&%");
		attributes.putAttribute(JavaScriptUtils.ATTR_SCRIPT_SRC, "some/url;jsessionid=1234?p1=v1&p2=v2");
		StringResponse response = new StringResponse();
		JavaScriptUtils.writeScript(response, attributes);

		assertEquals(
				"<script type=\"text/javascript\" id=\"some&quot;funny&lt;id&amp;%\" defer=\"defer\" charset=\"some&quot;funny&lt;charset&amp;%\" src=\"some/url;jsessionid=1234?p1=v1&amp;p2=v2\"></script>\n",
			response.toString());
	}

	/**
	 * https://issues.apache.org/jira/browse/WICKET-5715
	 */
	@Test
	public void writeJavaScriptAsync()
	{
		AttributeMap attributes = new AttributeMap();
		attributes.putAttribute(JavaScriptUtils.ATTR_TYPE, "text/javascript");
		attributes.putAttribute(JavaScriptUtils.ATTR_ID, "some\"funny<id&%");
		attributes.putAttribute(JavaScriptUtils.ATTR_SCRIPT_DEFER, true);
		attributes.putAttribute(JavaScriptUtils.ATTR_SCRIPT_ASYNC, true);
		attributes.putAttribute("charset", "some\"funny<charset&%");
		attributes.putAttribute(JavaScriptUtils.ATTR_SCRIPT_SRC, "some/url;jsessionid=1234?p1=v1&p2=v2&p3=v3");
		StringResponse response = new StringResponse();
		JavaScriptUtils.writeScript(response, attributes);

		assertEquals(
				"<script type=\"text/javascript\" id=\"some&quot;funny&lt;id&amp;%\" defer=\"defer\" async=\"async\" charset=\"some&quot;funny&lt;charset&amp;%\" src=\"some/url;jsessionid=1234?p1=v1&amp;p2=v2&amp;p3=v3\"></script>\n",
				response.toString());
	}

	/**
	 */
	@Test
	public void writeInlineScript()
	{
		StringResponse response = new StringResponse();
		AttributeMap attributes = new AttributeMap();
		attributes.putAttribute(JavaScriptUtils.ATTR_TYPE, "text/javascript");
		JavaScriptUtils.writeInlineScript(response,
			"var message = 'Scripts are written to the <script></script> tag'", attributes);

		assertEquals("<script type=\"text/javascript\">\n" //
			+ "/*<![CDATA[*/\n" //
			+ "var message = 'Scripts are written to the <script><\\/script> tag'\n" //
			+ "/*]]>*/\n"//
			+ "</script>\n", response.toString());
	}

	/**
	 */
	@Test
	public void scriptTag()
	{
		assertEquals("<script type=\"text/javascript\">\n/*<![CDATA[*/\n",
			JavaScriptUtils.SCRIPT_OPEN_TAG);
		assertEquals("\n/*]]>*/\n</script>\n", JavaScriptUtils.SCRIPT_CLOSE_TAG);
	}

	@Test
	void escapeQuotes(){
		assertThat(JavaScriptUtils.escapeQuotes("alert('foo\\tbar')")).isEqualTo("alert(\\'foo\\\\tbar\\')");
	}

	/**
	 * A backslash immediately before a quote must not be able to escape the backslash that this
	 * method puts in front of that quote, which would leave the quote free to close the literal.
	 */
	@Test
	void escapeQuotesKeepsTheValueInsideItsStringLiteral()
	{
		String backslashBeforeQuote = "a\\';b";

		CharSequence escaped = JavaScriptUtils.escapeQuotes(backslashBeforeQuote);

		assertThat(escaped).isEqualTo("a\\\\\\';b");
	}

	@Test
	void formatWritesEachValueAsALiteral()
	{
		assertThat(JavaScriptUtils.format("f(%s, %s, %s, %s);", "it's", 3, true, null))
			.isEqualTo("f('it\\'s', 3, true, null);");
	}

	@Test
	void formatKeepsTheStringsAndPercentSignsOfTheScript()
	{
		assertThat(JavaScriptUtils.format("f('it\\'s', \"'\", '</`', 5 %% 2, '%%', %s);", "x"))
			.isEqualTo("f('it\\'s', \"'\", '</`', 5 % 2, '%', 'x');");
	}

	@Test
	void formatDoesNotReadAValueAsPartOfTheScript()
	{
		assertThat(JavaScriptUtils.format("f(%s, %s);", "%s", "'")).isEqualTo("f('%s', '\\'');");
	}

	@ParameterizedTest
	@ValueSource(strings = { "f('%s');", "f(\"%s\");", "f('a%sb');", "f('\\'%s');",
			"f('\\\\\\'%s');", "f('\\%s');" })
	void formatRefusesAValueInsideAString(String script)
	{
		assertThatIllegalArgumentException().isThrownBy(() -> JavaScriptUtils.format(script, "x"))
			.withMessageContaining("inside a string");
	}

	/**
	 * In or after these a value could be read as code instead of as a literal.
	 */
	@ParameterizedTest
	@ValueSource(strings = { "f(`%s`);", "f(`a${`b %s c`}d`);", "/* a %s */ f();", "// a %s",
			"f(/a%s/);", "/* ' */ f('a %s b'); /* ' */", "g(/'/) || f('a %s b') || g(/'/);",
			"<!-- '\nf('a %s b');", "f();\n--> '\nf('a %s b');",
			"#! '\nf('a %s b');" })
	void formatRefusesConstructsThatHideWhereAStringStarts(String script)
	{
		assertThatIllegalArgumentException().isThrownBy(() -> JavaScriptUtils.format(script, "x"))
			.withMessageContaining("not supported");
	}

	@ParameterizedTest
	@ValueSource(strings = { "f();", "f(%s, %s);", "f(%d);", "f(%s) %", "f(%s, 'a);" })
	void formatRefusesAScriptThatDoesNotFitItsValues(String script)
	{
		assertThatIllegalArgumentException().isThrownBy(() -> JavaScriptUtils.format(script, "x"));
	}

	@Test
	void aTextCannotEndItsLiteral()
	{
		assertThat(JavaScriptUtils.toLiteral("\\';\"")).isEqualTo("'\\\\\\';\\\"'");
		assertThat(JavaScriptUtils.toLiteral("a\nb\rc\u2028d\u2029e"))
			.isEqualTo("'a\\nb\\rc\\u2028d\\u2029e'");
	}

	@Test
	void aTextCannotEndTheElementOrCdataSectionAroundTheScript()
	{
		assertThat(JavaScriptUtils.toLiteral("</script><!--]]><b>"))
			.isEqualTo("'\\u003c/script>\\u003c!--]]\\u003e<b>'");
	}

	@Test
	void aTextWithCharactersXmlDoesNotAllowIsEscaped()
	{
		assertThat(JavaScriptUtils.toLiteral("\u0000\uD83D\uDE00\uD83D"))
			.isEqualTo("'\\u0000\uD83D\uDE00\\ud83d'");
	}

	@Test
	void jsonAndFunctionsAreWrittenAsTheyAre()
	{
		assertThat(JavaScriptUtils.toLiteral(new JSONObject().put("a", "it's")))
			.isEqualTo("{\"a\":\"it's\"}");
		assertThat(JavaScriptUtils.toLiteral(new JSONArray().put(1).put(2))).isEqualTo("[1,2]");
		assertThat(JavaScriptUtils.toLiteral(new JSONFunction("function() { return 'a'; }")))
			.isEqualTo("function() { return 'a'; }");
	}

	@Test
	void numbersAreWrittenAsNumbers()
	{
		assertThat(JavaScriptUtils.format("f(%s, %s, %s, %s);", -5, 1.5, new BigDecimal("1.50"),
			new TextNumber("7"))).isEqualTo("f(-5, 1.5, 1.50, 7);");
	}

	@Test
	void aNumberThatIsNotWrittenAsOneIsRefused()
	{
		assertThatIllegalArgumentException()
			.isThrownBy(() -> JavaScriptUtils.toLiteral(new TextNumber("0);g(0")));
	}

	/** A number that keeps the text it was read from, as some JSON libraries have. */
	private static class TextNumber extends Number
	{
		private static final long serialVersionUID = 1L;

		private final String text;

		TextNumber(String text)
		{
			this.text = text;
		}

		@Override
		public int intValue()
		{
			return 0;
		}

		@Override
		public long longValue()
		{
			return 0;
		}

		@Override
		public float floatValue()
		{
			return 0;
		}

		@Override
		public double doubleValue()
		{
			return 0;
		}

		@Override
		public String toString()
		{
			return text;
		}
	}

	@Test
	void otherTypesAreRefused()
	{
		assertThatIllegalArgumentException()
			.isThrownBy(() -> JavaScriptUtils.toLiteral(new Object()));
	}
}
