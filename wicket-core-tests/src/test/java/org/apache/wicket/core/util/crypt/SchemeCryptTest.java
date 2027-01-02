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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.security.Security;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests for {@link SchemeCrypt} and the {@link ICryptScheme} implementations, covering
 * round-trip, tamper detection, downgrade protection (marker whitelist + authenticated marker)
 * and scheme migration.
 */
public class SchemeCryptTest
{
	private static final SecureRandom RANDOM = new SecureRandom();

	@BeforeAll
	static void init()
	{
		Security.addProvider(new BouncyCastleProvider());
	}

	static List<ICryptScheme> schemes()
	{
		return List.of(new AesGcmCryptScheme(), new AesGcmSivCryptScheme());
	}

	private static SecretKey newKey()
	{
		byte[] bytes = new byte[32];
		RANDOM.nextBytes(bytes);
		return new SecretKeySpec(bytes, "AES");
	}

	private static SchemeCrypt crypt(SecretKey key, ICryptScheme scheme)
	{
		return new SchemeCrypt(key, RANDOM, scheme, List.of(scheme));
	}

	@ParameterizedTest
	@MethodSource("schemes")
	void roundTrip(ICryptScheme scheme)
	{
		SchemeCrypt crypt = crypt(newKey(), scheme);
		byte[] plain = "the quick brown fox 花鳥風月".getBytes(StandardCharsets.UTF_8);
		assertArrayEquals(plain, crypt.decrypt(crypt.encrypt(plain)));
	}

	@ParameterizedTest
	@MethodSource("schemes")
	void generatedKeyIsUsableAes256(ICryptScheme scheme)
	{
		SecretKey key = scheme.generateKey(RANDOM);
		assertEquals("AES", key.getAlgorithm());
		assertEquals(32, key.getEncoded().length);

		// a crypt built on the scheme-generated key round-trips
		SchemeCrypt crypt = crypt(key, scheme);
		byte[] plain = "generated-key".getBytes(StandardCharsets.UTF_8);
		assertArrayEquals(plain, crypt.decrypt(crypt.encrypt(plain)));
	}

	@ParameterizedTest
	@MethodSource("schemes")
	void ciphertextStartsWithSchemeMarker(ICryptScheme scheme)
	{
		byte[] enc = crypt(newKey(), scheme).encrypt("x".getBytes(StandardCharsets.UTF_8));
		assertEquals(scheme.id(), enc[0]);
	}

	@ParameterizedTest
	@MethodSource("schemes")
	void encryptionIsNotDeterministic(ICryptScheme scheme)
	{
		SchemeCrypt crypt = crypt(newKey(), scheme);
		byte[] plain = "same input".getBytes(StandardCharsets.UTF_8);
		assertFalse(Arrays.equals(crypt.encrypt(plain), crypt.encrypt(plain)));
	}

	@ParameterizedTest
	@MethodSource("schemes")
	void deterministicEncryptionIsStable(ICryptScheme scheme)
	{
		SchemeCrypt crypt = crypt(newKey(), scheme);
		byte[] plain = "same input".getBytes(StandardCharsets.UTF_8);

		byte[] deterministic = crypt.encryptDeterministic(plain);

		// the same input always yields the same ciphertext...
		assertArrayEquals(deterministic, crypt.encryptDeterministic(plain));
		// ...which is not what the randomized path produces...
		assertFalse(Arrays.equals(deterministic, crypt.encrypt(plain)));
		// ...and it is read back by the ordinary decrypt, in the same format
		assertEquals(scheme.id(), deterministic[0]);
		assertArrayEquals(plain, crypt.decrypt(deterministic));
	}

	@ParameterizedTest
	@MethodSource("schemes")
	void deterministicEncryptionDiffersPerKey(ICryptScheme scheme)
	{
		byte[] plain = "same input".getBytes(StandardCharsets.UTF_8);

		assertFalse(Arrays.equals(crypt(newKey(), scheme).encryptDeterministic(plain),
			crypt(newKey(), scheme).encryptDeterministic(plain)));
	}

	@ParameterizedTest
	@MethodSource("schemes")
	void deterministicEncryptionDiffersPerAssociatedData(ICryptScheme scheme)
	{
		SchemeCrypt crypt = crypt(newKey(), scheme);
		byte[] plain = "same input".getBytes(StandardCharsets.UTF_8);
		byte[] aad = { 1, 2, 3, 4 };

		byte[] withAad = crypt.encryptDeterministic(plain, aad);

		assertFalse(Arrays.equals(withAad, crypt.encryptDeterministic(plain)));
		// each still round-trips with its own associated data only
		assertArrayEquals(plain, crypt.decrypt(withAad, aad));
		assertNull(crypt.decrypt(withAad));
	}

	@ParameterizedTest
	@MethodSource("schemes")
	void deterministicNonceDiffersPerPlaintext(ICryptScheme scheme)
	{
		// a nonce shared by two *different* plaintexts is what AES-GCM does not survive, so the
		// derived nonce must vary with the plaintext. Layout is marker(1) || nonce(12) || ...
		final int nonceEnd = 1 + 12;

		SchemeCrypt crypt = crypt(newKey(), scheme);
		byte[] first = crypt.encryptDeterministic("plaintext one".getBytes(StandardCharsets.UTF_8));
		byte[] second = crypt.encryptDeterministic("plaintext two".getBytes(StandardCharsets.UTF_8));

		assertFalse(Arrays.equals(Arrays.copyOfRange(first, 1, nonceEnd),
			Arrays.copyOfRange(second, 1, nonceEnd)));
	}

	@ParameterizedTest
	@MethodSource("schemes")
	void deterministicNonceDiffersPerAssociatedData(ICryptScheme scheme)
	{
		// comparing whole texts would not show a shared nonce, the tag differs in any case
		final int nonceEnd = 1 + 12;

		SchemeCrypt crypt = crypt(newKey(), scheme);
		byte[] plain = "same input".getBytes(StandardCharsets.UTF_8);
		byte[] none = Arrays.copyOfRange(crypt.encryptDeterministic(plain), 1, nonceEnd);
		byte[] first = Arrays.copyOfRange(crypt.encryptDeterministic(plain, new byte[] { 1 }), 1,
			nonceEnd);
		byte[] second = Arrays.copyOfRange(crypt.encryptDeterministic(plain, new byte[] { 2 }), 1,
			nonceEnd);

		assertFalse(Arrays.equals(none, first));
		assertFalse(Arrays.equals(first, second));
	}

	@ParameterizedTest
	@MethodSource("schemes")
	void tamperingAnywhereIsDetected(ICryptScheme scheme)
	{
		SchemeCrypt crypt = crypt(newKey(), scheme);
		byte[] enc = crypt.encrypt("secret payload".getBytes(StandardCharsets.UTF_8));

		// flipping any bit of the scheme payload must be detected (return null)
		for (int i = 1; i < enc.length; i++)
		{
			byte[] tampered = enc.clone();
			tampered[i] ^= 0x01;
			assertNull(crypt.decrypt(tampered), "tampering at index " + i + " went undetected");
		}
	}

	@ParameterizedTest
	@MethodSource("schemes")
	void wrongKeyCannotDecrypt(ICryptScheme scheme)
	{
		byte[] enc = crypt(newKey(), scheme).encrypt("data".getBytes(StandardCharsets.UTF_8));
		assertNull(crypt(newKey(), scheme).decrypt(enc));
	}

	@ParameterizedTest
	@MethodSource("schemes")
	void associatedDataMustMatch(ICryptScheme scheme)
	{
		SchemeCrypt crypt = crypt(newKey(), scheme);
		byte[] plain = "data".getBytes(StandardCharsets.UTF_8);
		byte[] aad = { 1, 2, 3, 4 };

		byte[] enc = crypt.encrypt(plain, aad);

		// only the identical associated data decrypts
		assertArrayEquals(plain, crypt.decrypt(enc, aad));
		// a different, absent, or no-arg associated data fails authentication
		assertNull(crypt.decrypt(enc, new byte[] { 9, 9, 9, 9 }));
		assertNull(crypt.decrypt(enc, null));
		assertNull(crypt.decrypt(enc));

		// data encrypted without associated data cannot be read as if it had some, and vice versa
		byte[] encNoAad = crypt.encrypt(plain);
		assertArrayEquals(plain, crypt.decrypt(encNoAad));
		assertNull(crypt.decrypt(encNoAad, aad));
	}

	@Test
	void emptyOrShortInputReturnsNull()
	{
		SchemeCrypt crypt = crypt(newKey(), new AesGcmCryptScheme());
		assertNull(crypt.decrypt(new byte[0]));
		assertNull(crypt.decrypt(new byte[] { AesGcmCryptScheme.ID }));
		assertNull(crypt.decrypt(new byte[] { AesGcmCryptScheme.ID, 1, 2, 3 }));
	}

	@Test
	void nonWhitelistedSchemeIsRefused()
	{
		SecretKey key = newKey();
		byte[] enc = crypt(key, new AesGcmSivCryptScheme())
			.encrypt("data".getBytes(StandardCharsets.UTF_8));

		AesGcmCryptScheme gcm = new AesGcmCryptScheme();
		SchemeCrypt gcmOnly = new SchemeCrypt(key, RANDOM, gcm, List.of(gcm));
		// the SIV marker is not whitelisted -> refuse (downgrade protection)
		assertNull(gcmOnly.decrypt(enc));
	}

	@Test
	void relabelingSchemeMarkerIsRefused()
	{
		// both schemes whitelisted; the marker is authenticated, so relabeling ciphertext
		// from one scheme to another must fail to decrypt
		SecretKey key = newKey();
		AesGcmCryptScheme gcm = new AesGcmCryptScheme();
		AesGcmSivCryptScheme siv = new AesGcmSivCryptScheme();
		SchemeCrypt crypt = new SchemeCrypt(key, RANDOM, gcm, List.of(gcm, siv));

		byte[] enc = crypt.encrypt("data".getBytes(StandardCharsets.UTF_8));
		assertEquals(gcm.id(), enc[0]);

		enc[0] = siv.id();
		assertNull(crypt.decrypt(enc));
	}

	@Test
	void migrationBetweenSchemes()
	{
		SecretKey key = newKey();
		AesGcmCryptScheme oldScheme = new AesGcmCryptScheme();
		AesGcmSivCryptScheme newScheme = new AesGcmSivCryptScheme();

		byte[] legacy = new SchemeCrypt(key, RANDOM, oldScheme, List.of(oldScheme))
			.encrypt("legacy".getBytes(StandardCharsets.UTF_8));

		// during migration: encrypt with the new scheme, still accept the old one for decryption
		SchemeCrypt migrating = new SchemeCrypt(key, RANDOM, newScheme,
			List.of(oldScheme, newScheme));
		assertArrayEquals("legacy".getBytes(StandardCharsets.UTF_8), migrating.decrypt(legacy));

		byte[] upgraded = migrating.encrypt("fresh".getBytes(StandardCharsets.UTF_8));
		assertEquals(newScheme.id(), upgraded[0]);

		// after migration: only the new scheme is whitelisted -> old data is refused
		SchemeCrypt afterMigration = new SchemeCrypt(key, RANDOM, newScheme, List.of(newScheme));
		assertNull(afterMigration.decrypt(legacy));
		assertArrayEquals("fresh".getBytes(StandardCharsets.UTF_8),
			afterMigration.decrypt(upgraded));
	}

	@Test
	void urlSafeRoundTrip()
	{
		SchemeCrypt crypt = crypt(newKey(), new AesGcmCryptScheme());
		String value = "a value with / and + and a space";
		assertEquals(value, crypt.decryptUrlSafe(crypt.encryptUrlSafe(value)));
		assertNull(crypt.decryptUrlSafe("not-valid-ciphertext"));
	}

	@Test
	void urlSafeDeterministicRoundTripIsStable()
	{
		SchemeCrypt crypt = crypt(newKey(), new AesGcmCryptScheme());
		String value = "wicket/bookmarkable/com.example.MyPage";

		String encrypted = crypt.encryptUrlSafeDeterministic(value);
		assertEquals(encrypted, crypt.encryptUrlSafeDeterministic(value));
		assertEquals(value, crypt.decryptUrlSafe(encrypted));

		String encryptedForPurpose = crypt.encryptUrlSafeDeterministic(value, "purpose");
		assertEquals(encryptedForPurpose, crypt.encryptUrlSafeDeterministic(value, "purpose"));
		assertNotEquals(encryptedForPurpose, encrypted);
	}

	@ParameterizedTest
	@MethodSource("schemes")
	void urlSafePurposeMustMatch(ICryptScheme scheme)
	{
		SchemeCrypt crypt = crypt(newKey(), scheme);

		for (String encrypted : List.of(crypt.encryptUrlSafe("a value", "purpose"),
			crypt.encryptUrlSafeDeterministic("a value", "purpose")))
		{
			assertEquals("a value", crypt.decryptUrlSafe(encrypted, "purpose"));
			assertNull(crypt.decryptUrlSafe(encrypted, "another purpose"));
			assertNull(crypt.decryptUrlSafe(encrypted));
		}
		for (String unusable : List.of(crypt.encryptUrlSafe("a value"),
			crypt.encryptUrlSafeDeterministic("a value"), "not-valid-ciphertext", "not base64!",
			""))
		{
			assertNull(crypt.decryptUrlSafe(unusable, "purpose"));
		}
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = " ")
	void urlSafePurposeIsRequired(String purpose)
	{
		for (ICrypt crypt : List.of(crypt(newKey(), new AesGcmCryptScheme()), new NoCrypt()))
		{
			assertThrows(IllegalArgumentException.class,
				() -> crypt.encryptUrlSafe("a value", purpose));
			assertThrows(IllegalArgumentException.class,
				() -> crypt.encryptUrlSafeDeterministic("a value", purpose));
			assertThrows(IllegalArgumentException.class,
				() -> crypt.decryptUrlSafe("not-valid-ciphertext", purpose));
		}
	}

	/**
	 * A subclass of {@link NoCrypt} may encrypt in the {@code String} methods only. The methods
	 * with a purpose must not hand out plain text then.
	 */
	@Test
	void noCryptWithPurposeCallsMethodsWithoutPurpose()
	{
		ICrypt crypt = new NoCrypt()
		{
			@Override
			public String encryptUrlSafe(String plainText)
			{
				return "encrypted " + plainText;
			}

			@Override
			public String encryptUrlSafeDeterministic(String plainText)
			{
				return "stable " + plainText;
			}

			@Override
			public String decryptUrlSafe(String encryptedText)
			{
				return "decrypted " + encryptedText;
			}
		};

		assertEquals("encrypted a value", crypt.encryptUrlSafe("a value", "purpose"));
		assertEquals("stable a value", crypt.encryptUrlSafeDeterministic("a value", "purpose"));
		assertEquals("decrypted a value", crypt.decryptUrlSafe("a value", "purpose"));
	}

	/**
	 * An implementation may override the {@code byte[]} methods without associated data. The
	 * {@code String} methods without a purpose have to keep calling them.
	 */
	@Test
	void urlSafeWithoutPurposeCallsMethodsWithoutAssociatedData()
	{
		AesGcmCryptScheme scheme = new AesGcmCryptScheme();
		ICrypt crypt = new SchemeCrypt(newKey(), RANDOM, scheme, List.of(scheme))
		{
			@Override
			public byte[] encrypt(byte[] plainBytes)
			{
				return "encrypt".getBytes(StandardCharsets.UTF_8);
			}

			@Override
			public byte[] encryptDeterministic(byte[] plainBytes)
			{
				return "encryptDeterministic".getBytes(StandardCharsets.UTF_8);
			}

			@Override
			public byte[] decrypt(byte[] encryptedBytes)
			{
				return encryptedBytes;
			}
		};

		assertEquals("encrypt", crypt.decryptUrlSafe(crypt.encryptUrlSafe("a value")));
		assertEquals("encryptDeterministic",
			crypt.decryptUrlSafe(crypt.encryptUrlSafeDeterministic("a value")));
	}

	/**
	 * An implementation may encrypt in the {@code String} methods only. The methods with a purpose
	 * call the {@code byte[]} methods, and must neither hand out plain text nor accept it then.
	 */
	@Test
	void urlSafeWithPurposeRefusesBytesThatAreNotEncrypted()
	{
		ICrypt crypt = new BytesCrypt()
		{
			@Override
			byte[] apply(byte[] bytes)
			{
				return bytes;
			}
		};

		for (String plain : List.of("a value", ""))
		{
			assertThrows(IllegalStateException.class, () -> crypt.encryptUrlSafe(plain, "purpose"));
			assertThrows(IllegalStateException.class,
				() -> crypt.encryptUrlSafeDeterministic(plain, "purpose"));
			assertNull(crypt.decryptUrlSafe(Base64.getUrlEncoder()
				.encodeToString(plain.getBytes(StandardCharsets.UTF_8)), "purpose"));
		}
	}

	/** An implementation that returns the array it was given has encrypted if the bytes differ. */
	@Test
	void urlSafeWithPurposeAcceptsEncryptionInPlace()
	{
		ICrypt crypt = new BytesCrypt()
		{
			@Override
			byte[] apply(byte[] bytes)
			{
				for (int i = 0; i < bytes.length; i++)
				{
					bytes[i] ^= 0x55;
				}
				return bytes;
			}
		};

		assertEquals("a value",
			crypt.decryptUrlSafe(crypt.encryptUrlSafe("a value", "purpose"), "purpose"));
		assertEquals("a value", crypt
			.decryptUrlSafe(crypt.encryptUrlSafeDeterministic("a value", "purpose"), "purpose"));
	}

	private abstract static class BytesCrypt implements ICrypt
	{
		abstract byte[] apply(byte[] bytes);

		@Override
		public byte[] encrypt(byte[] plainBytes, byte[] associatedData)
		{
			return apply(plainBytes);
		}

		@Override
		public byte[] encryptDeterministic(byte[] plainBytes, byte[] associatedData)
		{
			return apply(plainBytes);
		}

		@Override
		public byte[] decrypt(byte[] encryptedBytes, byte[] associatedData)
		{
			return apply(encryptedBytes);
		}
	}

	@ParameterizedTest
	@MethodSource("schemes")
	void refusesKeyThatIsNot256Bit(ICryptScheme scheme)
	{
		byte[] plain = "x".getBytes(StandardCharsets.UTF_8);
		SchemeCrypt shortKeyCrypt = crypt(new SecretKeySpec(new byte[16], "AES"), scheme);
		// encrypt surfaces the setup error by throwing
		assertThrows(IllegalArgumentException.class, () -> shortKeyCrypt.encrypt(plain));
		// decrypt honours the ICrypt contract: a bad-key ciphertext is reported as null, not thrown
		byte[] ciphertext = crypt(newKey(), scheme).encrypt(plain);
		assertNull(shortKeyCrypt.decrypt(ciphertext));
	}

	@Test
	void refusesWhitelistedSchemeWithClashingId()
	{
		AesGcmCryptScheme gcm = new AesGcmCryptScheme();
		ICryptScheme clashing = new FixedIdScheme(gcm.id());
		// a different scheme *type* sharing the encryption scheme's id -> refuse
		assertThrows(IllegalArgumentException.class,
			() -> new SchemeCrypt(newKey(), RANDOM, gcm, List.of(clashing)));
		// two whitelisted schemes of different types sharing an id -> refuse
		assertThrows(IllegalArgumentException.class, () -> new SchemeCrypt(newKey(), RANDOM, gcm,
			List.of(new AesGcmSivCryptScheme(), new FixedIdScheme(new AesGcmSivCryptScheme().id()))));
		// another instance of the same scheme type is equivalent -> allowed
		new SchemeCrypt(newKey(), RANDOM, gcm, List.of(gcm, new AesGcmCryptScheme()));
	}

	/** A scheme whose only real behaviour is a fixed id; used to force an id collision. */
	private static final class FixedIdScheme implements ICryptScheme
	{
		private final byte id;

		FixedIdScheme(byte id)
		{
			this.id = id;
		}

		@Override
		public byte id()
		{
			return id;
		}

		@Override
		public SecretKey generateKey(SecureRandom random)
		{
			throw new UnsupportedOperationException();
		}

		@Override
		public byte[] encrypt(byte[] plaintext, SecretKey key, byte[] aad, SecureRandom random,
			int prefixLength)
		{
			throw new UnsupportedOperationException();
		}

		@Override
		public byte[] encryptDeterministic(byte[] plaintext, SecretKey key, byte[] aad,
			int prefixLength)
		{
			throw new UnsupportedOperationException();
		}

		@Override
		public byte[] decrypt(byte[] ciphertext, int offset, int length, SecretKey key, byte[] aad)
		{
			throw new UnsupportedOperationException();
		}
	}
}
