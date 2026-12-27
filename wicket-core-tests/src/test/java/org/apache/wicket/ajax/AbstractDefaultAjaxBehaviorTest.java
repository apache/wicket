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
package org.apache.wicket.ajax;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;

import org.apache.wicket.Component;
import org.apache.wicket.MockPageWithLink;
import org.apache.wicket.MockPageWithOneComponent;
import org.apache.wicket.ajax.attributes.AjaxAttributeName;
import org.apache.wicket.ajax.attributes.AjaxCallListener;
import org.apache.wicket.ajax.attributes.AjaxRequestAttributes;
import org.apache.wicket.ajax.markup.html.ajaxLink.AjaxLinkPage;
import org.apache.wicket.markup.html.basic.Label;
import org.apache.wicket.markup.html.form.Form;
import org.apache.wicket.markup.html.link.Link;
import org.apache.wicket.request.mapper.parameter.PageParameters;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/**
 * Tests for AbstractDefaultAjaxBehavior
 * 
 * @since 6.0
 */
class AbstractDefaultAjaxBehaviorTest extends WicketTestCase
{
	/**
	 * Checks the generated JSON for Ajax's attributes
	 */
	@Test
	void renderAjaxAttributes()
	{
		AjaxRequestAttributes attributes = new AjaxRequestAttributes();
		attributes.getExtraParameters().put("param1", 123);
		attributes.getExtraParameters().put("param2", Locale.CANADA_FRENCH);

		AjaxCallListener listener = new AjaxCallListener();
		listener.onPrecondition("return somePrecondition();");
		listener.onBefore("alert('Before!');");
		listener.onAfter("alert('After!');");
		listener.onSuccess("alert('Success!');");
		listener.onFailure("alert('Failure!');");
		listener.onComplete("alert('Complete!');");
		attributes.getAjaxCallListeners().add(listener);

		Component component = Mockito.mock(Component.class);
		AbstractDefaultAjaxBehavior behavior = new AbstractDefaultAjaxBehavior()
		{
			@Override
			protected void respond(AjaxRequestTarget target)
			{
			}

			@Override
			public CharSequence getCallbackUrl()
			{
				return "some/url";
			}
		};
		behavior.bind(component);

		CharSequence json = behavior.renderAjaxAttributes(component, attributes);

		String expected = "{\"" +
			AjaxAttributeName.URL + "\":\"some/url\",\"" +
			AjaxAttributeName.BEFORE_HANDLER +
			"\":[function(attrs){alert('Before!');}],\"" +
			AjaxAttributeName.AFTER_HANDLER + "\":[function(attrs){alert('After!');}],\"" +
			AjaxAttributeName.SUCCESS_HANDLER +
			"\":[function(attrs, jqXHR, data, textStatus){alert('Success!');}],\"" +
			AjaxAttributeName.FAILURE_HANDLER +
			"\":[function(attrs, jqXHR, errorMessage, textStatus){alert('Failure!');}],\"" +
			AjaxAttributeName.COMPLETE_HANDLER +
			"\":[function(attrs, jqXHR, textStatus){alert('Complete!');}],\"" +
			AjaxAttributeName.PRECONDITION +
			"\":[function(attrs){return somePrecondition();}],\"" +
			AjaxAttributeName.EXTRA_PARAMETERS +
			"\":[{\"name\":\"param1\",\"value\":123},{\"name\":\"param2\",\"value\":\"fr_CA\"}]" +
			"}";

		assertEquals(expected, json);
	}

	/**
	 * Checks that the handlers for a call that waits in its channel's queue, and for a call that is
	 * dropped, are rendered with their arguments.
	 */
	@Test
	void renderQueuedAndDroppedHandlers()
	{
		AjaxRequestAttributes attributes = new AjaxRequestAttributes();

		AjaxCallListener listener = new AjaxCallListener();
		listener.onQueued("waiting(attrs, channel);");
		listener.onDropped("gone(attrs, reason);");
		listener.onDropped("alsoGone(reason);");
		attributes.getAjaxCallListeners().add(listener);
		attributes.getAjaxCallListeners().add(new AjaxCallListener().onQueued("again(channel);"));

		Component component = Mockito.mock(Component.class);
		AbstractDefaultAjaxBehavior behavior = new AbstractDefaultAjaxBehavior()
		{
			@Override
			protected void respond(AjaxRequestTarget target)
			{
			}

			@Override
			public CharSequence getCallbackUrl()
			{
				return "some/url";
			}
		};
		behavior.bind(component);

		CharSequence json = behavior.renderAjaxAttributes(component, attributes);

		String expected = "{\"" +
			AjaxAttributeName.URL + "\":\"some/url\",\"" +
			AjaxAttributeName.QUEUED_HANDLER +
			"\":[function(attrs, channel){waiting(attrs, channel);}," +
			"function(attrs, channel){again(channel);}],\"" +
			AjaxAttributeName.DROPPED_HANDLER +
			"\":[function(attrs, reason){gone(attrs, reason);alsoGone(reason);}]" +
			"}";

		assertEquals(expected, json);
	}

	@Test
	void onMethodMismatch_whenAbortAndMethodsDiffer_thenDoNotProcess()
	{
		AtomicBoolean respondMethodCalled = new AtomicBoolean(false);
		MockPageWithOneComponent page = new MockPageWithOneComponent();
		Label component = new Label(MockPageWithOneComponent.COMPONENT_ID, "");
		page.add(component);

		AbstractDefaultAjaxBehavior behavior = new AbstractDefaultAjaxBehavior()
		{
			@Override
			protected void respond(AjaxRequestTarget target)
			{
				respondMethodCalled.set(true);
			}

			@Override
			protected void updateAjaxAttributes(final AjaxRequestAttributes attributes)
			{
				super.updateAjaxAttributes(attributes);
				attributes.setMethod(AjaxRequestAttributes.Method.GET);
			}

			@Override
			protected Form.MethodMismatchResponse onMethodMismatch()
			{
				return Form.MethodMismatchResponse.ABORT;
			}
		};
		component.add(behavior);

		tester.startPage(page);
		tester.getRequest().setMethod(Form.METHOD_POST);
		tester.executeBehavior(behavior);

		assertFalse(respondMethodCalled.get());
	}

	@Test
	void onMethodMismatch_whenAbortAndMethodsSame_thenProcess()
	{
		AtomicBoolean respondMethodCalled = new AtomicBoolean(false);
		MockPageWithOneComponent page = new MockPageWithOneComponent();
		Label component = new Label(MockPageWithOneComponent.COMPONENT_ID, "");
		page.add(component);

		AbstractDefaultAjaxBehavior behavior = new AbstractDefaultAjaxBehavior()
		{
			@Override
			protected void respond(AjaxRequestTarget target)
			{
				respondMethodCalled.set(true);
			}

			@Override
			protected void updateAjaxAttributes(final AjaxRequestAttributes attributes)
			{
				super.updateAjaxAttributes(attributes);
				attributes.setMethod(AjaxRequestAttributes.Method.GET);
			}

			@Override
			protected Form.MethodMismatchResponse onMethodMismatch()
			{
				return Form.MethodMismatchResponse.ABORT;
			}
		};
		component.add(behavior);

		tester.startPage(page);
		tester.getRequest().setMethod(Form.METHOD_GET);
		tester.executeBehavior(behavior);

		assertTrue(respondMethodCalled.get());
	}

	@Test
	void onMethodMismatch_whenContinueAndMethodsDiffer_thenProcess()
	{
		AtomicBoolean respondMethodCalled = new AtomicBoolean(false);
		MockPageWithOneComponent page = new MockPageWithOneComponent();
		Label component = new Label(MockPageWithOneComponent.COMPONENT_ID, "");
		page.add(component);

		AbstractDefaultAjaxBehavior behavior = new AbstractDefaultAjaxBehavior()
		{
			@Override
			protected void respond(AjaxRequestTarget target)
			{
				respondMethodCalled.set(true);
			}

			@Override
			protected void updateAjaxAttributes(final AjaxRequestAttributes attributes)
			{
				super.updateAjaxAttributes(attributes);
				attributes.setMethod(AjaxRequestAttributes.Method.GET);
			}

			@Override
			protected Form.MethodMismatchResponse onMethodMismatch()
			{
				return Form.MethodMismatchResponse.CONTINUE;
			}
		};
		component.add(behavior);

		tester.startPage(page);
		tester.getRequest().setMethod(Form.METHOD_POST);
		tester.executeBehavior(behavior);

		assertTrue(respondMethodCalled.get());
	}

	/**
	 * The base url is written into a script, where the browser does not decode character entities,
	 * so the parameters of the page have to stay separated by a plain ampersand.
	 */
	@Test
	void baseUrlIsNotEscapedAsMarkup()
	{
		tester.startPage(AjaxLinkPage.class,
			new PageParameters().add("first", "1").add("second", "2"));

		tester.assertContains(Pattern.quote("Wicket.Ajax.baseUrl=\"wicket/bookmarkable/" +
			AjaxLinkPage.class.getName() + "?0&first=1&second=2\";"));
	}
}
