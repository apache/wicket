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
package org.apache.wicket.statepages;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.Serializable;
import java.util.Iterator;
import java.util.stream.IntStream;

import org.apache.wicket.DefaultPageManagerProvider;
import org.apache.wicket.IPageManagerProvider;
import org.apache.wicket.MarkupContainer;
import org.apache.wicket.Page;
import org.apache.wicket.ajax.AjaxRequestTarget;
import org.apache.wicket.ajax.markup.html.AjaxLink;
import org.apache.wicket.markup.IMarkupResourceStreamProvider;
import org.apache.wicket.markup.html.WebMarkupContainer;
import org.apache.wicket.markup.html.basic.Label;
import org.apache.wicket.markup.html.form.Form;
import org.apache.wicket.markup.html.form.TextField;
import org.apache.wicket.markup.html.link.Link;
import org.apache.wicket.markup.html.panel.FeedbackPanel;
import org.apache.wicket.markup.repeater.Item;
import org.apache.wicket.markup.repeater.data.DataView;
import org.apache.wicket.markup.repeater.data.IDataProvider;
import org.apache.wicket.mock.MockApplication;
import org.apache.wicket.model.IModel;
import org.apache.wicket.model.Model;
import org.apache.wicket.pageStore.IPageStore;
import org.apache.wicket.pageStore.InMemoryPageStore;
import org.apache.wicket.request.mapper.parameter.PageParameters;
import org.apache.wicket.util.resource.IResourceStream;
import org.apache.wicket.util.resource.StringResourceStream;
import org.apache.wicket.util.tester.FormTester;
import org.apache.wicket.util.tester.WicketTester;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Tests {@link StatePage} with a page store that never keeps an instance, so each request works on
 * a page restored from bytes.
 */
class StatePageTest
{
	private WicketTester tester;

	IStateCodec newCodec()
	{
		return new JavaStateCodec();
	}

	@BeforeEach
	void start()
	{
		tester = new WicketTester(new MockApplication()
		{
			@Override
			protected void init()
			{
				super.init();
				StatePages.setStateCodec(this, newCodec());
				setPageManagerProvider(new DefaultPageManagerProvider(this)
				{
					@Override
					protected IPageStore newPersistentStore()
					{
						return new InMemoryPageStore("statepages", 100);
					}

					@Override
					protected IPageStore newAsynchronousStore(IPageStore pageStore)
					{
						return pageStore;
					}

					@Override
					protected IPageStore newCachingStore(IPageStore pageStore)
					{
						return pageStore;
					}
				});
			}
		})
		{
			@Override
			protected IPageManagerProvider newTestPageManagerProvider()
			{
				return null;
			}
		};
	}

	@AfterEach
	void destroy()
	{
		tester.destroy();
	}

	@Test
	void linkChangesTheState()
	{
		Page first = tester.startPage(CustomersPage.class, new PageParameters().add("title", "All"));

		tester.clickLink("more");
		tester.clickLink("more");

		assertNotSame(first, tester.getLastRenderedPage());
		tester.assertLabel("count", "2");
		tester.assertLabel("title", "All");
	}

	@Test
	void backButton()
	{
		tester.startPage(CustomersPage.class);
		tester.clickLink("more");
		String linkOfTheFirstVersion = "wicket/bookmarkable/" + tester.getLastResponseAsString()
			.replaceAll("(?s).*href=\"\\./([^\"]*-more)\".*", "$1");
		tester.clickLink("more");
		tester.clickLink("more");
		tester.assertLabel("count", "3");

		tester.executeUrl(linkOfTheFirstVersion);

		tester.assertLabel("count", "2");
	}

	@Test
	void formUpdatesTheState()
	{
		tester.startPage(CustomersPage.class);

		FormTester form = tester.newFormTester("form");
		form.setValue("name", "Ann");
		form.setValue("age", "42");
		form.submit();

		tester.assertNoErrorMessage();
		CustomersPage page = (CustomersPage)tester.getLastRenderedPage();
		assertEquals("Ann", page.getState().name());
		assertEquals(42, page.getState().age());
	}

	@Test
	void refusedInputIsKept()
	{
		tester.startPage(CustomersPage.class);
		FormTester form = tester.newFormTester("form");
		form.setValue("name", "Ann");
		form.setValue("age", "old");
		form.submit();
		assertTrue(tester.getLastResponseAsString().contains("feedbackPanelERROR"));

		tester.clickLink("more");

		assertEquals("old", tester.getTagByWicketId("age").getAttribute("value"));
		assertEquals("Ann", tester.getTagByWicketId("name").getAttribute("value"));
		assertNull(((CustomersPage)tester.getLastRenderedPage()).getState().name());
	}

	@Test
	void ajaxFindsTheElementOfTheRenderedPage()
	{
		tester.startPage(CustomersPage.class);
		String markupId = tester.getLastResponseAsString()
			.replaceAll("(?s).*<p id=\"([^\"]*)\".*", "$1");

		tester.clickLink("toggle", true);

		assertTrue(
			tester.getLastResponseAsString().contains("<component id=\"" + markupId + "\""));
		assertTrue(tester.getLastResponseAsString().contains("the details"));

		tester.clickLink("toggle", true);

		assertTrue(
			tester.getLastResponseAsString().contains("<component id=\"" + markupId + "\""));
		assertFalse(tester.getLastResponseAsString().contains("the details"));
	}

	@Test
	void itemsOfATable()
	{
		tester.startPage(CustomersPage.class);
		tester.clickLink("next");
		tester.assertLabel("rows:4:value", "row 3");
		tester.clickLink("more");
		tester.assertLabel("rows:7:value", "row 3");

		tester.clickLink("rows:8:select");

		assertEquals(4, ((CustomersPage)tester.getLastRenderedPage()).getState().selected());
		tester.assertLabel("rows:10:value", "row 3");
	}

	record State(int count, String name, Integer age, boolean details, int selected)
		implements
			Serializable
	{
		State withCount(int count)
		{
			return new State(count, name, age, details, selected);
		}

		State withName(String name)
		{
			return new State(count, name, age, details, selected);
		}

		State withAge(Integer age)
		{
			return new State(count, name, age, details, selected);
		}

		State withDetails(boolean details)
		{
			return new State(count, name, age, details, selected);
		}

		State withSelected(int selected)
		{
			return new State(count, name, age, details, selected);
		}
	}

	public static class CustomersPage extends StatePage<State>
		implements
			IMarkupResourceStreamProvider
	{
		private static final long serialVersionUID = 1L;

		public CustomersPage(PageParameters parameters)
		{
			super(parameters);
		}

		@Override
		protected State newState()
		{
			return new State(0, null, null, false, -1);
		}

		@Override
		protected void build(IModel<State> state)
		{
			add(new Label("title", getPageParameters().get("title").toString("")));
			add(new Label("count", state.map(State::count)));
			add(new Link<Void>("more")
			{
				@Override
				public void onClick()
				{
					state.setObject(state.getObject().withCount(state.getObject().count() + 1));
				}
			});

			add(new FeedbackPanel("feedback"));
			Form<Void> form = new Form<>("form");
			add(form);
			form.add(new TextField<>("name", bind(State::name, State::withName)));
			form.add(new TextField<>("age", bind(State::age, State::withAge), Integer.class));

			WebMarkupContainer details = new WebMarkupContainer("details")
			{
				@Override
				protected void onConfigure()
				{
					super.onConfigure();
					setVisible(state.getObject().details());
				}
			};
			details.setOutputMarkupPlaceholderTag(true);
			add(details);
			add(new AjaxLink<Void>("toggle")
			{
				@Override
				public void onClick(AjaxRequestTarget target)
				{
					state.setObject(state.getObject().withDetails(!state.getObject().details()));
					target.add(details);
				}
			});

			DataView<Integer> rows = new DataView<>("rows", new Rows(), 3)
			{
				@Override
				protected void populateItem(Item<Integer> item)
				{
					item.add(new Label("value", "row " + item.getModelObject()));
					item.add(new Link<>("select", item.getModel())
					{
						@Override
						public void onClick()
						{
							state.setObject(state.getObject().withSelected(getModelObject()));
						}
					});
				}
			};
			add(rows);
			add(new Link<Void>("next")
			{
				@Override
				public void onClick()
				{
					rows.setCurrentPage(rows.getCurrentPage() + 1);
				}
			});
		}

		@Override
		public IResourceStream getMarkupResourceStream(MarkupContainer container,
			Class<?> containerClass)
		{
			return new StringResourceStream("""
				<html><body>
				<h1 wicket:id="title"></h1><span wicket:id="count"></span>
				<a wicket:id="more">more</a><a wicket:id="toggle">toggle</a>
				<div wicket:id="feedback"></div>
				<form wicket:id="form"><input wicket:id="name"/><input wicket:id="age"/></form>
				<p wicket:id="details">the details</p>
				<div wicket:id="rows"><b wicket:id="value"></b><a wicket:id="select">select</a></div>
				<a wicket:id="next">next</a>
				</body></html>""");
		}
	}

	private static class Rows implements IDataProvider<Integer>
	{
		@Override
		public Iterator<Integer> iterator(long first, long count)
		{
			return IntStream.range((int)first, (int)(first + count)).iterator();
		}

		@Override
		public long size()
		{
			return 9;
		}

		@Override
		public IModel<Integer> model(Integer row)
		{
			return Model.of(row);
		}
	}
}
