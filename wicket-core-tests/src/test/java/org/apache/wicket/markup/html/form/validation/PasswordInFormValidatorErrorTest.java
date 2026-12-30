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
package org.apache.wicket.markup.html.form.validation;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

import org.apache.wicket.MarkupContainer;
import org.apache.wicket.markup.IMarkupResourceStreamProvider;
import org.apache.wicket.markup.html.WebPage;
import org.apache.wicket.markup.html.form.Form;
import org.apache.wicket.markup.html.form.FormComponent;
import org.apache.wicket.markup.html.form.PasswordTextField;
import org.apache.wicket.markup.html.form.TextField;
import org.apache.wicket.markup.html.form.ValidationErrorFeedback;
import org.apache.wicket.model.Model;
import org.apache.wicket.util.resource.IResourceStream;
import org.apache.wicket.util.resource.StringResourceStream;
import org.apache.wicket.util.tester.FormTester;
import org.apache.wicket.util.tester.WicketTestCase;
import org.apache.wicket.validation.ValidationError;
import org.junit.jupiter.api.Test;

/**
 * Tests that an error of an {@link AbstractFormValidator} does not contain an entered password.
 */
class PasswordInFormValidatorErrorTest extends WicketTestCase
{
	private static final String FIRST = "correct-horse";

	private static final String SECOND = "battery-staple";

	@Test
	void passwordIsNotStoredWithThePage()
	{
		TestPage page = submit(new PasswordPage(EqualPasswordInputValidator::new));

		assertThat(page.second.hasErrorMessage()).isTrue();

		String stored = new String(
			tester.getApplication().getFrameworkSettings().getSerializer().serialize(page), UTF_8);
		assertThat(stored).contains(ValidationError.class.getName())
			.doesNotContain(FIRST)
			.doesNotContain(SECOND);
	}

	@Test
	void passwordIsNotInTheMessage()
	{
		TestPage page = submit(new PasswordPage(EqualInputValidator::new));

		assertThat(messageOf(page))
			.isEqualTo("'********' from first and '********' from second must be equal.");
	}

	@Test
	void otherInputIsInTheMessage()
	{
		TestPage page = submit(new TextPage());

		assertThat(messageOf(page))
			.isEqualTo("'" + FIRST + "' from first and '" + SECOND + "' from second must be equal.");
	}

	private TestPage submit(TestPage page)
	{
		tester.startPage(page);
		FormTester form = tester.newFormTester("form");
		form.setValue("first", FIRST);
		form.setValue("second", SECOND);
		form.submit();
		return page;
	}

	private static String messageOf(TestPage page)
	{
		return ((ValidationErrorFeedback)page.second.getFeedbackMessages().first().getMessage())
			.getMessage()
			.toString();
	}

	@FunctionalInterface
	private interface ValidatorFactory
	{
		IFormValidator create(FormComponent<?> first, FormComponent<?> second);
	}

	private abstract static class TestPage extends WebPage implements IMarkupResourceStreamProvider
	{
		private static final long serialVersionUID = 1L;

		private final String inputType;

		private final FormComponent<String> second;

		private TestPage(String inputType, FormComponent<String> first,
			FormComponent<String> second, ValidatorFactory validator)
		{
			this.inputType = inputType;
			this.second = second;

			Form<Void> form = new Form<>("form");
			form.add(first, second);
			form.add(validator.create(first, second));
			add(form);
		}

		@Override
		public IResourceStream getMarkupResourceStream(MarkupContainer container,
			Class<?> containerClass)
		{
			String input = "<input type='" + inputType + "' wicket:id='%s'/>";
			return new StringResourceStream("<html><body><form wicket:id='form'>" +
				String.format(input, "first") + String.format(input, "second") +
				"</form></body></html>");
		}
	}

	private static class PasswordPage extends TestPage
	{
		private static final long serialVersionUID = 1L;

		private PasswordPage(ValidatorFactory validator)
		{
			super("password", new PasswordTextField("first", Model.of("")),
				new PasswordTextField("second", Model.of("")), validator);
		}
	}

	private static class TextPage extends TestPage
	{
		private static final long serialVersionUID = 1L;

		private TextPage()
		{
			super("text", new TextField<>("first", Model.of("")),
				new TextField<>("second", Model.of("")), EqualInputValidator::new);
		}
	}
}
