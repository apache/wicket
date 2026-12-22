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
package org.apache.wicket.core.util.file;

import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import jakarta.servlet.ServletContext;

import org.apache.wicket.core.util.resource.UrlResourceStream;
import org.apache.wicket.util.file.IResourceFinder;
import org.apache.wicket.util.resource.IResourceStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


/**
 * An {@link IResourceFinder} that looks in a folder in the webapp context path. It will
 * <em>not</em> load files inside WEB-INF.
 * 
 * @author Johan Compagner
 * @author Carl-Eric Menzel
 */
public final class WebApplicationPath implements IResourceFinder
{
	private final static Logger log = LoggerFactory.getLogger(WebApplicationPath.class);

	private static final String WEB_INF = "WEB-INF";

	/** The web apps servlet context */
	private final ServletContext servletContext;

	private final String path;

	private final List<String> baseSegments;

	/**
	 * Constructor
	 * 
	 * @param servletContext
	 *            The webapplication context where the resources must be loaded from
	 * @param path
	 *            The path inside the app context where to look.
	 */
	public WebApplicationPath(final ServletContext servletContext, String path)
	{
		this.servletContext = servletContext;
		if (!path.startsWith("/"))
		{
			path = "/" + path;
		}
		if (!path.endsWith("/"))
		{
			path += "/";
		}
		this.path = path;
		this.baseSegments = Collections.unmodifiableList(parseBaseSegments(path));
	}


	/**
	 * 
	 * @see org.apache.wicket.util.file.IResourceFinder#find(Class, String)
	 */
	@Override
	public IResourceStream find(final Class<?> clazz, final String pathname)
	{
		String normalizedPath = normalizePath(pathname);
		if (normalizedPath == null)
		{
			return null;
		}

		IResourceStream resourceStream = null;
		try
		{
			final URL url = servletContext.getResource(normalizedPath);
			if (url != null)
			{
				resourceStream = new UrlResourceStream(url);
			}
		}
		catch (Exception ex)
		{
			// ignore, file couldn't be found
		}

		return resourceStream;
	}

	private String normalizePath(final String pathname)
	{
		if (pathname == null || pathname.isEmpty() || pathname.indexOf('\0') >= 0)
		{
			return null;
		}

		List<String> segments = new ArrayList<>(baseSegments);
		int baseDepth = baseSegments.size();
		String unified = pathname.replace('\\', '/');
		int start = 0;
		int len = unified.length();
		while (start < len)
		{
			int end = unified.indexOf('/', start);
			if (end < 0)
			{
				end = len;
			}
			String segment = unified.substring(start, end);
			start = end + 1;

			if (segment.isEmpty() || ".".equals(segment))
			{
				continue;
			}
			if ("..".equals(segment))
			{
				if (segments.size() <= baseDepth)
				{
					return null;
				}
				segments.remove(segments.size() - 1);
			}
			else
			{
				segments.add(segment);
			}
		}

		if (segments.size() <= baseDepth || WEB_INF.equalsIgnoreCase(segments.get(0)))
		{
			return null;
		}

		return "/" + String.join("/", segments);
	}

	private static List<String> parseBaseSegments(final String basePath)
	{
		List<String> segments = new ArrayList<>();
		String unified = basePath.replace('\\', '/');
		int start = 0;
		int len = unified.length();
		while (start < len)
		{
			int end = unified.indexOf('/', start);
			if (end < 0)
			{
				end = len;
			}
			String segment = unified.substring(start, end);
			start = end + 1;

			if (!segment.isEmpty() && !".".equals(segment))
			{
				if ("..".equals(segment))
				{
					if (!segments.isEmpty())
					{
						segments.remove(segments.size() - 1);
					}
				}
				else
				{
					segments.add(segment);
				}
			}
		}
		return segments;
	}


	/**
	 * @see java.lang.Object#toString()
	 */
	@Override
	public String toString()
	{
		return "[webapppath: " + path + "]";
	}
}
