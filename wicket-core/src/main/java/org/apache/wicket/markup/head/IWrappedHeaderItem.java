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
 * An interface for all HeaderItems which delegate to another HeaderItem and can re-wrap an existing
 * item.
 * 
 * @since 6.0
 */
public interface IWrappedHeaderItem
{
	/**
	 * @return the wrapped header item
	 */
	HeaderItem getWrapped();

	/**
	 * Wraps an existing HeaderItem. The result replaces this wrapper when its item is rendered with
	 * a CSP nonce or from a bundle, so it has to be of the same type and behave the same: a subclass
	 * of a wrapper that overrides {@code render} has to override this method as well.
	 * 
	 * @param item
	 *            The item to wrap
	 * @return the wrapped header item
	 */
	HeaderItem wrap(HeaderItem item);
}
