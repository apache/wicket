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

import java.util.List;
import java.util.Set;

import org.apache.wicket.AttributeModifier;
import org.apache.wicket.Component;
import org.apache.wicket.ajax.AjaxRequestTarget;
import org.apache.wicket.ajax.form.AjaxFormComponentUpdatingBehavior;
import org.apache.wicket.ajax.markup.html.AjaxLink;
import org.apache.wicket.ajax.markup.html.form.AjaxButton;
import org.apache.wicket.ajax.markup.html.form.AjaxCheckBox;
import org.apache.wicket.examples.statepages.OrdersState.Edit;
import org.apache.wicket.extensions.ajax.markup.html.modal.ModalDialog;
import org.apache.wicket.extensions.ajax.markup.html.modal.theme.DefaultTheme;
import org.apache.wicket.extensions.ajax.markup.html.repeater.data.table.AjaxFallbackDefaultDataTable;
import org.apache.wicket.extensions.ajax.markup.html.tabs.AjaxTabbedPanel;
import org.apache.wicket.extensions.markup.html.repeater.data.grid.ICellPopulator;
import org.apache.wicket.extensions.markup.html.repeater.data.table.AbstractColumn;
import org.apache.wicket.extensions.markup.html.repeater.data.table.DataTable;
import org.apache.wicket.extensions.markup.html.repeater.data.table.LambdaColumn;
import org.apache.wicket.extensions.markup.html.tabs.AbstractTab;
import org.apache.wicket.extensions.markup.html.tabs.ITab;
import org.apache.wicket.feedback.FencedFeedbackPanel;
import org.apache.wicket.markup.html.WebMarkupContainer;
import org.apache.wicket.markup.html.basic.Label;
import org.apache.wicket.markup.html.form.ChoiceRenderer;
import org.apache.wicket.markup.html.form.DropDownChoice;
import org.apache.wicket.markup.html.form.Form;
import org.apache.wicket.markup.html.form.TextArea;
import org.apache.wicket.markup.html.form.TextField;
import org.apache.wicket.markup.html.list.ListItem;
import org.apache.wicket.markup.html.list.ListView;
import org.apache.wicket.markup.html.panel.Fragment;
import org.apache.wicket.markup.html.panel.Panel;
import org.apache.wicket.markup.repeater.Item;
import org.apache.wicket.model.IModel;
import org.apache.wicket.model.LoadableDetachableModel;
import org.apache.wicket.model.ResourceModel;
import org.apache.wicket.statepages.StatePages;
import org.apache.wicket.validation.validator.StringValidator;

/**
 * Finds, ships and edits orders. All that changes is in the state it is given, so the panel works
 * in an ordinary page as well as in one that is built again for each request.
 */
class OrdersPanel extends Panel
{
	private static final long serialVersionUID = 1L;

	private static final List<OrderStatus> STATUSES = List.of(OrderStatus.values());

	private final IModel<OrdersState> state;

	private final IModel<Order> opened;

	private final FencedFeedbackPanel feedback;

	private final DataTable<Order, String> table;

	private final Component ship;

	private final Component details;

	private final ModalDialog dialog;

	OrdersPanel(String id, IModel<OrdersState> state)
	{
		super(id, state);

		this.state = state;
		opened = LoadableDetachableModel.of(() -> {
			Integer order = state.getObject().opened();
			return order == null ? null : repository().get(order);
		});

		feedback = new FencedFeedbackPanel("feedback", this);
		feedback.setOutputMarkupId(true);
		add(feedback);

		table = new AjaxFallbackDefaultDataTable<>("table",
			List.of(new CheckColumn(), column("id", Order::id), column("customer", Order::customer),
				column("date", Order::date), new LambdaColumn<>(new ResourceModel("status"),
					Order::status),
				column("total", Order::total), new OpenColumn()),
			new OrdersProvider(state), 10);
		add(table);

		add(newCustomerFilter(), newStatusFilter());

		ship = newShipLink();
		add(ship);

		details = newDetails();
		add(details);

		dialog = newDialog();
		add(dialog);
	}

	private static OrderRepository repository()
	{
		return StatePagesApplication.get().getOrders();
	}

	private static LambdaColumn<Order, String> column(String property,
		org.danekja.java.util.function.serializable.SerializableFunction<Order, ?> getter)
	{
		return new LambdaColumn<>(new ResourceModel(property), property, getter);
	}

	private Component newCustomerFilter()
	{
		return new TextField<>("customerFilter",
			StatePages.bind(state, OrdersState::customer, OrdersState::withCustomer), String.class)
				.add(new FilterBehavior("input"));
	}

	private Component newStatusFilter()
	{
		return new DropDownChoice<>("statusFilter",
			StatePages.bind(state, OrdersState::status, OrdersState::withStatus), STATUSES)
				.setNullValid(true)
				.add(new FilterBehavior("change"));
	}

	private class FilterBehavior extends AjaxFormComponentUpdatingBehavior
	{
		private static final long serialVersionUID = 1L;

		private FilterBehavior(String event)
		{
			super(event);
		}

		@Override
		protected void onUpdate(AjaxRequestTarget target)
		{
			table.setCurrentPage(0);
			target.add(table);
		}
	}

	private Component newShipLink()
	{
		AjaxLink<Void> link = new AjaxLink<>("ship")
		{
			private static final long serialVersionUID = 1L;

			@Override
			protected void onConfigure()
			{
				super.onConfigure();
				setEnabled(!state.getObject().checked().isEmpty());
			}

			@Override
			public void onClick(AjaxRequestTarget target)
			{
				Set<Integer> checked = state.getObject().checked();
				for (int id : checked)
				{
					repository().update(id, OrderStatus.SHIPPED, repository().get(id).note());
				}
				state.setObject(state.getObject().withChecked(Set.of()));
				OrdersPanel.this.info(getString("shipped") + ' ' + checked.size());
				target.add(feedback, table, details, this);
			}
		};
		link.add(new Label("count", state.map(OrdersState::checked).map(Set::size)));
		return link.setOutputMarkupId(true);
	}

	private Component newDetails()
	{
		WebMarkupContainer container = new WebMarkupContainer("details")
		{
			private static final long serialVersionUID = 1L;

			@Override
			protected void onConfigure()
			{
				super.onConfigure();
				setVisible(state.getObject().opened() != null);
			}
		};
		container.add(new Label("id", opened.map(Order::id)));
		container.add(new Label("status", opened.map(Order::status)));
		container.add(new Label("note", opened.map(Order::note)));
		container.add(new AjaxTabbedPanel<ITab>("tabs", List.of(new LinesTab(), new CustomerTab()),
			StatePages.bind(state, OrdersState::tab, OrdersState::withTab)));
		container.add(new AjaxLink<Void>("edit")
		{
			private static final long serialVersionUID = 1L;

			@Override
			public void onClick(AjaxRequestTarget target)
			{
				Order order = opened.getObject();
				state.setObject(state.getObject()
					.withEdit(new Edit(order.id(), order.status(), order.note())));
				target.add(dialog);
			}
		});
		return container.setOutputMarkupPlaceholderTag(true);
	}

	/**
	 * Whether the dialog is open is part of the state, so its content is always there.
	 */
	private ModalDialog newDialog()
	{
		IModel<OrdersState> model = state;
		ModalDialog modal = new ModalDialog("dialog")
		{
			private static final long serialVersionUID = 1L;

			@Override
			protected WebMarkupContainer newOverlay(String overlayId)
			{
				return new WebMarkupContainer(overlayId)
				{
					private static final long serialVersionUID = 1L;

					@Override
					protected void onConfigure()
					{
						super.onConfigure();
						setVisible(model.getObject().edit() != null);
					}
				};
			}

			@Override
			public ModalDialog close(AjaxRequestTarget target)
			{
				model.setObject(model.getObject().withEdit(null));
				return super.close(target);
			}
		};
		modal.add(new DefaultTheme());
		modal.label(() -> getString("edit"));

		Fragment content = new Fragment(ModalDialog.CONTENT_ID, "editor", this);
		modal.setContent(content);

		IModel<Edit> edit = StatePages.bind(state, OrdersState::edit, OrdersState::withEdit);
		Form<Void> form = new Form<>("form");
		content.add(form);
		form.add(new FencedFeedbackPanel("errors", form));
		form.add(new DropDownChoice<>("status",
			StatePages.bind(edit, Edit::status, Edit::withStatus), STATUSES,
			new ChoiceRenderer<>()).setRequired(true));
		form.add(new TextArea<>("note", StatePages.bind(edit, Edit::note, Edit::withNote))
			.add(StringValidator.lengthBetween(5, 40)));
		form.add(new AjaxButton("save")
		{
			private static final long serialVersionUID = 1L;

			@Override
			protected void onSubmit(AjaxRequestTarget target)
			{
				Edit saved = edit.getObject();
				repository().update(saved.order(), saved.status(), saved.note());
				OrdersPanel.this.info(getString("saved") + ' ' + saved.order());
				modal.close(target);
				target.add(feedback, table, details);
			}

			@Override
			protected void onError(AjaxRequestTarget target)
			{
				target.add(form);
			}
		});
		content.add(new AjaxLink<Void>("cancel")
		{
			private static final long serialVersionUID = 1L;

			@Override
			public void onClick(AjaxRequestTarget target)
			{
				form.clearInput();
				modal.close(target);
			}
		});
		return modal;
	}

	@Override
	protected void onDetach()
	{
		opened.detach();
		super.onDetach();
	}

	private class CheckColumn extends AbstractColumn<Order, String>
	{
		private static final long serialVersionUID = 1L;

		private CheckColumn()
		{
			super(new ResourceModel("check"));
		}

		@Override
		public void populateItem(Item<ICellPopulator<Order>> cell, String id, IModel<Order> row)
		{
			int order = row.getObject().id();
			Fragment fragment = new Fragment(id, "check", OrdersPanel.this);
			fragment.add(new AjaxCheckBox("checked",
				StatePages.bind(state, current -> current.checked().contains(order),
					(current, check) -> current.withChecked(order, check)))
			{
				private static final long serialVersionUID = 1L;

				@Override
				protected void onUpdate(AjaxRequestTarget target)
				{
					target.add(ship);
				}
			}.add(AttributeModifier.replace("aria-label", order)));
			cell.add(fragment);
		}
	}

	private class OpenColumn extends AbstractColumn<Order, String>
	{
		private static final long serialVersionUID = 1L;

		private OpenColumn()
		{
			super(new ResourceModel("details"));
		}

		@Override
		public void populateItem(Item<ICellPopulator<Order>> cell, String id, IModel<Order> row)
		{
			int order = row.getObject().id();
			Fragment fragment = new Fragment(id, "open", OrdersPanel.this);
			fragment.add(new AjaxLink<Void>("link")
			{
				private static final long serialVersionUID = 1L;

				@Override
				public void onClick(AjaxRequestTarget target)
				{
					opened.detach();
					state.setObject(state.getObject().withOpened(order));
					target.add(details);
				}
			}.add(AttributeModifier.append("aria-label", () -> getString("open") + ' ' + order)));
			cell.add(fragment);
		}
	}

	private class LinesTab extends AbstractTab
	{
		private static final long serialVersionUID = 1L;

		private LinesTab()
		{
			super(new ResourceModel("lines"));
		}

		@Override
		public WebMarkupContainer getPanel(String panelId)
		{
			Fragment fragment = new Fragment(panelId, "linesTab", OrdersPanel.this);
			fragment.add(new ListView<>("lines", opened.map(Order::lines))
			{
				private static final long serialVersionUID = 1L;

				@Override
				protected void populateItem(ListItem<Order.Line> item)
				{
					item.add(new Label("article", item.getModel().map(Order.Line::article)));
					item.add(new Label("quantity", item.getModel().map(Order.Line::quantity)));
					item.add(new Label("price", item.getModel().map(Order.Line::price)));
				}
			});
			return fragment;
		}
	}

	private class CustomerTab extends AbstractTab
	{
		private static final long serialVersionUID = 1L;

		private CustomerTab()
		{
			super(new ResourceModel("customer"));
		}

		@Override
		public WebMarkupContainer getPanel(String panelId)
		{
			Fragment fragment = new Fragment(panelId, "customerTab", OrdersPanel.this);
			fragment.add(new Label("customer", opened.map(Order::customer)));
			fragment.add(new Label("city", opened.map(Order::city)));
			return fragment;
		}
	}
}
