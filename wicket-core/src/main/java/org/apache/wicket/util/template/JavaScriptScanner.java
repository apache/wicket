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
package org.apache.wicket.util.template;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Set;

/**
 * Follows a script character by character, as far as needed to know whether the next character is
 * in the code or in a string, a template literal, a regular expression or a comment.
 * <p>
 * Where only a full parser can tell, such as for a slash after a closing brace, the state becomes
 * {@link State#UNKNOWN} and stays that way.
 * </p>
 */
final class JavaScriptScanner
{
	enum State
	{
		CODE, SINGLE_QUOTED, DOUBLE_QUOTED, TEMPLATE_LITERAL, REGULAR_EXPRESSION, LINE_COMMENT,
		BLOCK_COMMENT, UNKNOWN
	}

	/** What a slash is, given the token before it. */
	private enum Slash
	{
		DIVISION, REGULAR_EXPRESSION, UNKNOWN
	}

	private enum Bracket
	{
		PARENTHESIS, CONDITION, AWAIT, BRACE, SUBSTITUTION
	}

	private static final Set<String> CONDITION_KEYWORDS = Set.of("for", "if", "while", "with");

	private static final Set<String> OPERATOR_KEYWORDS = Set.of("case", "default", "delete", "do",
		"else", "extends", "in", "instanceof", "new", "return", "throw", "typeof", "void");

	/** Words that are a name or an operator, depending on where they are. */
	private static final Set<String> AMBIGUOUS_WORDS = Set.of("await", "of", "yield");

	private final Deque<Bracket> brackets = new ArrayDeque<>();

	/** The last word, or the last run of punctuators. */
	private final StringBuilder token = new StringBuilder();
	private boolean word;
	private boolean property;
	private boolean adjacent;
	private boolean lineStart = true;
	private boolean tokenAtLineStart;

	private State state = State.CODE;
	private Slash slash = Slash.REGULAR_EXPRESSION;
	private boolean pendingSlash;
	private boolean escaped;
	private boolean characterClass;
	private char previous;

	/**
	 * @return what a value that is written now would be part of
	 */
	State state()
	{
		if (pendingSlash)
		{
			resolveSlash();
		}
		return state;
	}

	/**
	 * @return whether a backslash is waiting for the character it escapes
	 */
	boolean isEscaped()
	{
		return escaped;
	}

	/**
	 * @return whether a letter or a digit written now would become part of the word before it
	 */
	boolean isInWord()
	{
		return word && adjacent;
	}

	/**
	 * Continues after a complete literal that was written into the code.
	 */
	void skipLiteral()
	{
		state = State.CODE;
		slash = Slash.DIVISION;
		token.setLength(0);
		word = false;
		adjacent = false;
		lineStart = false;
	}

	/**
	 * Continues after text that was written into a string, a template literal or a comment and that
	 * can't end it.
	 */
	void skipText()
	{
		previous = 0;
	}

	void read(char c)
	{
		if (pendingSlash)
		{
			if (c == '/' || c == '*')
			{
				pendingSlash = false;
				adjacent = false;
				state = c == '/' ? State.LINE_COMMENT : State.BLOCK_COMMENT;
				previous = 0;
				return;
			}
			resolveSlash();
		}

		switch (state)
		{
			case CODE -> readCode(c);
			case SINGLE_QUOTED -> readString(c, '\'');
			case DOUBLE_QUOTED -> readString(c, '"');
			case TEMPLATE_LITERAL -> readTemplateLiteral(c);
			case REGULAR_EXPRESSION -> readRegularExpression(c);
			case LINE_COMMENT, BLOCK_COMMENT -> readComment(c);
			case UNKNOWN -> {
			}
		}
	}

	private void resolveSlash()
	{
		pendingSlash = false;
		if (slash == Slash.REGULAR_EXPRESSION)
		{
			state = State.REGULAR_EXPRESSION;
		}
		else if (slash == Slash.DIVISION && lineStart == false)
		{
			readPunctuator('/');
		}
		else
		{
			// on a new line it can start a statement, for example after "let a"
			state = State.UNKNOWN;
		}
	}

	private void readCode(char c)
	{
		if (Character.isWhitespace(c) || Character.isSpaceChar(c) || c == '\uFEFF')
		{
			adjacent = false;
			lineStart |= isLineTerminator(c);
		}
		else if (c == '/')
		{
			pendingSlash = true;
		}
		else if (isWordPart(c))
		{
			readWord(c);
		}
		else
		{
			readPunctuator(c);
		}
	}

	/** Words include private names and numbers, up to a property such as in <code>1..in</code>. */
	private boolean isWordPart(char c)
	{
		return Character.isJavaIdentifierPart(c) || c > '\u007F' || c == '#' ||
			(c == '.' && isInWord() && Character.isDigit(token.charAt(0)));
	}

	private void readWord(char c)
	{
		if (isInWord() == false)
		{
			if (word && token.charAt(token.length() - 1) == '.')
			{
				// an operator in "1. in" and a property in "1e3. in"
				state = State.UNKNOWN;
				return;
			}

			property = endsWith(".") && endsWith("...") == false;
			token.setLength(0);
			word = true;
			adjacent = true;
			lineStart = false;
		}
		token.append(c);

		String text = token.toString();
		if (property)
		{
			slash = Slash.DIVISION;
		}
		else if (OPERATOR_KEYWORDS.contains(text))
		{
			slash = Slash.REGULAR_EXPRESSION;
		}
		else
		{
			slash = AMBIGUOUS_WORDS.contains(text) ? Slash.UNKNOWN : Slash.DIVISION;
		}
	}

	private void readPunctuator(char c)
	{
		boolean hashbang = c == '!' && isInWord() && token.toString().equals("#");
		Bracket parenthesis = c == '(' ? parenthesisAfterToken() : null;

		if (word || adjacent == false)
		{
			token.setLength(0);
			tokenAtLineStart = lineStart;
		}
		token.append(c);
		word = false;
		adjacent = true;
		lineStart = false;

		switch (c)
		{
			case '\'' -> state = State.SINGLE_QUOTED;
			case '"' -> state = State.DOUBLE_QUOTED;
			case '`' -> startTemplateLiteral();
			case '(' -> open(parenthesis);
			case '{' -> open(Bracket.BRACE);
			case ')', '}' -> close(c);
			case ']' -> slash = Slash.DIVISION;
			case '\\' -> state = State.UNKNOWN;
			default -> {
				if (hashbang || endsWith("<!--") ||
					(tokenAtLineStart && token.toString().equals("-->")))
				{
					// the last two are comments in a classic script and operators in a module
					state = State.UNKNOWN;
				}
				else if (endsWith("++") || endsWith("--"))
				{
					slash = Slash.UNKNOWN;
				}
				else
				{
					slash = Slash.REGULAR_EXPRESSION;
				}
			}
		}
	}

	private Bracket parenthesisAfterToken()
	{
		if (word && property == false)
		{
			String text = token.toString();
			if (CONDITION_KEYWORDS.contains(text))
			{
				return Bracket.CONDITION;
			}
			if (text.equals("await"))
			{
				return Bracket.AWAIT;
			}
		}
		return Bracket.PARENTHESIS;
	}

	private void open(Bracket bracket)
	{
		brackets.push(bracket);
		slash = Slash.REGULAR_EXPRESSION;
	}

	private void close(char c)
	{
		slash = Slash.UNKNOWN;
		if (brackets.isEmpty())
		{
			return;
		}

		Bracket bracket = brackets.pop();
		boolean brace = bracket == Bracket.BRACE || bracket == Bracket.SUBSTITUTION;
		if (brace != (c == '}'))
		{
			state = State.UNKNOWN;
		}
		else if (bracket == Bracket.SUBSTITUTION)
		{
			startTemplateLiteral();
		}
		else if (bracket == Bracket.CONDITION)
		{
			slash = Slash.REGULAR_EXPRESSION;
		}
		else if (bracket == Bracket.PARENTHESIS)
		{
			slash = Slash.DIVISION;
		}
	}

	private void startTemplateLiteral()
	{
		state = State.TEMPLATE_LITERAL;
		previous = 0;
	}

	private void readString(char c, char quote)
	{
		if (escaped)
		{
			escaped = false;
		}
		else if (c == '\\')
		{
			escaped = true;
		}
		else if (c == quote)
		{
			skipLiteral();
		}
		else if (c == '\r' || (c == '\n' && previous != '\r'))
		{
			state = State.UNKNOWN;
		}
		previous = c;
	}

	private void readTemplateLiteral(char c)
	{
		if (escaped)
		{
			escaped = false;
			previous = 0;
			return;
		}
		if (c == '\\')
		{
			escaped = true;
		}
		else if (c == '`')
		{
			skipLiteral();
		}
		else if (c == '{' && previous == '$')
		{
			state = State.CODE;
			token.setLength(0);
			open(Bracket.SUBSTITUTION);
		}
		previous = c;
	}

	private void readRegularExpression(char c)
	{
		if (isLineTerminator(c))
		{
			state = State.UNKNOWN;
		}
		else if (escaped)
		{
			escaped = false;
		}
		else if (c == '\\')
		{
			escaped = true;
		}
		else if (c == '[' || c == ']')
		{
			characterClass = c == '[';
		}
		else if (c == '/' && characterClass == false)
		{
			skipLiteral();
		}
	}

	private void readComment(char c)
	{
		boolean lineTerminator = isLineTerminator(c);
		lineStart |= lineTerminator;
		if (state == State.LINE_COMMENT ? lineTerminator : previous == '*' && c == '/')
		{
			state = State.CODE;
		}
		previous = c;
	}

	private boolean endsWith(String text)
	{
		int start = token.length() - text.length();
		return word == false && start >= 0 && token.indexOf(text, start) == start;
	}

	static boolean isLineTerminator(char c)
	{
		return c == '\n' || c == '\r' || c == '\u2028' || c == '\u2029';
	}
}
