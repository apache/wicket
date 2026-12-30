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

import java.util.Iterator;
import java.util.List;

import org.apache.wicket.ajax.AjaxRequestTarget;
import org.apache.wicket.extensions.ajax.markup.html.AjaxLazyLoadPanel;
import org.apache.wicket.extensions.ajax.markup.html.autocomplete.AutoCompleteTextField;
import org.apache.wicket.extensions.ajax.markup.html.modal.ModalDialog;
import org.apache.wicket.markup.html.basic.Label;
import org.apache.wicket.markup.html.panel.Fragment;
import org.apache.wicket.markup.html.panel.Panel;
import org.apache.wicket.model.Model;

/**
 * Components of wicket-extensions that need their JavaScript to work: a panel that is loaded
 * lazily, a text field with autocompletion, and a dialog that closes on escape.
 */
class ComponentsPanel extends Panel
{
	private static final long serialVersionUID = 1L;

	private final ModalDialog dialog = new ModalDialog("dialog");

	ComponentsPanel(String id)
	{
		super(id);

		add(new AjaxLazyLoadPanel<Label>("lazy")
		{
			private static final long serialVersionUID = 1L;

			@Override
			public Label getLazyLoadComponent(String markupId)
			{
				return new Label(markupId, "loaded lazily");
			}
		});
		add(new AutoCompleteTextField<>("autocomplete", Model.of(""))
		{
			private static final long serialVersionUID = 1L;

			@Override
			protected Iterator<String> getChoices(String input)
			{
				return List.of(input + " completed").iterator();
			}
		});
		add(dialog);
	}

	void openDialog(AjaxRequestTarget target)
	{
		dialog.open(new Fragment(ModalDialog.CONTENT_ID, "dialogContent", this), target);
	}
}
