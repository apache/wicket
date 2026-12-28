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
package org.apache.wicket.authroles.authentication;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.apache.wicket.Page;
import org.apache.wicket.authroles.authentication.pages.UsernamePasswordPage;
import org.apache.wicket.authroles.authorization.strategies.role.Roles;
import org.apache.wicket.markup.html.WebPage;
import org.apache.wicket.protocol.http.mock.MockHttpSession;
import org.apache.wicket.request.Request;
import org.apache.wicket.util.tester.DummyHomePage;
import org.apache.wicket.util.tester.WicketTester;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Tests that {@link AuthenticatedWebSession#signIn(String, String)} and
 * {@link AuthenticatedWebSession#signIn(boolean)} renew the session id, so that an id that was known
 * before the session was signed in cannot be used afterwards.
 */
class SignInSessionIdTest
{
	private static final String PASSWORD = "secret";

	private WicketTester tester;

	private TestSession session;

	/**
	 * Gives the session a container session of its own, so that it is not temporary and
	 * {@link org.apache.wicket.Session#changeSessionId()} is not a no-op.
	 */
	@BeforeEach
	void bindTheSession()
	{
		tester = new WicketTester(new TestApplication());

		MockHttpSession httpSession = (MockHttpSession)tester.getRequest().getSession();
		httpSession.setTemporary(false);

		session = (TestSession)tester.getSession();
		session.bind();
	}

	@AfterEach
	void destroyTester()
	{
		tester.destroy();
	}

	/**
	 * The first authentication of a session renews its id.
	 */
	@Test
	void firstSignInRenewsTheSessionId()
	{
		String anonymousId = session.getId();
		assertNotNull(anonymousId, "the session has to be bound for its id to mean anything");

		assertTrue(session.signIn("user", PASSWORD));

		assertEquals("user", session.getUser());
		assertNotEquals(anonymousId, session.getId(),
			"the first authentication has to renew the session id");
	}

	/**
	 * So does every authentication after it. A session that is already signed in keeps its id
	 * otherwise, and whoever knew that id keeps a usable one for the session the second
	 * authentication signed in.
	 */
	@Test
	void everyFurtherSignInRenewsTheSessionIdAgain()
	{
		assertTrue(session.signIn("first", PASSWORD));
		String firstId = session.getId();

		assertTrue(session.signIn("second", PASSWORD));

		assertEquals("second", session.getUser());
		assertTrue(session.isSignedIn());
		assertNotEquals(firstId, session.getId(),
			"authenticating again has to renew the session id as well");
	}

	/**
	 * An authentication that fails still signs the session out, whatever it was before.
	 */
	@Test
	void failedSignInSignsTheSessionOut()
	{
		assertTrue(session.signIn("user", PASSWORD));

		assertFalse(session.signIn("user", "wrong"));

		assertFalse(session.isSignedIn());
	}

	/**
	 * Signing a session in without credentials, as a persistent login token or an external sign in
	 * does, renews its id just like an authentication does.
	 */
	@Test
	void tokenSignInRenewsTheSessionId()
	{
		String anonymousId = session.getId();
		assertNotNull(anonymousId, "the session has to be bound for its id to mean anything");

		session.signIn(true);

		assertTrue(session.isSignedIn());
		assertNotEquals(anonymousId, session.getId(),
			"signing the session in has to renew the session id");
	}

	/**
	 * And it does so every time, also on a session that is already signed in.
	 */
	@Test
	void everyFurtherTokenSignInRenewsTheSessionIdAgain()
	{
		session.signIn(true);
		String firstId = session.getId();

		session.signIn(true);

		assertTrue(session.isSignedIn());
		assertNotEquals(firstId, session.getId(),
			"signing the session in again has to renew the session id as well");
	}

	/**
	 * A session that was signed in with a password and is then signed in by other means gets a new
	 * id for the second sign in too.
	 */
	@Test
	void tokenSignInAfterPasswordSignInRenewsTheSessionId()
	{
		assertTrue(session.signIn("user", PASSWORD));
		String passwordId = session.getId();

		session.signIn(true);

		assertTrue(session.isSignedIn());
		assertNotEquals(passwordId, session.getId(),
			"signing the session in has to renew the session id after a password sign in as well");
	}

	/**
	 * An application that already renews the id itself before signing the session in keeps working:
	 * the id is simply renewed a second time.
	 */
	@Test
	void renewalByTheApplicationBeforeTokenSignInStillWorks()
	{
		String anonymousId = session.getId();

		session.changeSessionId();
		String renewedId = session.getId();
		assertNotEquals(anonymousId, renewedId);

		session.signIn(true);

		assertTrue(session.isSignedIn());
		assertNotNull(session.getId());
		assertNotEquals(anonymousId, session.getId(),
			"the id known before the sign in must not be the id of the signed in session");
	}

	/**
	 * Clearing the flag only clears the flag: the session keeps its id and stays bound.
	 */
	@Test
	void tokenSignOutKeepsTheSessionId()
	{
		session.signIn(true);
		String signedInId = session.getId();

		session.signIn(false);

		assertFalse(session.isSignedIn());
		assertEquals(signedInId, session.getId());
	}

	/**
	 * A session that has no container session yet gets one when it is signed in, so that the sign in
	 * outlives the request.
	 */
	@Test
	void tokenSignInBindsATemporarySession()
	{
		tester.destroy();
		tester = new WicketTester(new TestApplication());
		TestSession temporarySession = (TestSession)tester.getSession();
		assertTrue(temporarySession.isTemporary(), "the session must not be bound yet");

		temporarySession.signIn(true);

		assertTrue(temporarySession.isSignedIn());
		assertFalse(temporarySession.isTemporary(), "signing the session in has to bind it");
	}

	/**
	 * A session that remembers who it authenticated last.
	 */
	public static class TestSession extends AuthenticatedWebSession
	{
		private static final long serialVersionUID = 1L;

		private String user;

		/**
		 * Construct.
		 *
		 * @param request
		 *            the current web request
		 */
		public TestSession(Request request)
		{
			super(request);
		}

		@Override
		protected boolean authenticate(String username, String password)
		{
			if (PASSWORD.equals(password))
			{
				user = username;
				return true;
			}
			return false;
		}

		@Override
		public Roles getRoles()
		{
			return isSignedIn() ? new Roles("USER") : new Roles();
		}

		String getUser()
		{
			return user;
		}
	}

	private static class TestApplication extends AuthenticatedWebApplication
	{
		@Override
		protected Class<? extends AbstractAuthenticatedWebSession> getWebSessionClass()
		{
			return TestSession.class;
		}

		@Override
		protected Class<? extends WebPage> getSignInPageClass()
		{
			return UsernamePasswordPage.class;
		}

		@Override
		public Class<? extends Page> getHomePage()
		{
			return DummyHomePage.class;
		}
	}
}
