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

import org.apache.wicket.WicketRuntimeException;

/**
 * Abstract base class for all {@link HeaderItem}s that have a <em>nonce</em> to
 * allow the browser to check <em>Content Security Policy</em> (CSP) .
 * 
 * @author svenmeier
 */
public abstract class AbstractCspHeaderItem extends HeaderItem implements Cloneable
{
	private static final long serialVersionUID = 1L;

	/**
	 * CSP Nonce
	 */
	private String nonce;

	/**
	 * @return CSP nonce
	 */
	public String getNonce()
	{
		return nonce;
	}

	/**
	 * Set the CSP nonce
	 * 
	 * @param nonce
	 * @return {@code this} object, for method chaining
	 */
	public AbstractCspHeaderItem setNonce(String nonce)
	{
		this.nonce = nonce;
		return this;
	}

	/**
	 * Returns a copy of this item with the given nonce. A nonce belongs to a single response, while
	 * an item can be rendered by many requests at the same time: a bundle of
	 * {@link org.apache.wicket.ResourceBundles}, for example, or an item kept in a constant. The
	 * copy is a shallow {@link #clone()}, so a subclass shares the objects in its fields with it.
	 * An item that passes its nonce on to another item has to override this method to do so in the
	 * copy.
	 *
	 * @param nonce
	 *            the CSP nonce of the response that the copy is rendered to
	 * @return the copy, this item is not changed
	 * @since 10.14.0
	 */
	public AbstractCspHeaderItem withNonce(String nonce)
	{
		try
		{
			AbstractCspHeaderItem copy = (AbstractCspHeaderItem)clone();
			copy.setNonce(nonce);
			return copy;
		}
		catch (CloneNotSupportedException e)
		{
			throw new WicketRuntimeException(e);
		}
	}
}