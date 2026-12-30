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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.Serializable;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.apache.wicket.MarkupContainer;
import org.apache.wicket.WicketRuntimeException;
import org.apache.wicket.markup.IMarkupResourceStreamProvider;
import org.apache.wicket.markup.html.basic.Label;
import org.apache.wicket.markup.html.link.Link;
import org.apache.wicket.model.IModel;
import org.apache.wicket.util.resource.IResourceStream;
import org.apache.wicket.util.resource.StringResourceStream;
import org.junit.jupiter.api.Test;

/**
 * Tests {@link StatePage} with a codec that keeps the states outside of the page store.
 */
class StatePageExternalStateTest extends StatePageTest
{
	private final Map<String, Object> states = new HashMap<>();

	@Override
	IStateCodec newCodec()
	{
		return new IStateCodec()
		{
			@Override
			public <S> byte[] encode(S state, Class<S> type)
			{
				String key = UUID.randomUUID().toString();
				states.put(key, state);
				return key.getBytes(StandardCharsets.UTF_8);
			}

			@Override
			public <S> S decode(byte[] data, Class<S> type)
			{
				return type.cast(states.get(new String(data, StandardCharsets.UTF_8)));
			}
		};
	}

	@Test
	void stateThatIsNotSerializable()
	{
		assertFalse(Serializable.class.isAssignableFrom(Counter.class));

		tester.startPage(CounterPage.class);
		tester.clickLink("more");
		int first = tester.getLastRenderedPage().getPageId();
		tester.clickLink("more");
		tester.assertLabel("count", "2");
		assertNotEquals(first, tester.getLastRenderedPage().getPageId());

		visit(first);

		tester.assertLabel("count", "1");
	}

	@Test
	void pageIsExpiredWhenItsStateIsGone()
	{
		tester.startPage(CounterPage.class);
		tester.clickLink("more");
		int pageId = tester.getLastRenderedPage().getPageId();
		visit(pageId);
		tester.assertLabel("count", "1");

		states.clear();
		visit(pageId);

		tester.assertRenderedPage(CounterPage.class);
		tester.assertLabel("count", "0");
		assertNotEquals(pageId, tester.getLastRenderedPage().getPageId());
	}

	@Test
	void defaultCodecNeedsASerializableState()
	{
		WicketRuntimeException e = assertThrows(WicketRuntimeException.class,
			() -> new JavaStateCodec().encode(new Counter(1), Counter.class));
		assertTrue(e.getMessage().contains("not serializable"), e.getMessage());
	}

	private void visit(int pageId)
	{
		tester.executeUrl("wicket/bookmarkable/" + CounterPage.class.getName() + "?" + pageId);
	}

	record Counter(int count)
	{
	}

	public static class CounterPage extends StatePage<Counter>
		implements
			IMarkupResourceStreamProvider
	{
		private static final long serialVersionUID = 1L;

		@Override
		protected Counter newState()
		{
			return new Counter(0);
		}

		@Override
		protected void build(IModel<Counter> state)
		{
			add(new Label("count", state.map(Counter::count)));
			add(new Link<Void>("more")
			{
				private static final long serialVersionUID = 1L;

				@Override
				public void onClick()
				{
					state.setObject(new Counter(state.getObject().count() + 1));
				}
			});
		}

		@Override
		public IResourceStream getMarkupResourceStream(MarkupContainer container,
			Class<?> containerClass)
		{
			return new StringResourceStream("""
				<html><body><span wicket:id="count"></span><a wicket:id="more">more</a></body></html>""");
		}
	}
}
