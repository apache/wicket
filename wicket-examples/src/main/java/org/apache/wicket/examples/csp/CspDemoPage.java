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
package org.apache.wicket.examples.csp;

import org.apache.wicket.AttributeModifier;
import org.apache.wicket.ajax.AjaxRequestTarget;
import org.apache.wicket.ajax.markup.html.AjaxLink;
import org.apache.wicket.ajax.markup.html.form.AjaxCheckBox;
import org.apache.wicket.examples.WicketExamplePage;
import org.apache.wicket.markup.head.CssHeaderItem;
import org.apache.wicket.markup.head.IHeaderResponse;
import org.apache.wicket.markup.head.JavaScriptHeaderItem;
import org.apache.wicket.markup.html.WebMarkupContainer;
import org.apache.wicket.markup.html.basic.Label;
import org.apache.wicket.markup.html.form.Form;
import org.apache.wicket.markup.html.link.ResourceLink;
import org.apache.wicket.markup.html.list.ListItem;
import org.apache.wicket.markup.html.list.ListView;
import org.apache.wicket.model.IModel;
import org.apache.wicket.model.Model;
import org.apache.wicket.model.ResourceModel;
import org.apache.wicket.request.mapper.parameter.PageParameters;
import org.apache.wicket.request.resource.CssResourceReference;
import org.apache.wicket.request.resource.JavaScriptResourceReference;
import org.apache.wicket.request.resource.ResourceReference;
import org.apache.wicket.util.string.Strings;

/**
 * Demonstrates the CSP of the pages, which disallows execution of inline scripts without nonce,
 * and the one of the resources. For the latter it lists the {@link SampleFile}s in a table with a
 * link for every content type each one is served with, and shows the file of the link that is
 * clicked in a frame next to the table. A file can have a note, shown above its links, under the
 * key {@code note.} followed by its name. Two check boxes above the table make the links ask for
 * the files without the {@code Content-Security-Policy} header of the resources and with
 * {@code X-Content-Type-Options: nosniff}, so a file can be opened with and without each.
 */
public class CspDemoPage extends WicketExamplePage
{

	private static final ResourceReference JS_DELAYED =
		new JavaScriptResourceReference(CspDemoPage.class, "delayedVisible.js");

	private static final ResourceReference CSS_DELAYED =
		new CssResourceReference(CspDemoPage.class, "delayedVisible.css");

	private static final ResourceReference CSS =
		new CssResourceReference(CspDemoPage.class, "CspDemoPage.css");

	private static final String FILE_FRAME = "fileFrame";

	private final IModel<Integer> clickMeCountModel = Model.of(0);

	public CspDemoPage()
	{
		super();
		add(new Label("testNonceScript", getString("testNonceScript")));
		add(new Label("testNoNonceScript", getString("testNoNonceScript")));

		final Label clickMeCount = new Label("clickMeCount", clickMeCountModel);
		clickMeCount.setOutputMarkupId(true);
		add(clickMeCount);

		final WebMarkupContainer delayedVisible = new WebMarkupContainer("delayedVisible")
		{
			private static final long serialVersionUID = 1L;

			@Override
			public void renderHead(IHeaderResponse response)
			{
				super.renderHead(response);

				response.render(JavaScriptHeaderItem.forReference(JS_DELAYED));
				response.render(CssHeaderItem.forReference(CSS_DELAYED));
			}
		};
		delayedVisible.setOutputMarkupPlaceholderTag(true);
		delayedVisible.setVisible(false);
		add(delayedVisible);
		
		WebMarkupContainer blacktext = new WebMarkupContainer("blacktext");
		blacktext.setOutputMarkupId(true);
		add(blacktext);

		add(new AjaxLink<String>("clickMe")
		{
			private static final long serialVersionUID = 1L;

			@Override
			public void onClick(AjaxRequestTarget target)
			{
				clickMeCountModel.setObject(clickMeCountModel.getObject() + 1);

				// target.add (works even without unsafe-eval)
				target.add(clickMeCount);

				// append javascript (works even without unsafe-eval)
				target.appendJavaScript(
					"document.querySelector(\".click-me-text\").textContent = \"replaced\";");

				delayedVisible.setVisible(true);
				target.add(delayedVisible);
				
				blacktext.add(AttributeModifier.replace("style", "color: red"));
				target.add(blacktext);
			}
		}.setOutputMarkupId(true));

		addSampleFiles();
	}

	private void addSampleFiles()
	{
		IModel<Boolean> csp = Model.of(true);
		IModel<Boolean> nosniff = Model.of(false);
		WebMarkupContainer table = new WebMarkupContainer("table");
		table.setOutputMarkupId(true);
		add(new Form<Void>("options").add(new OptionCheckBox("csp", csp, table),
			new OptionCheckBox("nosniff", nosniff, table)));
		add(table);
		table.add(new ListView<>("files", SampleFile.ALL)
		{
			private static final long serialVersionUID = 1L;

			@Override
			protected void populateItem(ListItem<SampleFile> item)
			{
				SampleFile file = item.getModelObject();
				item.add(new Label("name", file.name()));
				item.add(new Label("note", new ResourceModel("note." + file.name(), ""))
				{
					private static final long serialVersionUID = 1L;

					@Override
					protected void onConfigure()
					{
						super.onConfigure();

						setVisible(Strings.isEmpty(getDefaultModelObjectAsString()) == false);
					}
				});
				item.add(new ListView<>("contentTypes", file.contentTypes())
				{
					private static final long serialVersionUID = 1L;

					@Override
					protected void populateItem(ListItem<String> link)
					{
						String contentType = link.getModelObject();
						PageParameters parameters = new PageParameters();
						if (csp.getObject() == false)
						{
							parameters.set(SampleFileResource.NO_CSP, true);
						}
						if (nosniff.getObject())
						{
							parameters.set(SampleFileResource.NOSNIFF, true);
						}
						link.add(new ResourceLink<Void>("link",
							new SampleFileReference(file, contentType), parameters)
							.setBody(contentType.isEmpty() ? new ResourceModel("noContentType")
								: Model.of(contentType))
							.add(AttributeModifier.replace("target", FILE_FRAME)));
					}
				});
			}
		});
		add(new WebMarkupContainer("frame").add(AttributeModifier.replace("name", FILE_FRAME)));
	}

	/**
	 * A check box that renders the table of the files again when it changes, so their links carry
	 * the new options.
	 */
	private static class OptionCheckBox extends AjaxCheckBox
	{
		private static final long serialVersionUID = 1L;

		private final WebMarkupContainer table;

		OptionCheckBox(String id, IModel<Boolean> model, WebMarkupContainer table)
		{
			super(id, model);
			this.table = table;
		}

		@Override
		protected void onUpdate(AjaxRequestTarget target)
		{
			target.add(table);
		}
	}

	@Override
	public void renderHead(IHeaderResponse response)
	{
		super.renderHead(response);
		response.render(CssHeaderItem.forReference(CSS));
		// Add inline script with nonce
		response.render(JavaScriptHeaderItem.forScript(
			"$(function(){$(\".test-nonce-script\").text(\"Text injected by script with nonce: success\");});",
			"test-nonce-script"));
		// Add inline css with nonce
		response.render(
			CssHeaderItem.forCSS(".injected-style--with-nonce{color: green; font-weight: bold;}",
				"injected-style-with-nonce"));
	}

	@Override
	public void detachModels()
	{
		super.detachModels();
		clickMeCountModel.detach();
	}
}
