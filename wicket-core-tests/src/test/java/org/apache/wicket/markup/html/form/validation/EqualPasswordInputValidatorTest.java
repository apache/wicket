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
import org.apache.wicket.markup.html.form.PasswordTextField;
import org.apache.wicket.model.Model;
import org.apache.wicket.util.resource.IResourceStream;
import org.apache.wicket.util.resource.StringResourceStream;
import org.apache.wicket.util.tester.FormTester;
import org.apache.wicket.util.tester.WicketTestCase;
import org.apache.wicket.validation.ValidationError;
import org.junit.jupiter.api.Test;

class EqualPasswordInputValidatorTest extends WicketTestCase
{
	@Test
	void enteredPasswordsAreNotStoredWithThePage()
	{
		PasswordPage page = tester.startPage(new PasswordPage());
		FormTester form = tester.newFormTester("form");
		form.setValue("first", "correct-horse");
		form.setValue("second", "battery-staple");
		form.submit();

		String stored = new String(
			tester.getApplication().getFrameworkSettings().getSerializer().serialize(page), UTF_8);
		assertThat(stored).contains(ValidationError.class.getName())
			.doesNotContain("correct-horse", "battery-staple");
	}

	private static class PasswordPage extends WebPage implements IMarkupResourceStreamProvider
	{
		private static final long serialVersionUID = 1L;

		private PasswordPage()
		{
			PasswordTextField first = new PasswordTextField("first", Model.of(""));
			PasswordTextField second = new PasswordTextField("second", Model.of(""));
			Form<Void> form = new Form<>("form");
			form.add(first, second);
			form.add(new EqualPasswordInputValidator(first, second));
			add(form);
		}

		@Override
		public IResourceStream getMarkupResourceStream(MarkupContainer container,
			Class<?> containerClass)
		{
			return new StringResourceStream("<html><body><form wicket:id='form'>" +
				"<input type='password' wicket:id='first'/>" +
				"<input type='password' wicket:id='second'/></form></body></html>");
		}
	}
}
