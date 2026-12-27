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
package org.apache.wicket.settings;

/**
 * The pages that can be requested with a URL that contains the name of their class, such as
 * {@code /wicket/bookmarkable/com.example.MyPage}.
 *
 * @see SecuritySettings#setPageClassUrls(PageClassUrls)
 * @since 12.0.0
 */
public enum PageClassUrls
{
	/**
	 * All pages, including the mounted ones.
	 */
	ALL,

	/**
	 * Only the pages for which Wicket generates such a URL itself. A page that is mounted, directly
	 * or with its package, can be requested only on its mount. When a mount has a required parameter
	 * and the URL does not contain it, Wicket cannot generate the URL of the mount, and the page can
	 * still be requested with the name of its class.
	 */
	UNMOUNTED,

	/**
	 * No pages.
	 */
	NONE
}
