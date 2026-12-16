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
package org.apache.wicket.examples.islands.angular;

import org.apache.wicket.examples.WicketExamplePage;
import org.apache.wicket.islands.Island;
import org.apache.wicket.markup.html.link.BookmarkablePageLink;

/**
 * The list screen: a Wicket page that is one island. The island loads the rooms itself, through
 * the page-less endpoint <code>rooms</code>, so the page holds no state and has no versions.
 */
public class RoomsPage extends WicketExamplePage
{
	private static final long serialVersionUID = 1L;

	public RoomsPage()
	{
		add(new Island<Void>("rooms", "rooms-list", () -> null).usePageless("rooms"));
		add(new BookmarkablePageLink<>("bookings", BookingsPage.class));
	}
}
