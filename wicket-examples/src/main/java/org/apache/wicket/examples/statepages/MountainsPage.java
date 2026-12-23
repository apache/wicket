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
package org.apache.wicket.examples.statepages;

import java.io.Serializable;
import java.util.Iterator;

import org.apache.wicket.ajax.AjaxRequestTarget;
import org.apache.wicket.ajax.form.AjaxFormComponentUpdatingBehavior;
import org.apache.wicket.ajax.markup.html.AjaxLink;
import org.apache.wicket.ajax.markup.html.form.AjaxButton;
import org.apache.wicket.ajax.markup.html.navigation.paging.AjaxPagingNavigator;
import org.apache.wicket.examples.WicketExampleHeader;
import org.apache.wicket.examples.WicketExamplePage;
import org.apache.wicket.examples.source.SourcesPage;
import org.apache.wicket.markup.head.CssHeaderItem;
import org.apache.wicket.markup.head.IHeaderResponse;
import org.apache.wicket.markup.html.WebMarkupContainer;
import org.apache.wicket.markup.html.basic.Label;
import org.apache.wicket.markup.html.form.Form;
import org.apache.wicket.markup.html.form.TextField;
import org.apache.wicket.markup.html.link.BookmarkablePageLink;
import org.apache.wicket.markup.html.link.ExternalLink;
import org.apache.wicket.markup.html.panel.FeedbackPanel;
import org.apache.wicket.markup.repeater.Item;
import org.apache.wicket.markup.repeater.data.DataView;
import org.apache.wicket.markup.repeater.data.IDataProvider;
import org.apache.wicket.model.IModel;
import org.apache.wicket.request.cycle.RequestCycle;
import org.apache.wicket.request.resource.CssResourceReference;
import org.apache.wicket.statepages.StatePage;
import org.apache.wicket.validation.validator.RangeValidator;

/**
 * A filtered and paged table with a form for the selected row, of which only {@link State} is
 * stored.
 */
public class MountainsPage extends StatePage<MountainsPage.State>
{
	private static final long serialVersionUID = 1L;

	/**
	 * All that can't be found out again.
	 */
	public record State(String filter, Integer selected, Integer climbers) implements Serializable
	{
		State withFilter(String filter)
		{
			return new State(filter, selected, climbers);
		}

		State withSelected(Integer selected)
		{
			return new State(filter, selected, null);
		}

		State withClimbers(Integer climbers)
		{
			return new State(filter, selected, climbers);
		}
	}

	@Override
	protected State newState()
	{
		return new State(null, null, null);
	}

	@Override
	protected void build(IModel<State> state)
	{
		add(new WicketExampleHeader("pageHeader"));
		add(new BookmarkablePageLink<Void>("sources", SourcesPage.class,
			SourcesPage.generatePageParameters(this)));
		add(new ExternalLink("index",
			() -> RequestCycle.get().getUrlRenderer().renderContextRelativeUrl("index.html")));

		WebMarkupContainer table = new WebMarkupContainer("table");
		table.setOutputMarkupId(true);
		add(table);

		WebMarkupContainer details = new WebMarkupContainer("details")
		{
			private static final long serialVersionUID = 1L;

			@Override
			protected void onConfigure()
			{
				super.onConfigure();
				setVisible(state.getObject().selected() != null);
			}
		};
		details.setOutputMarkupPlaceholderTag(true);
		add(details);

		DataView<Mountain> rows = new DataView<>("rows", new Mountains(state), 5)
		{
			private static final long serialVersionUID = 1L;

			@Override
			protected void populateItem(Item<Mountain> item)
			{
				item.add(new Label("height", item.getModel().map(Mountain::height)));
				item.add(new AjaxLink<>("select", item.getModel())
				{
					private static final long serialVersionUID = 1L;

					@Override
					public void onClick(AjaxRequestTarget target)
					{
						state.setObject(state.getObject().withSelected(getModelObject().id()));
						target.add(details);
					}
				}.setBody(item.getModel().map(Mountain::name)));
			}
		};
		table.add(rows);
		table.add(new AjaxPagingNavigator("navigator", rows));

		TextField<String> filter = new TextField<>("filter",
			bind(State::filter, State::withFilter), String.class);
		filter.add(new AjaxFormComponentUpdatingBehavior("input")
		{
			private static final long serialVersionUID = 1L;

			@Override
			protected void onUpdate(AjaxRequestTarget target)
			{
				rows.setCurrentPage(0);
				target.add(table);
			}
		});
		add(filter);

		details.add(
			new Label("name", state.map(State::selected).map(Mountain::get).map(Mountain::name)));
		Form<Void> form = new Form<>("form");
		details.add(form);
		form.add(new FeedbackPanel("feedback"));
		form.add(new TextField<>("climbers", bind(State::climbers, State::withClimbers),
			Integer.class).setRequired(true).add(RangeValidator.range(1, 12)));
		form.add(new AjaxButton("book")
		{
			private static final long serialVersionUID = 1L;

			@Override
			protected void onSubmit(AjaxRequestTarget target)
			{
				info(getString("booked", state));
				target.add(details);
			}

			@Override
			protected void onError(AjaxRequestTarget target)
			{
				target.add(details);
			}
		});
	}

	@Override
	public void renderHead(IHeaderResponse response)
	{
		super.renderHead(response);
		response.render(CssHeaderItem
			.forReference(new CssResourceReference(WicketExamplePage.class, "fonts.css")));
		response.render(CssHeaderItem
			.forReference(new CssResourceReference(WicketExamplePage.class, "style.css")));
	}

	private static class Mountains implements IDataProvider<Mountain>
	{
		private static final long serialVersionUID = 1L;

		private final IModel<State> state;

		private Mountains(IModel<State> state)
		{
			this.state = state;
		}

		@Override
		public Iterator<Mountain> iterator(long first, long count)
		{
			return Mountain.find(state.getObject().filter())
				.stream()
				.skip(first)
				.limit(count)
				.iterator();
		}

		@Override
		public long size()
		{
			return Mountain.find(state.getObject().filter()).size();
		}

		@Override
		public IModel<Mountain> model(Mountain mountain)
		{
			int id = mountain.id();
			return () -> Mountain.get(id);
		}
	}
}
