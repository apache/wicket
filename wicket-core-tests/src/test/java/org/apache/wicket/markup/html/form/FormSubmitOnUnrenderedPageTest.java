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
package org.apache.wicket.markup.html.form;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import org.apache.wicket.Component;
import org.apache.wicket.MarkupContainer;
import org.apache.wicket.Page;
import org.apache.wicket.WicketRuntimeException;
import org.apache.wicket.ajax.AjaxRequestTarget;
import org.apache.wicket.ajax.markup.html.form.AjaxButton;
import org.apache.wicket.authorization.Action;
import org.apache.wicket.authorization.IAuthorizationStrategy;
import org.apache.wicket.behavior.Behavior;
import org.apache.wicket.markup.ComponentTag;
import org.apache.wicket.markup.IMarkupResourceStreamProvider;
import org.apache.wicket.markup.html.WebMarkupContainer;
import org.apache.wicket.markup.html.WebPage;
import org.apache.wicket.markup.html.basic.Label;
import org.apache.wicket.core.request.handler.ListenerInvocationNotAllowedException;
import org.apache.wicket.markup.html.link.Link;
import org.apache.wicket.markup.html.link.StatelessLink;
import org.apache.wicket.model.Model;
import org.apache.wicket.request.Url;
import org.apache.wicket.settings.RequestCycleSettings.RenderStrategy;
import org.apache.wicket.util.resource.IResourceStream;
import org.apache.wicket.util.resource.StringResourceStream;
import org.apache.wicket.util.tester.FormTester;
import org.apache.wicket.util.tester.WicketTestCase;
import org.apache.wicket.util.visit.IVisit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Submitting a form on a page that has never been rendered.
 * <p>
 * Every submission of a {@link StatelessForm} is processed by a page instance created for that
 * very request. No render has decided anything for its components yet: the {@link Component#RENDER}
 * decision of the {@link IAuthorizationStrategy} is made, and {@link Component#onConfigure()} is
 * called, only by {@link Component#configure()}. Form processing must nevertheless honour those
 * decisions for every component it reads - the submitting component, wherever it sits, nested
 * forms and the form components - exactly as it does on a page that has been rendered.
 * <p>
 * The components are configured before the submission is processed, and configured again for the
 * render that follows, so that the render reflects what the submission changed.
 * <p>
 * Each fixture builds the same form in a different way, because where a component is added decides
 * whether it exists when Wicket resolves the listener:
 * <ul>
 * <li>{@link VariantA}: the form and its children are added in constructors</li>
 * <li>{@link VariantB}: the form is added in the page's {@code onInitialize()}</li>
 * <li>{@link VariantC}: the form is added in a constructor, its children in its
 * {@code onInitialize()}</li>
 * <li>{@link VariantD}: the form is added in its container's {@code onInitialize()}</li>
 * </ul>
 */
class FormSubmitOnUnrenderedPageTest extends WicketTestCase
{
	private static final List<Class<? extends FixturePage>> VARIANTS = Arrays.asList(
		VariantA.class, VariantB.class, VariantC.class, VariantD.class);

	@BeforeEach
	void before()
	{
		FixturePage.reset();
		denyRender("restricted", "restrictedField", "external");
	}

	/**
	 * Denies {@link Component#RENDER} for the components with the given ids, and allows everything
	 * else.
	 */
	private void denyRender(String... componentIds)
	{
		final Set<String> denied = new HashSet<>(Arrays.asList(componentIds));
		tester.getApplication()
			.getSecuritySettings()
			.setAuthorizationStrategy(new IAuthorizationStrategy.AllowAllAuthorizationStrategy()
			{
				@Override
				public boolean isActionAuthorized(Component component, Action action)
				{
					return !(Component.RENDER.equals(action) && denied.contains(component.getId()));
				}
			});
	}

	/**
	 * The listener URL of the form, without a page identifier: the URL Wicket writes for a
	 * stateless page.
	 */
	private static String formUrl(Class<? extends Page> pageClass)
	{
		return "wicket/bookmarkable/" + pageClass.getName() + "?-1.-c-form";
	}

	/**
	 * The input name of the component with the given id on the page that was rendered last.
	 */
	private String inputName(String componentId)
	{
		Component component = tester.getLastRenderedPage()
			.visitChildren(Component.class, (Component c, IVisit<Component> visit) -> {
				if (componentId.equals(c.getId()))
				{
					visit.stop(c);
				}
			});
		assertNotNull(component, componentId);
		if (component instanceof IFormSubmittingComponent)
		{
			return ((IFormSubmittingComponent)component).getInputName();
		}
		return ((FormComponent<?>)component).getInputName();
	}

	/**
	 * Renders the page, then posts the given values to a fresh instance of it, naming
	 * {@code submitter} as the component that submitted the form.
	 */
	private void submit(Class<? extends FixturePage> pageClass, String submitter,
		String... idsAndValues)
	{
		tester.startPage(pageClass);
		tester.assertRenderedPage(pageClass);
		assertTrue(tester.getLastRenderedPage().isPageStateless());

		post(submitter, idsAndValues);
		FixturePage.configured.clear();
		tester.executeUrl(formUrl(pageClass));
	}

	private void post(String submitter, String... idsAndValues)
	{
		Map<String, String> values = new HashMap<>();
		values.put(inputName("errorField"), "ok");
		for (int i = 0; i < idsAndValues.length; i += 2)
		{
			values.put(inputName(idsAndValues[i]), idsAndValues[i + 1]);
		}
		if (submitter != null)
		{
			values.put(inputName(submitter), "x");
		}
		values.forEach((name, value) -> tester.getRequest()
			.getPostParameters()
			.setParameterValue(name, value));
	}

	static Stream<Arguments> variantsAndRestrictedSubmitters()
	{
		List<Arguments> arguments = new ArrayList<>();
		for (Class<? extends FixturePage> variant : VARIANTS)
		{
			for (String submitter : Arrays.asList("restricted", "hidden", "disabled",
				"behaviorHidden", "external"))
			{
				arguments.add(Arguments.of(variant.getSimpleName(), variant, submitter));
			}
		}
		return arguments.stream();
	}

	static Stream<Arguments> variants()
	{
		return VARIANTS.stream().map(v -> Arguments.of(v.getSimpleName(), v));
	}

	/**
	 * A submitting component the application denied {@link Component#RENDER} for, hid or disabled
	 * in {@code onConfigure()} or in a {@link Behavior#onConfigure(Component)}, inside the form or
	 * outside it, is absent from the markup or rendered disabled. Naming it in the request must not
	 * invoke it, no matter how the form was built.
	 */
	@ParameterizedTest(name = "{0}: {2}")
	@MethodSource("variantsAndRestrictedSubmitters")
	void restrictedSubmitterIsNotInvoked(String name, Class<? extends FixturePage> variant,
		String submitter)
	{
		tester.startPage(variant);
		String markup = tester.getLastResponseAsString();
		if ("disabled".equals(submitter))
		{
			assertEquals("disabled", tester.getTagByWicketId("disabled").getAttribute("disabled"),
				markup);
		}
		else
		{
			assertFalse(markup.contains("wicket:id=\"" + submitter + "\""), markup);
		}

		WicketRuntimeException e = assertThrows(WicketRuntimeException.class,
			() -> submit(variant, submitter));

		assertTrue(e.getMessage().contains("is not"), e.getMessage());
		assertTrue(FixturePage.submitted.isEmpty(),
			"submitted although the application restricted it: " + FixturePage.submitted);
	}

	/**
	 * A form component the application denied {@link Component#RENDER} for, or hid in
	 * {@code onConfigure()}, and the form components of a nested form hidden in
	 * {@code onConfigure()}, are absent from the markup, so their models must not receive the
	 * values sent for them. The allowed submit button and field keep working.
	 */
	@ParameterizedTest(name = "{0}")
	@MethodSource("variants")
	void restrictedFormComponentsAreNotUpdated(String name, Class<? extends FixturePage> variant)
	{
		submit(variant, "allowed", "allowedField", "a", "restrictedField", "r", "hiddenField", "h",
			"nestedField", "n");

		assertEquals(Arrays.asList("allowed", "form"), FixturePage.submitted);
		assertEquals("a", FixturePage.written.get("allowedField"));
		assertFalse(FixturePage.written.containsKey("restrictedField"), FixturePage.written::toString);
		assertFalse(FixturePage.written.containsKey("hiddenField"), FixturePage.written::toString);
		assertFalse(FixturePage.written.containsKey("nestedField"), FixturePage.written::toString);
	}

	/**
	 * A save button that disables itself in {@code onConfigure()} once there is nothing left to
	 * save. The submission is checked against the state before it, the render reflects the state
	 * after it, and replaying the submission is refused.
	 */
	@ParameterizedTest(name = "{0}")
	@MethodSource("variants")
	void selfDisablingSubmitterRendersDisabledAfterTheSubmission(String name,
		Class<? extends FixturePage> variant)
	{
		submit(variant, "save");

		assertEquals(Arrays.asList("save", "form"), FixturePage.submitted);
		assertFalse(FixturePage.unsaved);
		assertEquals("disabled", tester.getTagByWicketId("save").getAttribute("disabled"),
			tester.getLastResponseAsString());

		FixturePage.submitted.clear();
		WicketRuntimeException e = assertThrows(WicketRuntimeException.class,
			() -> submit(variant, "save"));
		assertTrue(e.getMessage().contains("is not enabled"), e.getMessage());
		assertTrue(FixturePage.submitted.isEmpty(), FixturePage.submitted::toString);
	}

	/**
	 * A behavior that decides in {@link Behavior#onConfigure(Component)} whether to mark its field
	 * as invalid, and a container that is only visible when the form has errors, render the
	 * outcome of the submission.
	 */
	@ParameterizedTest(name = "{0}")
	@MethodSource("variants")
	void validationOutcomeIsRendered(String name, Class<? extends FixturePage> variant)
	{
		tester.startPage(variant);
		assertFalse(tester.getLastResponseAsString().contains("class=\"error\""));
		assertFalse(tester.getLastResponseAsString().contains("errorBox"));

		post("allowed");
		// the required field is left empty
		tester.getRequest().getPostParameters().setParameterValue(inputName("errorField"), "");
		tester.executeUrl(formUrl(variant));

		assertTrue(FixturePage.submitted.isEmpty(), FixturePage.submitted::toString);
		String markup = tester.getLastResponseAsString();
		assertTrue(markup.contains("class=\"error\""), markup);
		assertTrue(markup.contains("wicket:id=\"errorBox\""), markup);
	}

	/**
	 * A component whose visibility depends on the outcome of the submission, decided in
	 * {@code onConfigure()} of the form itself, renders that outcome.
	 */
	@ParameterizedTest(name = "{0}")
	@MethodSource("variants")
	void formRendersTheStateTheSubmissionLeftBehind(String name,
		Class<? extends FixturePage> variant)
	{
		tester.startPage(variant);
		assertFalse(tester.getLastResponseAsString().contains("saved-marker"));

		submit(variant, "save");

		assertTrue(tester.getLastResponseAsString().contains("saved-marker"),
			tester.getLastResponseAsString());
	}

	/**
	 * Only the components the submission depends on are configured before it: the form and its
	 * form components twice (once for the submission, once for the render), a component outside the
	 * form once, and a component in a container that is not visible not at all.
	 * <p>
	 * In variants B and D the listener's component does not exist until the page has been prepared
	 * for render, which configures the whole page before the submission. The component outside the
	 * form is then configured twice as well, so that the render does not reuse that state.
	 */
	@ParameterizedTest(name = "{0}")
	@MethodSource("variants")
	void onlyTheComponentsTheSubmissionDependsOnAreConfiguredTwice(String name,
		Class<? extends FixturePage> variant)
	{
		submit(variant, "allowed", "allowedField", "a");

		assertEquals(Arrays.asList("allowed", "form"), FixturePage.submitted);
		assertEquals(2, FixturePage.configured.get("form"), FixturePage.configured::toString);
		assertEquals(2, FixturePage.configured.get("allowedField"),
			FixturePage.configured::toString);
		int outside = variant == VariantB.class || variant == VariantD.class ? 2 : 1;
		assertEquals(outside, FixturePage.configured.get("outside"),
			FixturePage.configured::toString);
		assertNull(FixturePage.configured.get("groupField"), FixturePage.configured::toString);
	}

	/**
	 * Control: on a stored page that has been rendered, form processing reads what the render
	 * decided, and nothing is configured before the submission.
	 */
	@Test
	void nothingIsConfiguredBeforeASubmissionOnARenderedPage()
	{
		tester.startPage(StatefulPage.class);
		assertFalse(tester.getLastRenderedPage().isPageStateless());
		FixturePage.configured.clear();

		FormTester formTester = tester.newFormTester("c:form");
		formTester.setValue("allowedField", "a");
		formTester.setValue("errorField", "ok");
		formTester.submit("allowed");

		assertEquals(Arrays.asList("allowed", "form"), FixturePage.submitted);
		assertEquals("a", FixturePage.written.get("allowedField"));
		assertEquals(1, FixturePage.configured.get("form"), FixturePage.configured::toString);
		assertEquals(1, FixturePage.configured.get("allowedField"),
			FixturePage.configured::toString);
	}

	/**
	 * A stateful page that was stored before it was rendered - as with
	 * {@link RenderStrategy#REDIRECT_TO_RENDER}, which renders it in the request that follows the
	 * redirect - has never been configured either. A listener URL aimed at that instance must be
	 * gated just the same.
	 */
	@Test
	void restrictedSubmitterIsNotInvokedOnAStoredPageThatWasNeverRendered()
	{
		tester.getApplication()
			.getRequestCycleSettings()
			.setRenderStrategy(RenderStrategy.REDIRECT_TO_RENDER);
		tester.setFollowRedirects(false);

		tester.startPage(LauncherPage.class);
		tester.clickLink("launch");
		String location = tester.getLastResponse().getRedirectLocation();
		assertNotNull(location);
		// e.g. ./bookmarkable/...StatefulPage?2
		String pageId = location.substring(location.lastIndexOf('?') + 1);
		assertTrue(pageId.matches("\\d+"), location);

		tester.getRequest()
			.getPostParameters()
			.setParameterValue("restricted", "x");
		tester.getRequest()
			.getPostParameters()
			.setParameterValue("errorField", "ok");

		WicketRuntimeException e = assertThrows(WicketRuntimeException.class,
			() -> tester.executeUrl("wicket/bookmarkable/" + StatefulPage.class.getName() + "?" +
				pageId + "-0.-c-form"));

		assertTrue(e.getMessage().contains("is not visible"), e.getMessage());
		assertTrue(FixturePage.submitted.isEmpty(), FixturePage.submitted::toString);
		// configuring before the listener changes visibility, which must not give the page a new
		// id, just as the render doesn't
		assertEquals(Integer.parseInt(pageId), FixturePage.lastPageId);
	}

	/**
	 * A RENDER denial applies even when the component's {@code onConfigure()}, here through a
	 * behavior, asked for its visibility in the hierarchy before the denial was made.
	 */
	@Test
	void renderDenialAppliesWhenVisibilityWasAskedDuringOnConfigure()
	{
		denyRender("restricted", "restrictedField", "external", "askingRestricted");

		tester.startPage(AskingPage.class);
		assertFalse(tester.getLastResponseAsString().contains("wicket:id=\"askingRestricted\""));

		WicketRuntimeException e = assertThrows(WicketRuntimeException.class,
			() -> submit(AskingPage.class, "askingRestricted"));

		assertTrue(e.getMessage().contains("is not visible"), e.getMessage());
		assertTrue(FixturePage.submitted.isEmpty(), FixturePage.submitted::toString);
	}

	/**
	 * A submit button that {@code onConfigure()} replaces is resolved after configuration, so a
	 * click on it reaches the replacement, the instance that was rendered.
	 */
	@Test
	void submitterReplacedInOnConfigureIsResolvedAfterConfiguration()
	{
		submit(ReplacingPage.class, "swapped");

		assertEquals(Arrays.asList("swapped-replacement", "form"), FixturePage.submitted);
	}

	/**
	 * A RENDER denial applies to the replacement of a submit button that {@code onConfigure()}
	 * replaces, not just to the instance the page was constructed with.
	 */
	@Test
	void renderDeniedReplacementIsNotInvoked()
	{
		denyRender("restricted", "restrictedField", "external", "swapped");

		tester.startPage(ReplacingPage.class);
		assertFalse(tester.getLastResponseAsString().contains("wicket:id=\"swapped\""));

		WicketRuntimeException e = assertThrows(WicketRuntimeException.class,
			() -> submit(ReplacingPage.class, "swapped"));

		assertTrue(e.getMessage().contains("is not visible"), e.getMessage());
		assertTrue(FixturePage.submitted.isEmpty(), FixturePage.submitted::toString);
	}

	/**
	 * A submitting component that is no longer part of the page is refused.
	 */
	@Test
	void detachedSubmitterIsNotInvoked()
	{
		tester.startPage(DetachingPage.class);

		WicketRuntimeException e = assertThrows(WicketRuntimeException.class,
			() -> tester.executeUrl(
				"wicket/bookmarkable/" + DetachingPage.class.getName() + "?-1.-c-form-detach"));

		assertTrue(e.getMessage().contains("is not part of the page"), e.getMessage());
		assertTrue(FixturePage.submitted.isEmpty(), FixturePage.submitted::toString);
	}

	/**
	 * A listener below a container hidden in {@code onConfigure()} is refused, without calling
	 * {@code onConfigure()} below that container.
	 */
	@Test
	void listenerBelowAHiddenContainerIsNotConfigured()
	{
		tester.startPage(HiddenContainerPage.class);
		assertFalse(tester.getLastResponseAsString().contains("wicket:id=\"hiddenBox\""));
		FixturePage.configured.clear();

		assertThrows(ListenerInvocationNotAllowedException.class,
			() -> tester.executeUrl("wicket/bookmarkable/" + HiddenContainerPage.class.getName() +
				"?-1.-c-form-hiddenBox-hiddenLink"));

		assertTrue(FixturePage.submitted.isEmpty(), FixturePage.submitted::toString);
		assertNull(FixturePage.configured.get("hiddenLink"), FixturePage.configured::toString);
	}

	/**
	 * A stateful form submitted through Ajax, on a page instance created for the request because
	 * the application allows listeners after expiry. The submitting component is the listener, not
	 * the form, so the form components have to be configured by the form itself. The self-disabling
	 * save button renders disabled in the Ajax response.
	 */
	@Test
	void ajaxSubmissionOnAFreshInstanceOfAStatefulPage()
	{
		tester.getApplication().getPageSettings().setCallListenerAfterExpiry(true);
		tester.getApplication().getPageSettings().setRecreateBookmarkablePagesAfterExpiry(true);

		tester.startPage(AjaxPage.class);
		assertFalse(tester.getLastRenderedPage().isPageStateless());
		post(null, "allowedField", "a", "restrictedField", "r", "hiddenField", "h");
		tester.getRequest()
			.getPostParameters()
			.setParameterValue(inputName("ajaxSave"), "x");

		tester.executeAjaxUrl(Url.parse(
			"wicket/bookmarkable/" + AjaxPage.class.getName() + "?-1.0-c-form-ajaxSave"));

		assertEquals(Arrays.asList("ajaxSave", "form"), FixturePage.submitted);
		assertEquals("a", FixturePage.written.get("allowedField"));
		assertFalse(FixturePage.written.containsKey("restrictedField"), FixturePage.written::toString);
		assertFalse(FixturePage.written.containsKey("hiddenField"), FixturePage.written::toString);
		String response = tester.getLastResponseAsString();
		assertTrue(response.contains("disabled=\"disabled\""), response);
	}

	/**
	 * Builds the form, its children and a submit link outside it, and records what happens to them
	 * in static fields: a fresh page instance is created per request.
	 */
	public abstract static class FixturePage extends WebPage implements IMarkupResourceStreamProvider
	{
		private static final long serialVersionUID = 1L;

		static final List<String> submitted = new ArrayList<>();
		static final Map<String, String> written = new HashMap<>();
		static final Map<String, Integer> configured = new HashMap<>();
		static boolean unsaved;
		static int lastPageId;

		static void reset()
		{
			submitted.clear();
			written.clear();
			configured.clear();
			unsaved = true;
			lastPageId = -1;
		}

		static void count(Component component)
		{
			configured.merge(component.getId(), 1, Integer::sum);
		}

		FixturePage()
		{
			add(new Label("outside", "outside")
			{
				@Override
				protected void onConfigure()
				{
					super.onConfigure();
					count(this);
				}
			});
		}

		/**
		 * @return the form, with its children unless they are added in its onInitialize()
		 */
		final Form<Void> newForm(boolean childrenInOnInitialize)
		{
			Form<Void> form = new StatelessForm<Void>("form")
			{
				@Override
				protected void onInitialize()
				{
					super.onInitialize();
					if (childrenInOnInitialize)
					{
						addChildren(this);
					}
				}

				@Override
				protected void onConfigure()
				{
					super.onConfigure();
					count(this);
					get("savedMarker").setVisible(!unsaved);
				}

				@Override
				protected void onSubmit()
				{
					submitted.add("form");
				}
			};
			if (!childrenInOnInitialize)
			{
				addChildren(form);
			}
			return form;
		}

		void addChildren(Form<?> form)
		{
			form.add(new RecordingButton("allowed"));
			form.add(new RecordingButton("restricted"));
			form.add(new RecordingButton("hidden")
			{
				@Override
				protected void onConfigure()
				{
					super.onConfigure();
					setVisible(false);
				}
			});
			form.add(new RecordingButton("disabled")
			{
				@Override
				protected void onConfigure()
				{
					super.onConfigure();
					setEnabled(false);
				}
			});
			form.add(new RecordingButton("behaviorHidden").add(new Behavior()
			{
				@Override
				public void onConfigure(Component component)
				{
					component.setVisible(false);
				}
			}));
			form.add(new RecordingButton("save")
			{
				@Override
				protected void onConfigure()
				{
					super.onConfigure();
					setEnabled(unsaved);
				}

				@Override
				public void onSubmit()
				{
					super.onSubmit();
					unsaved = false;
				}
			});

			form.add(new RecordingField("allowedField"));
			form.add(new RecordingField("restrictedField"));
			form.add(new RecordingField("hiddenField")
			{
				@Override
				protected void onConfigure()
				{
					super.onConfigure();
					setVisible(false);
				}
			});

			RecordingField errorField = new RecordingField("errorField");
			errorField.setRequired(true);
			errorField.add(new Behavior()
			{
				private boolean invalid;

				@Override
				public void onConfigure(Component component)
				{
					invalid = !((FormComponent<?>)component).isValid();
				}

				@Override
				public void onComponentTag(Component component, ComponentTag tag)
				{
					if (invalid)
					{
						tag.put("class", "error");
					}
				}
			});
			form.add(errorField);

			form.add(new WebMarkupContainer("errorBox")
			{
				@Override
				protected void onConfigure()
				{
					super.onConfigure();
					setVisible(form.hasError());
				}
			});
			form.add(new WebMarkupContainer("savedMarker"));

			WebMarkupContainer group = new WebMarkupContainer("group")
			{
				@Override
				protected void onConfigure()
				{
					super.onConfigure();
					setVisible(false);
				}
			};
			group.add(new RecordingField("groupField"));
			form.add(group);

			Form<Void> nested = new StatelessForm<Void>("nested")
			{
				@Override
				protected void onConfigure()
				{
					super.onConfigure();
					setVisible(false);
				}

				@Override
				protected void onSubmit()
				{
					submitted.add("nested");
				}
			};
			nested.add(new RecordingField("nestedField"));
			form.add(nested);

			addFormExtras(form);
		}

		/** Hook for additional children of the form. */
		void addFormExtras(Form<?> form)
		{
		}

		static Component newExternal(Form<?> form)
		{
			return new SubmitLink("external", form)
			{
				@Override
				public void onSubmit()
				{
					submitted.add("external");
				}
			};
		}

		String formExtrasMarkup()
		{
			return "";
		}

		@Override
		public IResourceStream getMarkupResourceStream(MarkupContainer container,
			Class<?> containerClass)
		{
			return new StringResourceStream("<html><body>" //
				+ "<span wicket:id=\"outside\"></span>" //
				+ "<div wicket:id=\"c\">" //
				+ "<form wicket:id=\"form\">" //
				+ "<input type=\"submit\" wicket:id=\"allowed\"/>" //
				+ "<input type=\"submit\" wicket:id=\"restricted\"/>" //
				+ "<input type=\"submit\" wicket:id=\"hidden\"/>" //
				+ "<input type=\"submit\" wicket:id=\"disabled\"/>" //
				+ "<input type=\"submit\" wicket:id=\"behaviorHidden\"/>" //
				+ "<input type=\"submit\" wicket:id=\"save\"/>" //
				+ "<input type=\"text\" wicket:id=\"allowedField\"/>" //
				+ "<input type=\"text\" wicket:id=\"restrictedField\"/>" //
				+ "<input type=\"text\" wicket:id=\"hiddenField\"/>" //
				+ "<input type=\"text\" wicket:id=\"errorField\"/>" //
				+ "<div wicket:id=\"errorBox\">errors</div>" //
				+ "<div wicket:id=\"savedMarker\">saved-marker</div>" //
				+ "<div wicket:id=\"group\"><input type=\"text\" wicket:id=\"groupField\"/></div>" //
				+ "<div wicket:id=\"nested\"><input type=\"text\" wicket:id=\"nestedField\"/></div>" //
				+ formExtrasMarkup() //
				+ "</form>" //
				+ "<a wicket:id=\"external\">external</a>" //
				+ "</div>" //
				+ "</body></html>");
		}
	}

	private static class RecordingButton extends Button
	{
		RecordingButton(String id)
		{
			super(id);
		}

		@Override
		public void onSubmit()
		{
			FixturePage.submitted.add(getId());
		}
	}

	private static class RecordingField extends TextField<String>
	{
		RecordingField(final String id)
		{
			super(id, new Model<String>()
			{
				@Override
				public void setObject(String object)
				{
					super.setObject(object);
					FixturePage.written.put(id, object);
				}
			});
		}

		@Override
		protected void onConfigure()
		{
			super.onConfigure();
			FixturePage.count(this);
			FixturePage.lastPageId = getPage().getPageId();
		}
	}

	/** The form and its children are added in constructors. */
	public static class VariantA extends FixturePage
	{
		private static final long serialVersionUID = 1L;

		public VariantA()
		{
			WebMarkupContainer c = new WebMarkupContainer("c");
			add(c);
			Form<Void> form = newForm(false);
			c.add(form, newExternal(form));
		}
	}

	/** The form is added in the page's onInitialize(). */
	public static class VariantB extends FixturePage
	{
		private static final long serialVersionUID = 1L;

		public VariantB()
		{
			add(new WebMarkupContainer("c"));
		}

		@Override
		protected void onInitialize()
		{
			super.onInitialize();
			Form<Void> form = newForm(false);
			((MarkupContainer)get("c")).add(form, newExternal(form));
		}
	}

	/** The form is added in a constructor, its children in the form's onInitialize(). */
	public static class VariantC extends FixturePage
	{
		private static final long serialVersionUID = 1L;

		public VariantC()
		{
			WebMarkupContainer c = new WebMarkupContainer("c");
			add(c);
			Form<Void> form = newForm(true);
			c.add(form, newExternal(form));
		}
	}

	/** The form is added in its container's onInitialize(). */
	public static class VariantD extends FixturePage
	{
		private static final long serialVersionUID = 1L;

		public VariantD()
		{
			add(new WebMarkupContainer("c")
			{
				@Override
				protected void onInitialize()
				{
					super.onInitialize();
					Form<Void> form = newForm(false);
					add(form, newExternal(form));
				}
			});
		}
	}

	/** Variant A, made stateful. */
	public static class StatefulPage extends VariantA
	{
		private static final long serialVersionUID = 1L;

		public StatefulPage()
		{
			setStatelessHint(false);
		}
	}

	/** Variant A with an Ajax save button, which makes the page stateful. */
	public static class AjaxPage extends VariantA
	{
		private static final long serialVersionUID = 1L;

		@Override
		void addFormExtras(Form<?> form)
		{
			form.add(new AjaxButton("ajaxSave")
			{
				@Override
				protected void onConfigure()
				{
					super.onConfigure();
					setEnabled(unsaved);
				}

				@Override
				protected void onSubmit(AjaxRequestTarget target)
				{
					submitted.add(getId());
					unsaved = false;
					target.add(this);
				}
			}.setOutputMarkupId(true));
		}

		@Override
		String formExtrasMarkup()
		{
			return "<input type=\"submit\" wicket:id=\"ajaxSave\"/>";
		}
	}

	/** A RENDER-denied submit button whose behavior asks for its visibility in onConfigure(). */
	public static class AskingPage extends VariantA
	{
		private static final long serialVersionUID = 1L;

		@Override
		void addFormExtras(Form<?> form)
		{
			form.add(new RecordingButton("askingRestricted").add(new Behavior()
			{
				@Override
				public void onConfigure(Component component)
				{
					component.isVisibleInHierarchy();
				}
			}));
		}

		@Override
		String formExtrasMarkup()
		{
			return "<input type=\"submit\" wicket:id=\"askingRestricted\"/>";
		}
	}

	/** A submit button that its container replaces in onConfigure(). */
	public static class ReplacingPage extends VariantA
	{
		private static final long serialVersionUID = 1L;

		@Override
		void addFormExtras(Form<?> form)
		{
			WebMarkupContainer swap = new WebMarkupContainer("swap")
			{
				@Override
				protected void onConfigure()
				{
					super.onConfigure();
					addOrReplace(newSwapped("swapped-replacement"));
				}
			};
			swap.add(newSwapped("swapped-original"));
			form.add(swap);
		}

		private static Button newSwapped(String record)
		{
			return new Button("swapped")
			{
				@Override
				public void onSubmit()
				{
					submitted.add(record);
				}
			};
		}

		@Override
		String formExtrasMarkup()
		{
			return "<div wicket:id=\"swap\"><input type=\"submit\" wicket:id=\"swapped\"/></div>";
		}
	}

	/** A link that submits the form with a submit button it has just removed from the page. */
	public static class DetachingPage extends VariantA
	{
		private static final long serialVersionUID = 1L;

		@Override
		void addFormExtras(Form<?> form)
		{
			form.add(new StatelessLink<Void>("detach")
			{
				@Override
				public void onClick()
				{
					Form<?> form = findParent(Form.class);
					Component allowed = form.get("allowed");
					form.remove(allowed);
					form.onFormSubmitted((IFormSubmitter)allowed);
				}
			});
		}

		@Override
		String formExtrasMarkup()
		{
			return "<a wicket:id=\"detach\">detach</a>";
		}
	}

	/** A link inside a container that onConfigure() hides. */
	public static class HiddenContainerPage extends VariantA
	{
		private static final long serialVersionUID = 1L;

		@Override
		void addFormExtras(Form<?> form)
		{
			WebMarkupContainer hiddenBox = new WebMarkupContainer("hiddenBox")
			{
				@Override
				protected void onConfigure()
				{
					super.onConfigure();
					setVisible(false);
				}
			};
			hiddenBox.add(new StatelessLink<Void>("hiddenLink")
			{
				@Override
				protected void onConfigure()
				{
					super.onConfigure();
					count(this);
				}

				@Override
				public void onClick()
				{
					submitted.add(getId());
				}
			});
			form.add(hiddenBox);
		}

		@Override
		String formExtrasMarkup()
		{
			return "<div wicket:id=\"hiddenBox\"><a wicket:id=\"hiddenLink\">hidden</a></div>";
		}
	}

	/** Sends the browser to a {@link StatefulPage} instance that is stored but not yet rendered. */
	public static class LauncherPage extends WebPage implements IMarkupResourceStreamProvider
	{
		private static final long serialVersionUID = 1L;

		public LauncherPage()
		{
			add(new Link<Void>("launch")
			{
				@Override
				public void onClick()
				{
					setResponsePage(new StatefulPage());
				}
			});
		}

		@Override
		public IResourceStream getMarkupResourceStream(MarkupContainer container,
			Class<?> containerClass)
		{
			return new StringResourceStream(
				"<html><body><a wicket:id=\"launch\">launch</a></body></html>");
		}
	}
}
