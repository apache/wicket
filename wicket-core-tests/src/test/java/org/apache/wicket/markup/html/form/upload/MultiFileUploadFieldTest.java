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
package org.apache.wicket.markup.html.form.upload;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.apache.wicket.Component;
import org.apache.wicket.MarkupContainer;
import org.apache.wicket.markup.IMarkupResourceStreamProvider;
import org.apache.wicket.markup.html.WebPage;
import org.apache.wicket.markup.html.form.Form;
import org.apache.wicket.model.util.ListModel;
import org.apache.wicket.resource.loader.IStringResourceLoader;
import org.apache.wicket.util.file.File;
import org.apache.wicket.util.io.IOUtils;
import org.apache.wicket.util.resource.IResourceStream;
import org.apache.wicket.util.resource.StringResourceStream;
import org.apache.wicket.util.tester.FormTester;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

/**
 * Tests for MultiFileUploadField
 */
class MultiFileUploadFieldTest extends WicketTestCase
{
	private static final int NOT_SUBMITTED = -1;

	/**
	 * FormTester supports MultiFileUploadField
	 *
	 * https://issues.apache.org/jira/browse/WICKET-5346
	 */
	@Test
	void submitMultiFileUploadFields()
	{
		final AtomicBoolean submitted = new AtomicBoolean(false);
		final ListModel<FileUpload> filesModel = new ListModel<>(new ArrayList<FileUpload>());

		TestPage page = new TestPage(filesModel)
		{
			@Override
			protected void onSubmit()
			{
				super.onSubmit();

				List<FileUpload> uploads = filesModel.getObject();
				assertEquals(2, uploads.size());

				for (int i = 0; i < 2; i++)
				{
					FileUpload fileUpload = uploads.get(i);
					String clientFileName = fileUpload.getClientFileName();
					String id = clientFileName.replaceAll(MultiFileUploadFieldTest.class.getSimpleName() + "(\\d).txt", "$1");
					try
					{
						assertEquals("Test"+id, IOUtils.toString(fileUpload.getInputStream()));
					} catch (IOException e)
					{
						fail("Reading file upload '"+id+"' failed: " + e.getMessage());
					}
				}
				submitted.set(true);
			}
		};
		tester.startPage(page);

		tester.assertContainsNot("disabled=\"disabled\"");

		FormTester ft = tester.newFormTester("f");

		ft.setFile("muf", new File("target/test-classes/org/apache/wicket/markup/html/form/upload/MultiFileUploadFieldTest0.txt"), "plain/text");
		ft.setFile("muf", new File("target/test-classes/org/apache/wicket/markup/html/form/upload/MultiFileUploadFieldTest1.txt"), "plain/text");
		ft.submit();

		assertEquals(true, submitted.get(), "The form is not submitted");
	}

	/**
	 * https://issues.apache.org/jira/browse/WICKET-6198
	 */
	@Test
	void disabledMultiFileUploadFields()
	{
		final ListModel<FileUpload> filesModel = new ListModel<>(new ArrayList<FileUpload>());

		TestPage page = new TestPage(filesModel);
		page.setEnabled(false);
		tester.startPage(page);

		tester.assertContains("disabled=\"disabled\"");
	}

	/**
	 * https://github.com/apache/wicket/issues/1954
	 */
	@Test
	void captionIsHiddenWhenNoFilesAreSelected()
	{
		tester.startPage(new TestPage(new ListModel<>(new ArrayList<FileUpload>())));

		String response = tester.getLastResponseAsString();
		assertTrue(response.contains("wicket-mfu-caption"), response);
		assertTrue(response.matches("(?s).*class=\"wicket-mfu-caption\"[^>]*hidden=\"\".*"), response);
	}

	/**
	 * https://github.com/apache/wicket/issues/1954
	 */
	@Test
	void captionIsShownAfterFilesAreSelected()
	{
		tester.startPage(new TestPage(new ListModel<>(new ArrayList<FileUpload>())));

		FormTester ft = tester.newFormTester("f");
		ft.setFile("muf", new File("target/test-classes/org/apache/wicket/markup/html/form/upload/MultiFileUploadFieldTest0.txt"), "plain/text");
		ft.submit();

		String response = tester.getLastResponseAsString();
		assertTrue(response.contains("wicket-mfu-caption"), response);
		assertFalse(response.matches("(?s).*class=\"wicket-mfu-caption\"[^>]*hidden=\"\".*"), response);
	}

	/**
	 * The localized text of the delete button is written into a JavaScript string literal.
	 */
	@Test
	void deleteMessageIsEscapedForJavaScript()
	{
		tester.getApplication().getResourceSettings().getStringResourceLoaders().add(0,
			new IStringResourceLoader()
			{
				@Override
				public String loadStringResource(Class<?> clazz, String key, Locale locale,
					String style, String variation)
				{
					return "org.apache.wicket.mfu.delete".equals(key) ? "l'\\item" : null;
				}

				@Override
				public String loadStringResource(Component component, String key,
					Locale locale, String style, String variation)
				{
					return loadStringResource((Class<?>)null, key, locale, style, variation);
				}
			});

		tester.startPage(new TestPage(new ListModel<>(new ArrayList<FileUpload>())));

		String response = tester.getLastResponseAsString();
		assertTrue(response.contains("'l\\'\\\\item'"), response);
	}

	/**
	 * A client that does not run the script is held to the max as well.
	 */
	@Test
	void moreFilesThanMaxAreRejected()
	{
		assertEquals(NOT_SUBMITTED, submitTwoFiles(1, false));
		tester.assertErrorMessages("There should be no more than 1 files.");
	}

	@Test
	void moreFilesThanMaxInOneInputAreRejected()
	{
		assertEquals(NOT_SUBMITTED, submitTwoFiles(1, true));
		tester.assertErrorMessages("There should be no more than 1 files.");
	}

	@Test
	void asManyFilesAsMaxAreAccepted()
	{
		assertEquals(2, submitTwoFiles(2, false));
		tester.assertNoErrorMessage();
	}

	/**
	 * @return the number of files the form was submitted with, or {@link #NOT_SUBMITTED}
	 */
	private int submitTwoFiles(int max, boolean inOneInput)
	{
		final AtomicInteger submittedFiles = new AtomicInteger(NOT_SUBMITTED);
		final ListModel<FileUpload> filesModel = new ListModel<>(new ArrayList<FileUpload>());

		tester.startPage(new TestPage(filesModel, max)
		{
			@Override
			protected void onSubmit()
			{
				submittedFiles.set(filesModel.getObject().size());
			}
		});

		FormTester ft = tester.newFormTester("f");
		for (int i = 0; i < 2; i++)
		{
			File file = new File("target/test-classes/org/apache/wicket/markup/html/form/upload/" +
				"MultiFileUploadFieldTest" + i + ".txt");
			if (inOneInput)
			{
				tester.getRequest().addFile("muf" + MultiFileUploadField.MAGIC_SEPARATOR + 0, file,
					"plain/text");
			}
			else
			{
				ft.setFile("muf", file, "plain/text");
			}
		}
		ft.submit();

		return submittedFiles.get();
	}

	private static class TestPage extends WebPage implements IMarkupResourceStreamProvider
	{
		TestPage(final ListModel<FileUpload> model)
		{
			this(model, MultiFileUploadField.UNLIMITED);
		}

		TestPage(final ListModel<FileUpload> model, int max)
		{
			Form f = new Form<>("f")
			{
				@Override
				protected void onSubmit()
				{
					super.onSubmit();

					TestPage.this.onSubmit();
				}
			};
			add(f);

			f.add(new MultiFileUploadField("muf", model, max));
		}

		void onSubmit()
		{
		}

		@Override
		public IResourceStream getMarkupResourceStream(MarkupContainer container, Class<?> containerClass)
		{
			return new StringResourceStream("<html><body>\n" +
					"\t\t<form wicket:id=\"f\">\n" +
					"\t\t\t<input type=\"file\" wicket:id=\"muf\" />\n" +
					"\t\t\t<input type=\"submit\" value=\"Submit!\" />\t\n" +
					"\t\t</form>\n" +
					"\t</body></html>");
		}
	}
}
