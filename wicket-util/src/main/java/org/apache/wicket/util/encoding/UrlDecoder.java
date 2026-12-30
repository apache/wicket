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
package org.apache.wicket.util.encoding;

import java.io.ByteArrayOutputStream;
import java.io.UnsupportedEncodingException;
import java.nio.charset.Charset;
import java.nio.charset.IllegalCharsetNameException;
import java.nio.charset.UnsupportedCharsetException;

import org.apache.wicket.util.lang.Args;
import org.apache.wicket.util.string.Strings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Adapted from Spring Framework's UriUtils class, but defines instances for query string decoding versus URL path
 * component decoding.
 * <p/>
 * The difference is important because a space is encoded as a + in a query string, but this is a
 * valid value in a path component (and is therefore not decode back to a space).
 *
 * @author Doug Donohoe
 * @author Thomas Heigl
 * @see <a href="http://www.ietf.org/rfc/rfc2396.txt">RFC-2396</a>
 */
public class UrlDecoder
{
	private static final Logger LOG = LoggerFactory.getLogger(UrlDecoder.class);

	private final boolean decodePlus;

	/**
	 * Encoder used to decode name or value components of a query string.<br/>
	 * <br/>
	 *
	 * For example: http://org.acme/notthis/northis/oreventhis?buthis=isokay&amp;asis=thispart
	 */
	public static final UrlDecoder QUERY_INSTANCE = new UrlDecoder(true);

	/**
	 * Encoder used to decode components of a path.<br/>
	 * <br/>
	 *
	 * For example: http://org.acme/foo/thispart/orthispart?butnot=thispart
	 */
	public static final UrlDecoder PATH_INSTANCE = new UrlDecoder(false);

	/**
	 * Create decoder
	 *
	 * @param decodePlus
	 *            - whether to decode + to space
	 */
	private UrlDecoder(final boolean decodePlus)
	{
		this.decodePlus = decodePlus;
	}

	/**
	 * @param s
	 *            string to decode
	 * @param enc
	 *            encoding to decode with
	 * @return decoded string
	 */
	public String decode(final String s, final String enc)
	{
		Args.notNull(enc, "enc");

		try
		{
			return decode(s, Charset.forName(enc));
		}
		catch (IllegalCharsetNameException | UnsupportedCharsetException e)
		{
			throw new RuntimeException(new UnsupportedEncodingException(enc));
		}
	}

	/**
	 * Decodes the percent escapes of a string. An escape is a {@code %} and two ASCII
	 * hexadecimal digits and nothing else: a {@code %} not followed by two of them is dropped.
	 * Every other character of the string is kept as it stands, and every null byte of the
	 * result is replaced with the text {@code NULL}.
	 *
	 * @param source
	 *            string to decode
	 * @param charset
	 *            the charset the bytes of the escapes are read as
	 * @return decoded string
	 */
	public String decode(final String source, final Charset charset)
	{
		if (source == null || source.isEmpty())
		{
			return source;
		}

		Args.notNull(charset, "charset");

		final int length = source.length();
		final ByteArrayOutputStream bos = new ByteArrayOutputStream(length);
		boolean changed = false;
		for (int i = 0; i < length; i++)
		{
			final int ch = source.charAt(i);
			if (ch == '%')
			{
				if (i + 2 < length)
				{
					final char hex1 = source.charAt(i + 1);
					final char hex2 = source.charAt(i + 2);
					final int u = hexDigit(hex1);
					final int l = hexDigit(hex2);
					if (u != -1 && l != -1)
					{
						bos.write((char)((u << 4) + l));
						i += 2;
					}
					changed = true;
				}
				else
				{
					LOG.info(
						"Incomplete trailing escape (%) pattern in '{}'. The escape character (%) will be ignored.",
						Strings.replaceControlCharacters(source, '?'));
					changed = true;
				}
			}
			else if (ch == '+')
			{
				if (decodePlus)
				{
					bos.write(' ');
					changed = true;
				}
				else
				{
					bos.write(ch);
				}
			}
			else if (ch < 0x80)
			{
				bos.write(ch);
			}
			else
			{
				final int codePoint = source.codePointAt(i);
				bos.writeBytes(new String(Character.toChars(codePoint)).getBytes(charset));
				i += Character.charCount(codePoint) - 1;
			}
		}
		final String result = changed ? new String(bos.toByteArray(), charset) : source;
		// no trying to filter out bad escapes beforehand, just kill all null bytes here at the end,
		// that way none will come through
		return result.replace("\0", "NULL");
	}

	/**
	 * @param character
	 *            a character following the {@code %} of an escape
	 * @return its value as a hexadecimal digit, -1 when it is none of the ASCII digits and the
	 *         ASCII letters {@code a} to {@code f}
	 */
	private static int hexDigit(final char character)
	{
		if (character >= '0' && character <= '9')
		{
			return character - '0';
		}
		if (character >= 'A' && character <= 'F')
		{
			return character - 'A' + 10;
		}
		if (character >= 'a' && character <= 'f')
		{
			return character - 'a' + 10;
		}
		return -1;
	}
}
