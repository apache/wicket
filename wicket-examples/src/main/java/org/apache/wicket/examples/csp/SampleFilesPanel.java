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
import org.apache.wicket.ajax.markup.html.form.AjaxCheckBox;
import org.apache.wicket.markup.head.CssHeaderItem;
import org.apache.wicket.markup.head.IHeaderResponse;
import org.apache.wicket.markup.html.WebMarkupContainer;
import org.apache.wicket.markup.html.basic.Label;
import org.apache.wicket.markup.html.form.Form;
import org.apache.wicket.markup.html.link.ResourceLink;
import org.apache.wicket.markup.html.list.ListItem;
import org.apache.wicket.markup.html.list.ListView;
import org.apache.wicket.markup.html.panel.Panel;
import org.apache.wicket.model.IModel;
import org.apache.wicket.model.Model;
import org.apache.wicket.model.ResourceModel;
import org.apache.wicket.request.mapper.parameter.PageParameters;
import org.apache.wicket.request.resource.CssResourceReference;
import org.apache.wicket.request.resource.ResourceReference;
import org.apache.wicket.util.string.Strings;

/**
 * Lists the {@link SampleFile}s in a table with a link for every content type each one is served
 * with, and shows the file of the link that is clicked in a frame next to the table. A file can
 * have a note, shown above its links, under the key {@code note.} followed by its name. A check box
 * above the table makes the links ask for {@code X-Content-Type-Options: nosniff}, so a file can be
 * opened with and without it, and so does a check box for the {@code Content-Security-Policy}
 * header of the resources.
 */
public class SampleFilesPanel extends Panel
{
	private static final long serialVersionUID = 1L;

	private static final ResourceReference CSS = new CssResourceReference(SampleFilesPanel.class,
		"SampleFilesPanel.css");

	/**
	 * @param id
	 *            the component id
	 */
	public SampleFilesPanel(String id)
	{
		super(id);

		String frame = id + "Frame";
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
							.add(AttributeModifier.replace("target", frame)));
					}
				});
			}
		});
		add(new WebMarkupContainer("frame").add(AttributeModifier.replace("name", frame)));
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
	}
}
