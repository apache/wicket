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

import org.apache.wicket.markup.head.CssHeaderItem;
import org.apache.wicket.markup.head.IHeaderResponse;
import org.apache.wicket.markup.head.JavaScriptHeaderItem;
import org.apache.wicket.markup.html.WebMarkupContainer;
import org.apache.wicket.request.resource.JavaScriptResourceReference;

/**
 * A component with a style and two scripts in the head: an inline one that sets
 * {@code window.inlineRan}, and an external one that sets {@code window.externalRan}.
 */
class ScriptedContent extends WebMarkupContainer
{
	private static final long serialVersionUID = 1L;

	static final JavaScriptResourceReference EXTERNAL = new JavaScriptResourceReference(
		ScriptedContent.class, "external.js");

	ScriptedContent(String id)
	{
		super(id);
	}

	@Override
	public void renderHead(IHeaderResponse response)
	{
		super.renderHead(response);
		response.render(JavaScriptHeaderItem.forScript("window.inlineRan = true;", "inline"));
		response.render(JavaScriptHeaderItem.forReference(EXTERNAL));
		response.render(CssHeaderItem.forCSS("body { color: rgb(1, 2, 3); }", "style"));
	}
}
