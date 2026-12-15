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
import org.apache.wicket.markup.head.CssHeaderItem;
import org.apache.wicket.markup.head.IHeaderResponse;
import org.apache.wicket.markup.html.WebMarkupContainer;
import org.apache.wicket.markup.html.basic.Label;
import org.apache.wicket.markup.html.link.ResourceLink;
import org.apache.wicket.markup.html.list.ListItem;
import org.apache.wicket.markup.html.list.ListView;
import org.apache.wicket.markup.html.panel.Panel;
import org.apache.wicket.model.Model;
import org.apache.wicket.model.ResourceModel;
import org.apache.wicket.request.resource.CssResourceReference;
import org.apache.wicket.request.resource.ResourceReference;
import org.apache.wicket.util.string.Strings;

/**
 * Lists the {@link SampleFile}s in a table with a link for every content type each one is served
 * with, and shows the file of the link that is clicked in a frame next to the table. A file can
 * have a note, shown above its links, under the key {@code note.} followed by its name.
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
		add(new ListView<>("files", SampleFile.ALL)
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
						link.add(new ResourceLink<Void>("link",
							new SampleFileReference(file, contentType))
							.setBody(contentType.isEmpty() ? new ResourceModel("noContentType")
								: Model.of(contentType))
							.add(AttributeModifier.replace("target", frame)));
					}
				});
			}
		});
		add(new WebMarkupContainer("frame").add(AttributeModifier.replace("name", frame)));
	}

	@Override
	public void renderHead(IHeaderResponse response)
	{
		super.renderHead(response);

		response.render(CssHeaderItem.forReference(CSS));
	}
}
