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

import org.apache.wicket.Component;
import org.apache.wicket.MarkupContainer;
import org.apache.wicket.markup.IMarkupCacheKeyProvider;
import org.apache.wicket.markup.IMarkupResourceStreamProvider;
import org.apache.wicket.markup.html.WebPage;
import org.apache.wicket.util.resource.IResourceStream;
import org.apache.wicket.util.resource.StringResourceStream;

/**
 * A page with the islands a test gives, each in a <code>div</code> of its own, and the head markup
 * it gives. Any other child a test adds is rendered as a link.
 */
public class IslandsPage extends WebPage
	implements
		IMarkupResourceStreamProvider,
		IMarkupCacheKeyProvider
{
	private static final long serialVersionUID = 1L;

	private final String head;

	/**
	 * @param head
	 *            the markup of the page's head
	 * @param islands
	 *            the islands
	 */
	public IslandsPage(String head, Island<?>... islands)
	{
		this.head = head;
		add(islands);
	}

	@Override
	public IResourceStream getMarkupResourceStream(MarkupContainer container,
		Class<?> containerClass)
	{
		StringBuilder body = new StringBuilder();
		for (Component child : this)
		{
			if (child.isAuto())
			{
				continue;
			}
			String tag = child instanceof Island ? "div" : "a";
			body.append('<').append(tag).append(" wicket:id=\"").append(child.getId()).append(
				"\"></").append(tag).append('>');
		}
		return new StringResourceStream(
			"<html><head>" + head + "</head><body>" + body + "</body></html>");
	}

	@Override
	public String getCacheKey(MarkupContainer container, Class<?> containerClass)
	{
		return null;
	}
}
