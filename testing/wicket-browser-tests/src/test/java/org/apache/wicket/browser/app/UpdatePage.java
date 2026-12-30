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
package org.apache.wicket.browser.app;

import java.util.List;

import org.apache.wicket.Component;
import org.apache.wicket.ajax.AjaxRequestTarget;
import org.apache.wicket.ajax.markup.html.AjaxLink;
import org.apache.wicket.core.request.handler.IPartialPageRequestHandler;
import org.apache.wicket.markup.head.IHeaderResponse;
import org.apache.wicket.markup.head.JavaScriptHeaderItem;
import org.apache.wicket.markup.html.WebMarkupContainer;
import org.apache.wicket.markup.html.WebPage;
import org.apache.wicket.markup.html.basic.Label;
import org.apache.wicket.markup.html.list.ListItem;
import org.apache.wicket.markup.html.list.ListView;
import org.apache.wicket.protocol.ws.api.WebSocketBehavior;
import org.apache.wicket.protocol.ws.api.WebSocketRequestHandler;
import org.apache.wicket.protocol.ws.api.message.TextMessage;

/**
 * A page that replaces its {@code content} with something that brings a script along, by Ajax when
 * the link of an {@link Update} is clicked, and over its WebSocket when it receives its name.
 */
public class UpdatePage extends WebPage
{
	private static final long serialVersionUID = 1L;

	/**
	 * What the update adds to the page.
	 */
	public enum Update
	{
		/** A model value with an inline script, which is not escaped. */
		INLINE_SCRIPT,

		/** A model value with a script of the application's own host, which is not escaped. */
		EXTERNAL_SCRIPT,

		/** Header items with an inline and an external script and a style. */
		HEADER_ITEMS,

		/** Components of wicket-extensions, which load their scripts with the update. Ajax only. */
		COMPONENTS
	}

	/**
	 * Construct.
	 */
	public UpdatePage()
	{
		add(new WebMarkupContainer("content").setOutputMarkupId(true));
		add(new ListView<>("updates", List.of(Update.values()))
		{
			private static final long serialVersionUID = 1L;

			@Override
			protected void populateItem(ListItem<Update> item)
			{
				item.add(new AjaxLink<>("update", item.getModel())
				{
					private static final long serialVersionUID = 1L;

					@Override
					public void onClick(AjaxRequestTarget target)
					{
						update(getModelObject(), target);
					}
				}.setMarkupId(item.getModelObject().name()));
			}
		});
		add(new WebSocketBehavior()
		{
			private static final long serialVersionUID = 1L;

			@Override
			protected void onMessage(WebSocketRequestHandler handler, TextMessage message)
			{
				update(Update.valueOf(message.getText()), handler);
			}
		});
	}

	private void update(Update update, IPartialPageRequestHandler target)
	{
		Component content = switch (update)
		{
			case INLINE_SCRIPT -> new Label("content", "<script>window.injected = true;</script>")
				.setEscapeModelStrings(false);
			case EXTERNAL_SCRIPT -> new Label("content",
				"<script src=\"" + urlFor(ScriptedContent.EXTERNAL, null) + "\"></script>")
					.setEscapeModelStrings(false);
			case HEADER_ITEMS -> new ScriptedContent("content");
			case COMPONENTS -> new ComponentsPanel("content");
		};
		replace(content.setOutputMarkupId(true));
		target.add(content);
		if (content instanceof ComponentsPanel panel && target instanceof AjaxRequestTarget ajax)
		{
			panel.openDialog(ajax);
		}
		target.appendJavaScript("window.finished = true;");
	}

	@Override
	public void renderHead(IHeaderResponse response)
	{
		super.renderHead(response);
		response.render(JavaScriptHeaderItem.forReference(SocketPage.EVENTS));
	}
}
