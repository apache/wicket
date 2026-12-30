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
package org.apache.wicket.resource;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.util.Locale;

import org.apache.wicket.WicketRuntimeException;
import org.apache.wicket.request.Url;
import org.apache.wicket.request.resource.ResourceReference;
import org.apache.wicket.util.io.IOUtils;
import org.apache.wicket.util.lang.Args;
import org.apache.wicket.util.resource.IResourceStream;
import org.apache.wicket.util.resource.ResourceStreamNotFoundException;
import org.apache.wicket.util.string.Strings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Utilities for resources.
 *
 * @author Jeremy Thomerson
 */
public class ResourceUtil
{
	private static final Logger log = LoggerFactory.getLogger(ResourceUtil.class);

	/**
	 * Rejects a resource attribute that cannot be used as a single path component.
	 * <p>
	 * The locale, style and variation are appended to the resource lookup path by
	 * {@link org.apache.wicket.core.util.resource.locator.ResourceNameIterator}, as
	 * {@code <path>_<variation>_<style>_<locale>}. A value containing a path separator would
	 * therefore contribute more than one component and the lookup would resolve in a different
	 * directory than the resource it belongs to. None of the three can legitimately contain one.
	 *
	 * @param attribute
	 *            the attribute, may be {@code null}
	 * @param attributeName
	 *            the attribute's name, used for logging
	 * @return the attribute, or {@code null} if it contains {@code /}, {@code \}, {@code ..} or a
	 *         NUL character
	 */
	public static String rejectPathSeparators(final String attribute, final String attributeName)
	{
		if (attribute == null)
		{
			return null;
		}

		if (attribute.contains("/") || attribute.contains("\\") || attribute.contains("..") ||
			attribute.contains("\0"))
		{
			log.warn("Ignoring the {} because it contains a path separator or NUL: {}",
				attributeName, Strings.replaceControlCharacters(attribute, '?'));

			return null;
		}

		return attribute;
	}

	/**
	 * Rejects a locale whose {@link Locale#toString()} cannot be used as a single path component.
	 *
	 * @param locale
	 *            the locale, may be {@code null}
	 * @return the locale, or {@code null} if its string representation contains a path separator
	 *
	 * @see #rejectPathSeparators(String, String)
	 */
	public static Locale rejectPathSeparators(final Locale locale)
	{
		if (locale == null)
		{
			return locale;
		}

		// Every resource lookup validates the locale, and Locale#toString() builds a new string
		// each time it is called. Without a variant, a script or extensions it returns nothing but
		// the language and the country joined by '_', so inspecting those two directly is
		// equivalent and allocates nothing. Richer locales are rare and take the general route.
		if (locale.getVariant().isEmpty() && locale.getScript().isEmpty() &&
			locale.getExtensionKeys().isEmpty())
		{
			if (isPathComponent(locale.getLanguage()) && isPathComponent(locale.getCountry()))
			{
				return locale;
			}

			log.warn("Ignoring the locale because it contains a path separator or NUL: {}",
				Strings.replaceControlCharacters(locale.toString(), '?'));

			return null;
		}

		return rejectPathSeparators(locale.toString(), "locale") != null ? locale : null;
	}

	/**
	 * @return whether the value can be used as a single path component, i.e. contains none of
	 *         {@code /}, {@code \}, {@code ..} or a NUL character
	 */
	private static boolean isPathComponent(final String value)
	{
		for (int i = 0; i < value.length(); i++)
		{
			char c = value.charAt(i);
			if (c == '/' || c == '\\' || c == '\0' ||
				(c == '.' && i > 0 && value.charAt(i - 1) == '.'))
			{
				return false;
			}
		}

		return true;
	}

	/**
	 * Reads resource reference attributes (style, locale, variation) encoded in the given string.
	 * 
	 * @param encodedAttributes
	 * 			the string containing the resource attributes
	 * @return the encoded attributes
	 * 
	 * @see ResourceReference.UrlAttributes
	 */
	public static ResourceReference.UrlAttributes decodeResourceReferenceAttributes(String encodedAttributes)
	{
		Locale locale = null;
		String style = null;
		String variation = null;

		if (Strings.isEmpty(encodedAttributes) == false)
		{
			String split[] = Strings.split(encodedAttributes, '-');
			locale = parseLocale(rejectPathSeparators(split[0], "locale"));
			if (split.length == 2)
			{
				style = rejectPathSeparators(
					Strings.defaultIfEmpty(unescapeAttributesSeparator(split[1]), null), "style");
			}
			else if (split.length == 3)
			{
				style = rejectPathSeparators(
					Strings.defaultIfEmpty(unescapeAttributesSeparator(split[1]), null), "style");
				variation = rejectPathSeparators(
					Strings.defaultIfEmpty(unescapeAttributesSeparator(split[2]), null),
					"variation");
			}
		}
		return new ResourceReference.UrlAttributes(locale, style, variation);
	}
	
	/**
	 * Reads resource reference attributes (style, locale, variation) encoded in the given URL. 
	 * 
	 * @param url
	 * 			the url containing the resource attributes
	 * @return the encoded attributes
	 * 
	 * @see ResourceReference.UrlAttributes
	 */
	public static ResourceReference.UrlAttributes decodeResourceReferenceAttributes(Url url)
	{
		Args.notNull(url, "url");
	
		if (url.getQueryParameters().size() > 0)
		{
			Url.QueryParameter param = url.getQueryParameters().get(0);
			if (Strings.isEmpty(param.getValue()))
			{
				return decodeResourceReferenceAttributes(param.getName());
			}
		}
		return new ResourceReference.UrlAttributes(null, null, null);
	}

	/**
	 * Encodes the given resource reference attributes returning the corresponding textual representation.
	 * 
	 * @param attributes
	 * 		the resource reference attributes to encode
	 * @return the textual representation for the given attributes
	 * 
	 * @see ResourceReference.UrlAttributes
	 */
	public static String encodeResourceReferenceAttributes(ResourceReference.UrlAttributes attributes)
	{
		if (attributes == null ||
			(attributes.getLocale() == null && attributes.getStyle() == null && attributes.getVariation() == null))
		{
			return null;
		}
		else
		{
			StringBuilder res = new StringBuilder(32);
			if (attributes.getLocale() != null)
			{
				res.append(attributes.getLocale());
			}
			boolean styleEmpty = Strings.isEmpty(attributes.getStyle());
			if (!styleEmpty)
			{
				res.append('-');
				res.append(escapeAttributesSeparator(attributes.getStyle()));
			}
			if (!Strings.isEmpty(attributes.getVariation()))
			{
				if (styleEmpty)
				{
					res.append("--");
				}
				else
				{
					res.append('-');
				}
				res.append(escapeAttributesSeparator(attributes.getVariation()));
			}
			return res.toString();
		}
	}

	/**
	 * Encodes the attributes of the given resource reference in the specified url.
	 * 
	 * @param url
	 * 			the resource reference attributes to encode
	 * @param reference
	 * 
	 * @see ResourceReference.UrlAttributes
	 * @see Url
	 */
	public static void encodeResourceReferenceAttributes(Url url, ResourceReference reference)
	{
		Args.notNull(url, "url");
		Args.notNull(reference, "reference");

		String encoded = encodeResourceReferenceAttributes(reference.getUrlAttributes());
		if (!Strings.isEmpty(encoded))
		{
			url.getQueryParameters().add(new Url.QueryParameter(encoded, ""));
		}
	}

	/**
	 * Escapes the <em>-</em> attribute separator in a style or variation, so the result contains no
	 * <em>-</em>. Any occurrence of <em>~</em> is encoded as <em>~~</em> and a <em>-</em> as
	 * <em>~</em>, or as <em>~.</em> when it is followed by <em>-</em>, <em>~</em> or <em>.</em>,
	 * which keeps the encoding reversible by {@link #unescapeAttributesSeparator(String)}.
	 *
	 * @param attribute
	 *      the attribute to escape, may be {@code null}
	 * @return the attribute with escaped separator character, or {@code null} if the attribute is
	 *         {@code null}
	 */
	public static CharSequence escapeAttributesSeparator(String attribute)
	{
		if (attribute == null)
		{
			return null;
		}

		int length = attribute.length();
		StringBuilder escaped = new StringBuilder(length + 8);
		for (int i = 0; i < length; i++)
		{
			char c = attribute.charAt(i);
			if (c == '~')
			{
				escaped.append("~~");
			}
			else if (c == '-')
			{
				char next = i + 1 < length ? attribute.charAt(i + 1) : 0;
				escaped.append(next == '-' || next == '~' || next == '.' ? "~." : "~");
			}
			else
			{
				escaped.append(c);
			}
		}
		return escaped;
	}

	/**
	 * Parses the string representation of a {@link java.util.Locale} (for example 'en_GB').
	 * 
	 * @param locale
	 * 		the string representation of a {@link java.util.Locale}
	 * @return the corresponding {@link java.util.Locale} instance
	 */
	public static Locale parseLocale(String locale)
	{
		if (Strings.isEmpty(locale))
		{
			return null;
		}
		else
		{
			String parts[] = locale.toLowerCase(Locale.ROOT).split("_", 3);
			if (parts.length == 1)
			{
				return Locale.of(parts[0]);
			}
			else if (parts.length == 2)
			{
				return Locale.of(parts[0], parts[1]);
			}
			else if (parts.length == 3)
			{
				return Locale.of(parts[0], parts[1], parts[2]);
			}
			else
			{
				return null;
			}
		}
	}

	/**
	 * read string with platform default encoding from resource stream
	 * 
	 * @param resourceStream
	 * @return string read from resource stream
	 * 
	 * @see #readString(org.apache.wicket.util.resource.IResourceStream, java.nio.charset.Charset)
	 */
	public static String readString(IResourceStream resourceStream)
	{
		return readString(resourceStream, null);
	}

	/**
	 * read string with specified encoding from resource stream
	 * 
	 * @param resourceStream
	 *            string source
	 * @param charset
	 *            charset for the string encoding (use <code>null</code> for platform default)
	 * @return string read from resource stream
	 */
	public static String readString(IResourceStream resourceStream, Charset charset)
	{
		try
		{
			InputStream stream = resourceStream.getInputStream();

			try
			{
				byte[] bytes = IOUtils.toByteArray(stream);

				if (charset == null)
                                {
					charset = Charset.defaultCharset();
                                }

				return new String(bytes, charset.name());
			}
			finally
			{
				resourceStream.close();
			}
		}
		catch (IOException e)
		{
			throw new WicketRuntimeException("failed to read string from " + resourceStream, e);
		}
		catch (ResourceStreamNotFoundException e)
		{
			throw new WicketRuntimeException("failed to locate stream from " + resourceStream, e);
		}
	}

	/**
	 * Reverts the escaping applied by {@linkplain #escapeAttributesSeparator(String)}: <em>~~</em>
	 * becomes <em>~</em>, and <em>~.</em> or any other <em>~</em> becomes <em>-</em>. Every input
	 * is accepted; one that was not produced by the escaping is decoded by the same rules.
	 *
	 * @param attribute
	 *      the attribute to unescape, may be {@code null}
	 * @return the attribute with the separator characters restored, or {@code null} if the
	 *         attribute is {@code null}
	 */
	public static String unescapeAttributesSeparator(String attribute)
	{
		if (attribute == null)
		{
			return null;
		}

		int length = attribute.length();
		StringBuilder unescaped = new StringBuilder(length);
		for (int i = 0; i < length; i++)
		{
			char c = attribute.charAt(i);
			if (c != '~')
			{
				unescaped.append(c);
				continue;
			}

			char next = i + 1 < length ? attribute.charAt(i + 1) : 0;
			unescaped.append(next == '~' ? '~' : '-');
			if (next == '~' || next == '.')
			{
				i++;
			}
		}
		return unescaped.toString();
	}

	private ResourceUtil()
	{
		// no-op
	}
}
