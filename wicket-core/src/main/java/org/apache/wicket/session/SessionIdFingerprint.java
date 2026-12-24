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
package org.apache.wicket.session;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Stands in for the id of an HTTP session where it leaves the application, in a log file for
 * example. Whoever knows the id of a session can take the session over, but its fingerprint only
 * shows which entries belong to the same session: the id can't be derived from it.
 *
 * @since 12.0.0
 */
public final class SessionIdFingerprint
{
	private static final int LENGTH = 8;

	private SessionIdFingerprint()
	{
	}

	/**
	 * @param sessionId
	 *            the id of an HTTP session, may be {@code null}
	 * @return the start of the SHA-256 digest of the id, as 16 hexadecimal digits, or {@code null}
	 *         without an id
	 */
	public static String of(String sessionId)
	{
		if (sessionId == null)
		{
			return null;
		}
		try
		{
			byte[] digest = MessageDigest.getInstance("SHA-256")
				.digest(sessionId.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest, 0, LENGTH);
		}
		catch (NoSuchAlgorithmException e)
		{
			throw new IllegalStateException("SHA-256 is not available", e);
		}
	}
}
