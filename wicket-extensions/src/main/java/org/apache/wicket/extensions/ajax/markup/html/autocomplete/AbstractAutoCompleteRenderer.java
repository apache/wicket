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
package org.apache.wicket.extensions.ajax.markup.html.autocomplete;

import java.util.Map;
import java.util.regex.Pattern;

import org.apache.wicket.request.Response;
import org.apache.wicket.util.lang.Args;
import org.apache.wicket.util.string.Strings;

/**
 * A renderer that abstracts auto-assist specific details and allows subclasses to only render the
 * visual part of the assist instead of having to also render the necessary auto-assist javascript
 * hooks.
 * <p>
 * When a choice is selected the autocompleter dispatches a cancelable, bubbling
 * {@code wicket-autocomplete-select} event on the input field. Its {@code detail.item} is the
 * element of the selected choice and its {@code detail.value} the text value that will be copied
 * into the input field. A listener may replace {@code detail.value}, or call
 * {@code preventDefault()} to leave the input field unchanged. An empty {@code detail.value}
 * leaves the input field unchanged as well, like {@code preventDefault()}. Data a listener needs
 * about the choice can be written onto its element with {@link #getChoiceData(Object)}.
 * <p>
 * An Ajax update that re-renders the field replaces its element, and a listener added to the old
 * element is lost. Register the listener from the {@code renderHead()} of the field, which runs
 * again on every re-render, with a header item such as {@code OnDomReadyHeaderItem} so that it
 * carries the nonce of the Content Security Policy:
 *
 * <pre>
 * &#064;Override
 * public void renderHead(IHeaderResponse response)
 * {
 * 	super.renderHead(response);
 * 	response.render(OnDomReadyHeaderItem.forScript(&quot;Wicket.$('&quot; + getMarkupId() +
 * 		&quot;').addEventListener('wicket-autocomplete-select', fillAddress);&quot;));
 * }
 * </pre>
 *
 * with {@code fillAddress} in a JavaScript resource of the application:
 *
 * <pre>
 * function fillAddress(event) {
 * 	const data = event.detail.item.dataset;
 * 	document.getElementById('zipcode').value = data.zipCode;
 * 	document.getElementById('city').value = data.city;
 * }
 * </pre>
 *
 * As the event bubbles, a single listener on {@code document} that checks {@code event.target}
 * works too and is not affected by re-rendering.
 *
 * @param <T>
 * 
 * @since 1.2
 * 
 * @author Igor Vaynberg (ivaynberg)
 */
public abstract class AbstractAutoCompleteRenderer<T> implements IAutoCompleteRenderer<T>
{
	private static final long serialVersionUID = 1L;

	private static final Pattern DATA_NAME = Pattern.compile("[a-z][a-z0-9-]*");

	@Override
	public void render(final T object, final Response response, final String criteria)
	{
		String textValue = getTextValue(object);
		if (textValue == null)
		{
			throw new IllegalStateException(
				"A call to textValue(Object) returned an illegal value: null for object: " +
					object.toString());
		}
		textValue = Strings.escapeMarkup(textValue).toString();

		response.write("<li textvalue=\"" + textValue + "\"");
		final Map<String, ?> data = getChoiceData(object);
		if (data != null)
		{
			for (Map.Entry<String, ?> entry : data.entrySet())
			{
				final String name = entry.getKey();
				Args.isTrue(name != null && DATA_NAME.matcher(name).matches(),
					"Invalid data attribute name '%s': use lowercase letters, digits and dashes",
					name);
				if (entry.getValue() != null)
				{
					response.write(" data-" + name + "=\"" +
						Strings.escapeMarkup(entry.getValue().toString()) + '"');
				}
			}
		}
		response.write(">");
		renderChoice(object, response, criteria);
		response.write("</li>");
	}

	@Override
	public void renderHeader(final Response response)
	{
		response.write("<ul>");
	}

	@Override
	public void renderFooter(final Response response, int count)
	{
		response.write("</ul>");
	}

	/**
	 * Render the visual portion of the assist. Usually the html representing the assist choice
	 * object is written out to the response use {@link Response#write(CharSequence)}
	 * 
	 * <p>
	 * <b>Whatever is written to the response reaches the markup as is, without escaping.</b>
	 * Any part of it that comes from user input or other dynamic content must be escaped
	 * before it is written, with {@link Strings#escapeMarkup(CharSequence)}.
	 * </p>
	 *
	 * @param object
	 *            current assist choice
	 * @param response
	 * @param criteria
	 */
	protected abstract void renderChoice(T object, Response response, String criteria);

	/**
	 * Retrieves the text value that will be set on the textbox if this assist is selected
	 * 
	 * @param object
	 *            assist choice object
	 * @return the text value that will be set on the textbox if this assist is selected
	 */
	protected abstract String getTextValue(T object);

	/**
	 * Returns data to write onto the element of the given choice, for a
	 * {@code wicket-autocomplete-select} listener to read from {@code event.detail.item.dataset}.
	 * <p>
	 * Each entry is written as a {@code data-<name>} attribute. Its value is converted with
	 * {@code toString()} and escaped with {@link Strings#escapeMarkup(CharSequence)}; an entry with
	 * a {@code null} value is skipped. Names must consist of lowercase letters, digits and dashes,
	 * and start with a letter. The browser exposes a dashed name in camelCase in {@code dataset}:
	 * the entry {@code zip-code} is read as {@code dataset.zipCode}.
	 *
	 * @param item
	 *            the autocomplete choice
	 * @return the data of the choice, keyed by attribute name without the {@code data-} prefix,
	 *         or {@code null} for none
	 * @since 10.13.0
	 */
	protected Map<String, ?> getChoiceData(final T item)
	{
		return null;
	}
}
