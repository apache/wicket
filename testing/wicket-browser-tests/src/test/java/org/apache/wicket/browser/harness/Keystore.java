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
package org.apache.wicket.browser.harness;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * A keystore with a self-signed certificate for the host names the tests use, generated with
 * {@code keytool} on every run.
 */
final class Keystore
{
	static final String PASSWORD = "wicket-browser-tests";

	private Keystore()
	{
	}

	/**
	 * Generates the keystore.
	 *
	 * @param directory
	 *            the directory to put it in
	 * @return the path of the keystore
	 * @throws IOException
	 *             when {@code keytool} could not be run or failed
	 */
	static Path generate(Path directory) throws IOException
	{
		Files.createDirectories(directory);
		Path keystore = directory.resolve("browser-tests.p12");
		Files.deleteIfExists(keystore);

		Path keytool = Path.of(System.getProperty("java.home"), "bin", "keytool");
		Process process = new ProcessBuilder(keytool.toString(), "-genkeypair", "-alias", "wicket",
			"-keyalg", "RSA", "-keysize", "2048", "-validity", "7", "-dname", "CN=" + Client.APP_HOST,
			"-ext", "SAN=dns:" + Client.APP_HOST + ",dns:*." + Client.APP_HOST + ",dns:" +
				Client.CROSS_SITE_HOST + ",dns:localhost,ip:127.0.0.1",
			"-storetype", "PKCS12", "-keystore", keystore.toString(), "-storepass", PASSWORD,
			"-keypass", PASSWORD).redirectErrorStream(true).start();
		String output = new String(process.getInputStream().readAllBytes(),
			StandardCharsets.UTF_8);
		try
		{
			if (process.waitFor() != 0)
			{
				throw new IOException("keytool failed: " + output);
			}
		}
		catch (InterruptedException e)
		{
			Thread.currentThread().interrupt();
			throw new IOException("interrupted while waiting for keytool", e);
		}
		return keystore;
	}
}
