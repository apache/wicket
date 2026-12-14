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
package org.apache.wicket.devutils.inspector;

import java.util.List;

import org.apache.wicket.protocol.http.IRequestLogger;
import org.apache.wicket.protocol.http.IRequestLogger.RequestData;
import org.apache.wicket.protocol.http.RequestLogger;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Tests for {@link RequestsPage}.
 */
class RequestsPageTest extends WicketTestCase
{
	@BeforeEach
	void enableDevelopmentUtilities()
	{
		tester.getApplication().getDebugSettings().setDevelopmentUtilitiesEnabled(true);
	}

	@Test
	void alteredObjectsAreEscaped()
	{
		RequestData requestData = new RequestData();
		requestData.setSessionId("session");
		requestData.setTimeTaken(1);
		requestData.setSessionSize(1);
		requestData.addEntry("<b>altered</b>");

		tester.startPage(new FixedRequestsPage(requestData));

		tester.assertContains("&lt;b&gt;altered&lt;/b&gt;");
		tester.assertContainsNot("<b>altered</b>");
	}

	private static class FixedRequestsPage extends RequestsPage
	{
		private static final long serialVersionUID = 1L;

		private final RequestData requestData;

		FixedRequestsPage(RequestData requestData)
		{
			super(null);
			this.requestData = requestData;
		}

		@Override
		IRequestLogger getRequestLogger()
		{
			return new RequestLogger()
			{
				@Override
				public List<RequestData> getRequests()
				{
					return List.of(requestData);
				}
			};
		}
	}
}
