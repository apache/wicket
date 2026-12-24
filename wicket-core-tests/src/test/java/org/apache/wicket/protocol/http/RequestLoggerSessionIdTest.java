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
package org.apache.wicket.protocol.http;

import static org.assertj.core.api.Assertions.assertThat;

import org.apache.wicket.protocol.http.IRequestLogger.RequestData;
import org.apache.wicket.session.SessionIdFingerprint;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Tests that the request log does not give away the ids of the sessions.
 */
class RequestLoggerSessionIdTest
{
	private static final String SESSION_ID = "node01p87c5424zjuvd57kljcu2bwa0";

	private final RequestData request = new RequestData();

	@BeforeEach
	void setUp()
	{
		request.setTimeTaken(1L);
		request.setSessionId(SESSION_ID);
		request.setSessionSize(0L);
	}

	@Test
	void theLogEntryHasTheFingerprintOfTheSession()
	{
		assertThat(new RequestLogger().createRequestData(request, null)).doesNotContain(SESSION_ID)
			.contains("sessionid=\"" + SessionIdFingerprint.of(SESSION_ID) + "\"");
	}

	@Test
	void theRequestDataIsPrintedWithTheFingerprintOfTheSession()
	{
		assertThat(request.toString()).doesNotContain(SESSION_ID)
			.contains("sessionid=" + SessionIdFingerprint.of(SESSION_ID));
	}
}
