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
package org.apache.wicket.core.util.crypt;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.apache.wicket.Session;
import org.apache.wicket.ThreadContext;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * Tests for {@link KeyInSessionSunJceCryptFactory}.
 */
class KeyInSessionSunJceCryptFactoryTest extends WicketTestCase
{
	/**
	 * Two requests of a session that both need the key first have to end up with the same one:
	 * what either of them encrypted has to stay readable for the rest of the session.
	 */
	@Test
	@Timeout(value = 30, unit = TimeUnit.SECONDS)
	void keyInSessionIsStableWhenRequestsGenerateItConcurrently() throws Exception
	{
		tester.getSession().bind();
		ThreadContext requestContext = ThreadContext.get(false);
		AtomicReference<Thread> otherRequest = new AtomicReference<>();
		AtomicReference<String> encryptedByOther = new AtomicReference<>();

		KeyInSessionSunJceCryptFactory factory = new KeyInSessionSunJceCryptFactory()
		{
			@Override
			protected CryptData generateKey(Session session)
			{
				Thread thread = otherRequest.getAndSet(null);
				if (thread != null)
				{
					thread.start();
					while (thread.isAlive() && thread.getState() != Thread.State.BLOCKED)
					{
						Thread.onSpinWait();
					}
				}
				return super.generateKey(session);
			}
		};

		Thread thread = new Thread(() -> {
			ThreadContext.restore(requestContext);
			encryptedByOther.set(factory.newCrypt().encryptUrlSafe("other"));
		});
		otherRequest.set(thread);

		String encrypted = factory.newCrypt().encryptUrlSafe("hello");
		thread.join();

		assertEquals("hello", factory.newCrypt().decryptUrlSafe(encrypted));
		assertEquals("other", factory.newCrypt().decryptUrlSafe(encryptedByOther.get()));
	}
}
