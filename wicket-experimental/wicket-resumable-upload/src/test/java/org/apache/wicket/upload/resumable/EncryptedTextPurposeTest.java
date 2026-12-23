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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.security.SecureRandom;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.wicket.Application;
import org.apache.wicket.MarkupContainer;
import org.apache.wicket.ajax.AjaxRequestTarget;
import org.apache.wicket.core.request.mapper.CryptoMapper;
import org.apache.wicket.core.util.crypt.ApplicationKeyCryptFactory;
import org.apache.wicket.core.util.crypt.ICrypt;
import org.apache.wicket.core.util.crypt.ICryptFactory;
import org.apache.wicket.core.util.crypt.KeyInSessionCryptFactory;
import org.apache.wicket.markup.IMarkupResourceStreamProvider;
import org.apache.wicket.markup.html.WebPage;
import org.apache.wicket.markup.html.form.upload.resource.FileUploadResourceReference;
import org.apache.wicket.markup.html.form.upload.resource.FileUploadToResourceField;
import org.apache.wicket.markup.html.form.upload.resource.FolderUploadsFileManager;
import org.apache.wicket.protocol.http.WebApplication;
import org.apache.wicket.request.Request;
import org.apache.wicket.request.Url;
import org.apache.wicket.util.resource.IResourceStream;
import org.apache.wicket.util.resource.StringResourceStream;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests that a text Wicket encrypted for one use, with the {@link ICrypt} of the application, does
 * not decrypt for another. It is in this module because only here all of the uses are available.
 */
class EncryptedTextPurposeTest extends WicketTestCase
{
	@TempDir
	File folder;

	private boolean decrypted;

	@Test
	void textDecryptsOnlyForItsOwnUseWithASessionKey()
	{
		assertTextDecryptsOnlyForItsOwnUse(new KeyInSessionCryptFactory());
	}

	@Test
	void textDecryptsOnlyForItsOwnUseWithAnApplicationKey()
	{
		assertTextDecryptsOnlyForItsOwnUse(new ApplicationKeyCryptFactory(new SecureRandom()));
	}

	private void assertTextDecryptsOnlyForItsOwnUse(ICryptFactory cryptFactory)
	{
		WebApplication application = tester.getApplication();
		application.getSecuritySettings()
			.setCryptFactory(() -> new RecordingCrypt(cryptFactory.newCrypt()));
		FileUploadResourceReference uploads = new FileUploadResourceReference(
			new FolderUploadsFileManager(new org.apache.wicket.util.file.File(folder)))
		{
		};
		application.mountResource("uploads", uploads);
		tester.startPage(new UploadPage(uploads));
		Matcher token = Pattern.compile("\"uploadToken\":\"([^\"]+)\"")
			.matcher(tester.getLastResponseAsString());
		assertTrue(token.find());
		TestMapper mapper = new TestMapper(application);
		CryptFactoryGrantSigner signer = new CryptFactoryGrantSigner();

		Map<String, String> encryptedTexts = Map.of(
			"URL", mapper.encryptUrl(Url.parse("wicket/page")).getSegments().get(0),
			"page component info", mapper.encryptUrl(Url.parse("page?1-1.-link"))
				.getQueryParameterValue("wicket-crypt").toString(),
			"upload token", token.group(1),
			"upload grant", signer.sign("a text"));
		Map<String, Consumer<String>> uses = Map.of(
			"URL", mapper::decryptAsUrl,
			"page component info", mapper::decryptAsPageComponentInfo,
			"upload token", text -> tester.executeUrl("uploads?uploadId=a&uploadToken=" + text),
			"upload grant", text -> signer.verify("a text", text));

		encryptedTexts.forEach((purpose, text) -> uses.forEach((use, decrypt) ->
		{
			decrypted = false;
			decrypt.accept(text);
			assertEquals(purpose.equals(use), decrypted, purpose + " used as " + use);
		}));
	}

	/** Tells whether the last text could be decrypted, whatever its user makes of it. */
	private class RecordingCrypt implements ICrypt
	{
		private final ICrypt crypt;

		RecordingCrypt(ICrypt crypt)
		{
			this.crypt = crypt;
		}

		@Override
		public byte[] encrypt(byte[] plainBytes, byte[] associatedData)
		{
			return crypt.encrypt(plainBytes, associatedData);
		}

		@Override
		public byte[] encryptDeterministic(byte[] plainBytes, byte[] associatedData)
		{
			return crypt.encryptDeterministic(plainBytes, associatedData);
		}

		@Override
		public byte[] decrypt(byte[] encryptedBytes, byte[] associatedData)
		{
			byte[] plainBytes = crypt.decrypt(encryptedBytes, associatedData);
			decrypted |= plainBytes != null;
			return plainBytes;
		}
	}

	private class TestMapper extends CryptoMapper
	{
		TestMapper(Application application)
		{
			super(application.getRootRequestMapper(), application);
		}

		@Override
		protected Url encryptUrl(Url url)
		{
			return super.encryptUrl(url);
		}

		void decryptAsUrl(String text)
		{
			decryptEntireUrl(request(), Url.parse(text));
		}

		void decryptAsPageComponentInfo(String text)
		{
			decryptRequestListenerParameter(request(), Url.parse("page?wicket-crypt=" + text));
		}

		private Request request()
		{
			return tester.getRequestCycle().getRequest();
		}
	}

	public static class UploadPage extends WebPage implements IMarkupResourceStreamProvider
	{
		private static final long serialVersionUID = 1L;

		UploadPage(FileUploadResourceReference uploads)
		{
			add(new UploadField("upload", uploads));
		}

		@Override
		public IResourceStream getMarkupResourceStream(MarkupContainer container,
			Class<?> containerClass)
		{
			return new StringResourceStream("<html><head></head><body>" +
				"<input type=\"file\" wicket:id=\"upload\"/></body></html>");
		}
	}

	private static class UploadField extends FileUploadToResourceField
	{
		private static final long serialVersionUID = 1L;

		private final FileUploadResourceReference uploads;

		UploadField(String id, FileUploadResourceReference uploads)
		{
			super(id);
			this.uploads = uploads;
		}

		@Override
		protected FileUploadResourceReference getFileUploadResourceReference()
		{
			return uploads;
		}

		@Override
		protected void onUploadSuccess(AjaxRequestTarget target, List<UploadInfo> fileInfos)
		{
		}

		@Override
		protected void onUploadFailure(AjaxRequestTarget target, String errorInfo)
		{
		}
	}
}
