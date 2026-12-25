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
package org.apache.wicket.core.util.lang;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;

import org.apache.wicket.ThreadContext;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests what {@link WicketObjects#resolveClass(String)} logs for a name that is not a class.
 */
class WicketObjectsResolveClassTest extends WicketTestCase
{
	private static final String ENTRY = "WARN org.apache.wicket.core.util.lang.WicketObjects - ";

	private static final String EXCEPTION = ": java.lang.ClassNotFoundException"
		+ System.lineSeparator();

	/** simplelogger.properties sends the log to System.out */
	private static String logOfResolveClass(String name)
	{
		ByteArrayOutputStream log = new ByteArrayOutputStream();
		PrintStream out = System.out;
		System.setOut(new PrintStream(log, true, UTF_8));
		try
		{
			assertNull(WicketObjects.resolveClass(name));
		}
		finally
		{
			System.setOut(out);
		}
		return log.toString(UTF_8);
	}

	@ParameterizedTest
	@ValueSource(strings = { "com.example.Missing", "", "a\u202eb",
			"com.example.Größe $1 \\n" })
	void nameWithoutControlCharactersIsLoggedWithTheException(String name)
	{
		assertThat(logOfResolveClass(name)).contains(ENTRY + "Could not resolve class [" + name + "]"
			+ System.lineSeparator() + "java.lang.ClassNotFoundException: " + name);
	}

	@ParameterizedTest
	@ValueSource(strings = { "\n", "\r", "\t", "\u001b", "\u007f", "\u0085", "\u2028", "\u2029" })
	void controlCharacterIsReplacedAndTheExceptionIsNotLogged(String control)
	{
		String log = logOfResolveClass("com.example" + control + "Missing");

		assertThat(log)
			.endsWith(ENTRY + "Could not resolve class [com.example?Missing]" + EXCEPTION);
		assertThat(log.lines()).hasSize(1);
	}

	@Test
	void controlCharacterIsReplacedWithoutAnApplication()
	{
		ThreadContext context = ThreadContext.detach();
		try
		{
			assertThat(logOfResolveClass("a\nb"))
				.endsWith(ENTRY + "Could not resolve class [a?b]" + EXCEPTION);
		}
		finally
		{
			ThreadContext.restore(context);
		}
	}

	@Test
	void everyControlCharacterIsReplaced()
	{
		assertThat(logOfResolveClass("a\r\nb\n"))
			.endsWith(ENTRY + "Could not resolve class [a??b?]" + EXCEPTION);
	}
}
