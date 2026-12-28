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
package org.apache.wicket.markup.head;

/**
 * A special {@link StringHeaderItem} that is used for the &lt;head&gt; of a page, including the
 * &lt;wicket:head&gt; for subclasses of a page.
 * <p>
 * Like any {@link StringHeaderItem}, <b>the string is written to the &lt;head&gt; as is, without
 * escaping</b>. It is meant to carry markup taken from the page's markup files.
 * </p>
 * 
 * @author papegaaij
 */
public class PageHeaderItem extends StringHeaderItem
{

	/**
	 * Construct.
	 * 
	 * @param string
	 *            markup to be rendered to head as is, without escaping
	 */
	public PageHeaderItem(CharSequence string)
	{
		super(string);
	}

	@Override
	public String toString()
	{
		return "PageHeaderItem(" + getString() + ")";
	}
}
