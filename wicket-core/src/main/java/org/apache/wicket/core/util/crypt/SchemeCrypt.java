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

import java.security.SecureRandom;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

import javax.crypto.SecretKey;

import org.apache.wicket.util.lang.Args;

/**
 * The default {@link ICrypt} implementation. It writes self-describing, authenticated ciphertext
 * of the form {@code marker(1) || scheme-payload} where the marker is the
 * {@link ICryptScheme#id() id} of the scheme that produced the payload.
 * <p>
 * <strong>Encryption</strong> always uses the configured {@code encryptionScheme} (the strongest
 * scheme), either randomized ({@link #encrypt}) or deterministic
 * ({@link #encryptDeterministic}); both write the same format.
 * <strong>Decryption</strong> reads the marker, looks the scheme up in a whitelist and,
 * if allowed, hands the rest to that scheme; otherwise it returns {@code null}. The marker is
 * authenticated as associated data, so it cannot be altered to force a different scheme, and any
 * scheme not in the whitelist is refused &mdash; together these prevent downgrade attacks.
 * <p>
 * To migrate to a stronger scheme, temporarily whitelist the old scheme (so existing data still
 * decrypts) while setting the new scheme as {@code encryptionScheme} (so new data is upgraded),
 * then drop the old scheme from the whitelist once the data has been rewritten.
 */
public class SchemeCrypt implements ICrypt
{
	private final SecretKey key;

	private final SecureRandom random;

	/** Every ciphertext starts with a one-byte marker naming the scheme that produced it. */
	private static final int MARKER_LENGTH = 1;

	private final ICryptScheme encryptionScheme;

	private final Map<Byte, ICryptScheme> allowedSchemes;

	/**
	 * @param key
	 *            the secret key
	 * @param random
	 *            source of randomness for nonces
	 * @param encryptionScheme
	 *            the scheme used for all encryption; always allowed for decryption too
	 * @param whitelistedSchemes
	 *            additional schemes allowed for decryption (may be empty)
	 */
	public SchemeCrypt(SecretKey key, SecureRandom random, ICryptScheme encryptionScheme,
		Collection<? extends ICryptScheme> whitelistedSchemes)
	{
		this.key = Args.notNull(key, "key");
		this.random = Args.notNull(random, "random");
		this.encryptionScheme = Args.notNull(encryptionScheme, "encryptionScheme");
		Args.notNull(whitelistedSchemes, "whitelistedSchemes");

		Map<Byte, ICryptScheme> map = new HashMap<>();
		// the encryption scheme is always allowed for decryption
		map.put(encryptionScheme.id(), encryptionScheme);
		for (ICryptScheme scheme : whitelistedSchemes)
		{
			// refuse two *different* schemes claiming the same id rather than silently overwrite a
			// scheme already mapped (which could displace the encryption scheme and break the
			// "always allowed" guarantee above). Another instance of the same scheme type is
			// equivalent, so it is allowed - the default whitelist reuses the encryption instance.
			ICryptScheme clashing = map.putIfAbsent(scheme.id(), scheme);
			if (clashing != null && clashing.getClass() != scheme.getClass())
			{
				throw new IllegalArgumentException("two schemes share the id " + scheme.id() + ": "
					+ clashing.getClass() + " and " + scheme.getClass());
			}
		}
		this.allowedSchemes = map;
	}

	@Override
	public byte[] encrypt(byte[] plainBytes, byte[] associatedData)
	{
		Args.notNull(plainBytes, "plainBytes");

		byte id = encryptionScheme.id();
		return writeMarker(id,
			encryptionScheme.encrypt(plainBytes, key, aad(id, associatedData), random, MARKER_LENGTH));
	}

	@Override
	public byte[] encryptDeterministic(byte[] plainBytes, byte[] associatedData)
	{
		Args.notNull(plainBytes, "plainBytes");

		byte id = encryptionScheme.id();
		return writeMarker(id, encryptionScheme.encryptDeterministic(plainBytes, key,
			aad(id, associatedData), MARKER_LENGTH));
	}

	@Override
	public byte[] decrypt(byte[] encryptedBytes, byte[] associatedData)
	{
		if (encryptedBytes == null || encryptedBytes.length < 1)
		{
			return null;
		}

		byte id = encryptedBytes[0];
		ICryptScheme scheme = allowedSchemes.get(id);
		if (scheme == null)
		{
			// unknown or non-whitelisted scheme: refuse (downgrade protection)
			return null;
		}

		return scheme.decrypt(encryptedBytes, MARKER_LENGTH, encryptedBytes.length - MARKER_LENGTH,
			key, aad(id, associatedData));
	}

	/**
	 * Writes the marker identifying the scheme that produced the payload into the
	 * {@link #MARKER_LENGTH} bytes the scheme was asked to leave free at the front, and returns
	 * that same array.
	 */
	private static byte[] writeMarker(byte marker, byte[] payload)
	{
		payload[0] = marker;
		return payload;
	}

	/**
	 * Builds the AEAD associated data by prefixing the caller-supplied associated data with the
	 * scheme marker. With no associated data this is just {@code {marker}} (unchanged behavior).
	 */
	private static byte[] aad(byte marker, byte[] associatedData)
	{
		if (associatedData == null || associatedData.length == 0)
		{
			return new byte[] { marker };
		}

		byte[] aad = new byte[associatedData.length + 1];
		aad[0] = marker;
		System.arraycopy(associatedData, 0, aad, 1, associatedData.length);
		return aad;
	}
}
