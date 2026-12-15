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
package org.apache.wicket.tus;

import java.io.Serializable;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Objects;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Signs the grants of the resumable uploads with HMAC-SHA256, the signature in URL-safe Base64,
 * and checks them in constant time.
 * <p>
 * The key decides how long a grant holds. One the application keeps, from a file, a property or
 * a vault for example, lets a page go on with the uploads of its owner after the session that
 * rendered it ended, and after a restart of the application or on another node of a cluster too:
 *
 * <pre>
 * registry.setGrantSigner(new HmacGrantSigner(() -&gt; key));
 * </pre>
 *
 * {@link #random()} makes a key of its own, which the application keeps in memory: it holds beyond
 * the sessions, but not beyond a restart. A subclass may keep a key in each HTTP session, which
 * ends with it, see {@link #HmacGrantSigner(KeySource, KeySource)}; it then overrides
 * {@link #isBoundToSession()} to return {@code true}, else its grants expire after the expiry of
 * the uploads of an owner other than the session, see {@link UploadRegistry#getGrantExpiry()}.
 *
 * @since 12.0.0
 */
public class HmacGrantSigner implements IUploadGrantSigner
{
	private static final long serialVersionUID = 1L;

	/** The length of a key at least, in bytes: that of the hash of HMAC-SHA256. */
	public static final int MIN_KEY_LENGTH = 32;

	private static final String ALGORITHM = "HmacSHA256";

	private final KeySource signingKey;

	private final KeySource verifyingKey;

	/**
	 * Gives a key whenever a grant is signed or checked.
	 */
	@FunctionalInterface
	public interface KeySource extends Serializable
	{
		/**
		 * @return the key, {@code null} for none
		 */
		byte[] get();
	}

	/**
	 * @param key
	 *            gives the key, of {@link #MIN_KEY_LENGTH} bytes at least, whenever a grant is
	 *            signed or checked
	 */
	public HmacGrantSigner(KeySource key)
	{
		this(Objects.requireNonNull(key, "key"), key);
	}

	/**
	 * Creates a signer whose key to check with may be missing: one made for the HTTP session when
	 * it first signs a grant, for example, which a session that never rendered a grant has not.
	 *
	 * @param signingKey
	 *            gives the key to sign with, of {@link #MIN_KEY_LENGTH} bytes at least
	 * @param verifyingKey
	 *            gives the key to check with; the key it gives is {@code null} when there is none,
	 *            and then no grant holds
	 */
	protected HmacGrantSigner(KeySource signingKey, KeySource verifyingKey)
	{
		this.signingKey = Objects.requireNonNull(signingKey, "signingKey");
		this.verifyingKey = Objects.requireNonNull(verifyingKey, "verifyingKey");
	}

	/**
	 * @return a signer with a random key of its own, which the application keeps in memory: its
	 *         grants hold beyond the HTTP sessions, but not beyond a restart of the application,
	 *         nor on another node of a cluster
	 */
	public static HmacGrantSigner random()
	{
		byte[] key = newKey();
		return new HmacGrantSigner(() -> key.clone());
	}

	@Override
	public String sign(String text)
	{
		Objects.requireNonNull(text, "text");
		return Base64.getUrlEncoder()
			.withoutPadding()
			.encodeToString(mac(signingKey.get(), text));
	}

	@Override
	public boolean verify(String text, String signature)
	{
		if (text == null || signature == null)
		{
			return false;
		}
		byte[] key = verifyingKey.get();
		if (key == null)
		{
			return false;
		}
		byte[] given;
		try
		{
			given = Base64.getUrlDecoder().decode(signature);
		}
		catch (IllegalArgumentException e)
		{
			return false;
		}
		return MessageDigest.isEqual(mac(key, text), given);
	}

	private static byte[] mac(byte[] key, String text)
	{
		if (key == null || key.length < MIN_KEY_LENGTH)
		{
			throw new IllegalStateException("The key of an " +
				HmacGrantSigner.class.getSimpleName() + " has to have " + MIN_KEY_LENGTH +
				" bytes at least");
		}
		try
		{
			Mac mac = Mac.getInstance(ALGORITHM);
			mac.init(new SecretKeySpec(key, ALGORITHM));
			return mac.doFinal(text.getBytes(StandardCharsets.UTF_8));
		}
		catch (GeneralSecurityException e)
		{
			throw new IllegalStateException("Unable to sign the grant of an upload", e);
		}
	}

	/**
	 * @return a new random key of {@link #MIN_KEY_LENGTH} bytes
	 */
	public static byte[] newKey()
	{
		byte[] key = new byte[MIN_KEY_LENGTH];
		new SecureRandom().nextBytes(key);
		return key;
	}
}
