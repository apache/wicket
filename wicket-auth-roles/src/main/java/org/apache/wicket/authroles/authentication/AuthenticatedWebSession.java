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

import java.util.concurrent.atomic.AtomicBoolean;

import org.apache.wicket.Session;
import org.apache.wicket.request.Request;

/**
 * Basic authenticated web session. Subclasses must provide a method that authenticates the session
 * based on a username and password, and a method implementation that gets the Roles
 * 
 * @author Jonathan Locke
 */
public abstract class AuthenticatedWebSession extends AbstractAuthenticatedWebSession
{
	private static final long serialVersionUID = 1L;

	/**
	 * @return Current authenticated web session
	 */
	public static AuthenticatedWebSession get()
	{
		return (AuthenticatedWebSession)Session.get();
	}

	/** True when the user is signed in */
	private final AtomicBoolean signedIn = new AtomicBoolean(false);

	/**
	 * Construct.
	 * 
	 * @param request
	 *            The current request object
	 */
	public AuthenticatedWebSession(Request request)
	{
		super(request);
	}

	/**
	 * Try to sign in the user. It'll call {@link #authenticate(String, String)} to do the real work
	 * and that is what you need to subclass to provide your own authentication mechanism.
	 * <p>
	 * Every successful authentication renews the session id through
	 * {@link Session#changeSessionId()}, not only the first one, so that an id that was known
	 * before the authentication is never carried into the authenticated session.
	 * 
	 * @param username
	 * @param password
	 * @return true, if logon was successful
	 */
	public final boolean signIn(final String username, final String password)
	{
		boolean authenticated = authenticate(username, password);

		if (!authenticated && signedIn.get())
		{
			signOut();
		}
		else if (authenticated)
		{
			changeSessionId();

			if (signedIn.compareAndSet(false, true))
			{
				bind();
			}
		}
		return authenticated;
	}

	/**
	 * Actual authentication check, has to be implemented by subclasses.
	 * 
	 * @param username
	 *            The username
	 * @param password
	 *            The password
	 * @return True if the user was authenticated successfully
	 */
	protected abstract boolean authenticate(final String username, final String password);

	/**
	 * Signs the session in or out without passing credentials to
	 * {@link #authenticate(String, String)}. This supports sign ins where the user was identified by
	 * other means, such as a persistent login (remember me) token, an external single sign on, or a
	 * client certificate.
	 * <p>
	 * Signing in ({@code value} is {@code true}) is treated like a successful
	 * {@link #signIn(String, String)}: the session id is renewed through
	 * {@link Session#changeSessionId()} on every call, not only the first one, and the session is
	 * bound, so that an id that was known before the sign in is never carried into the signed in
	 * session.
	 * <p>
	 * Signing out ({@code value} is {@code false}) only clears the signed in flag. The session and its
	 * id are kept. Use {@link #signOut()} to end the session as well.
	 * <p>
	 * It is protected (and not public) to enforce that such authentication gets implemented in a
	 * subclass (like you need to implement {@link #authenticate(String, String)} for 'normal'
	 * authentication).
	 * 
	 * @see #authenticate(String, String)
	 * 
	 * @param value
	 *            {@code true} to sign the session in, {@code false} to clear the signed in flag
	 */
	protected final void signIn(boolean value)
	{
		if (value)
		{
			changeSessionId();

			if (signedIn.compareAndSet(false, true))
			{
				bind();
			}
		}
		else
		{
			signedIn.set(false);
		}
	}

	/**
	 * @return true, if user is signed in
	 */
	@Override
	public final boolean isSignedIn()
	{
		return signedIn.get();
	}

	/**
	 * Sign the user out.
	 * <p>This method is an alias of {@link #invalidate()}</p>
	 */
	public void signOut()
	{
		invalidate();
	}

	/**
	 * Call signOut() and remove the logon data from where ever they have been persisted (e.g.
	 * Cookies)
	 */
	@Override
	public void invalidate()
	{
		signedIn.set(false);
		super.invalidate();
	}
}
