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
package org.apache.wicket.upload.resumable;

import org.apache.wicket.MetaDataKey;
import org.apache.wicket.Session;
import org.apache.wicket.tus.HmacGrantSigner;

/**
 * Signs the grants of the resumable uploads with HMAC-SHA256 and a random key of the HTTP session,
 * made once the session signs a grant: its grants end with the session, and a session that never
 * rendered a grant has no key to check one with.
 *
 * @see HmacGrantSigner
 * @since 12.0.0
 */
public class SessionGrantSigner extends HmacGrantSigner
{
	private static final long serialVersionUID = 1L;

	private static final MetaDataKey<byte[]> KEY = new MetaDataKey<>()
	{
		private static final long serialVersionUID = 1L;
	};

	/**
	 * Creates the signer.
	 */
	public SessionGrantSigner()
	{
		super(SessionGrantSigner::signingKey, () -> Session.get().getMetaData(KEY));
	}

	private static byte[] signingKey()
	{
		Session session = Session.get();
		// two pages rendered at once make one key, else the second would refuse the first
		synchronized (session)
		{
			byte[] key = session.getMetaData(KEY);
			if (key == null)
			{
				key = newKey();
				session.setMetaData(KEY, key);
			}
			return key;
		}
	}

	/**
	 * @return {@code true}: the key ends with the session
	 */
	@Override
	public boolean isBoundToSession()
	{
		return true;
	}
}
