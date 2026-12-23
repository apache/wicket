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

import java.io.Serializable;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

import org.apache.wicket.Component;
import org.apache.wicket.feedback.FeedbackDelay;
import org.apache.wicket.markup.html.WebPage;
import org.apache.wicket.model.IModel;
import org.apache.wicket.request.cycle.RequestCycle;
import org.apache.wicket.request.mapper.parameter.PageParameters;
import org.apache.wicket.util.lang.Args;
import org.apache.wicket.util.visit.IVisit;
import org.danekja.java.util.function.serializable.SerializableBiFunction;
import org.danekja.java.util.function.serializable.SerializableFunction;

/**
 * A page that is stored as its state, a small immutable value such as a record, and not as its
 * components: these are built again when the page is read from the page store.
 *
 * <pre>
 * {@code
 * public class CustomersPage extends StatePage<CustomersPage.State>
 * {
 * 	record State(String filter, boolean details) implements Serializable
 * 	{
 * 		State withFilter(String filter)
 * 		{
 * 			return new State(filter, details);
 * 		}
 * 	}
 *
 * 	@Override
 * 	protected State newState()
 * 	{
 * 		return new State(null, false);
 * 	}
 *
 * 	@Override
 * 	protected void build(IModel<State> state)
 * 	{
 * 		add(new TextField<>("filter", bind(State::filter, State::withFilter)));
 * 	}
 * }
 * }
 * </pre>
 *
 * The components have to come out the same each time they are built, or the links of the rendered
 * page don't find them. So whatever changes during the life of the page belongs in the state:
 * <ul>
 * <li>{@link #build(IModel)} doesn't look at the value of the state, only components do, for example
 * in <code>onConfigure()</code>;</li>
 * <li>a component that is replaced, added, hidden or given another model in a listener is as it was
 * built once the page is restored;</li>
 * <li>so are the fields of the page and of its components.</li>
 * </ul>
 * Kept in addition to the state are generated markup ids, the ids of the items of repeaters, input
 * that wasn't converted yet, feedback messages that weren't rendered yet and the current page of
 * pageable components.
 * <p>
 * The page has to be bookmarkable: it is created with its constructor without arguments or with
 * {@link PageParameters}.
 *
 * @param <S>
 *            the type of the state
 * @since 12.0.0
 */
public abstract class StatePage<S extends Serializable> extends WebPage
{
	private static final long serialVersionUID = 1L;

	private S state;

	private int previousRenderCount;

	private transient Map<String, ComponentMemory> memories;

	private transient Map<String, ComponentMemory> memoriesToRestore;

	/**
	 * Construct.
	 */
	protected StatePage()
	{
	}

	/**
	 * Construct.
	 *
	 * @param parameters
	 *            the parameters of the page, stored along with the state
	 */
	protected StatePage(PageParameters parameters)
	{
		super(parameters);
	}

	/**
	 * Called once for a page that is visited, but not for one that is restored.
	 *
	 * @return the state the page starts with
	 */
	protected abstract S newState();

	/**
	 * Adds the components of the page, each time the page is created or restored.
	 *
	 * @param state
	 *            the state of the page. Its value must not decide which components are added.
	 */
	protected abstract void build(IModel<S> state);

	@Override
	protected void onInitialize()
	{
		super.onInitialize();

		if (state == null)
		{
			state = newState();
		}
		build(new IModel<>()
		{
			private static final long serialVersionUID = 1L;

			@Override
			public S getObject()
			{
				return getState();
			}

			@Override
			public void setObject(S object)
			{
				setState(object);
			}
		});
	}

	/**
	 * @return the current state, <code>null</code> before the page is initialized
	 */
	public final S getState()
	{
		return state;
	}

	/**
	 * Replaces the state, which makes a new version of the page unless the state is equal to the
	 * current one.
	 *
	 * @param state
	 *            the new state
	 */
	public final void setState(S state)
	{
		Args.notNull(state, "state");

		if (!Objects.equals(this.state, state))
		{
			dirty();
			this.state = state;
		}
	}

	/**
	 * Creates a model of a part of the state, for a form component for example.
	 *
	 * @param getter
	 *            reads the part from the state
	 * @param wither
	 *            makes a copy of the state with another value for the part
	 * @param <R>
	 *            the type of the part
	 * @return a model that replaces the state when its object is set
	 */
	protected final <R> IModel<R> bind(SerializableFunction<S, R> getter,
		SerializableBiFunction<S, R, S> wither)
	{
		return new IModel<>()
		{
			private static final long serialVersionUID = 1L;

			@Override
			public R getObject()
			{
				return getter.apply(getState());
			}

			@Override
			public void setObject(R object)
			{
				setState(wither.apply(getState(), object));
			}
		};
	}

	/**
	 * @return the type of the state, by default the one the page class gives as type argument
	 */
	@SuppressWarnings("unchecked")
	protected Class<S> getStateType()
	{
		Class<?> pageClass = getClass();
		while (pageClass.getSuperclass() != StatePage.class)
		{
			pageClass = pageClass.getSuperclass();
		}
		if (pageClass.getGenericSuperclass() instanceof ParameterizedType parameterized)
		{
			Type type = parameterized.getActualTypeArguments()[0];
			if (type instanceof Class<?> stateType)
			{
				return (Class<S>)stateType;
			}
		}
		throw new IllegalStateException(
			"Override getStateType(), the type of the state can't be told from " + getClass());
	}

	@Override
	public int getRenderCount()
	{
		return previousRenderCount + super.getRenderCount();
	}

	@Override
	protected void onDetach()
	{
		// while the models are attached, as a pageable component may count its rows
		memories = collectMemories();

		super.onDetach();
	}

	private Map<String, ComponentMemory> collectMemories()
	{
		Map<String, ComponentMemory> collected = new LinkedHashMap<>();
		collectMemory(this, collected);
		visitChildren(Component.class,
			(Component component, IVisit<Void> visit) -> collectMemory(component, collected));
		return collected;
	}

	private static void collectMemory(Component component, Map<String, ComponentMemory> collected)
	{
		ComponentMemory memory = component.isAuto() ? null : ComponentMemory.of(component);
		if (memory != null)
		{
			collected.put(component.getPageRelativePath(), memory);
		}
	}

	final void restoreMemory(Component component)
	{
		if (memoriesToRestore != null)
		{
			ComponentMemory memory = memoriesToRestore.remove(component.getPageRelativePath());
			if (memory != null)
			{
				memory.restore(component);
			}
		}
	}

	final void restore(int pageId, int renderCount, S state, Map<String, ComponentMemory> memories)
	{
		this.state = state;
		previousRenderCount = renderCount;
		memoriesToRestore = memories;

		boolean frozen = setFreezePageId(true);
		try
		{
			setNumericId(pageId);
			internalInitialize();
			if (renderCount > 0)
			{
				prepareAsRendered();
			}
		}
		finally
		{
			memoriesToRestore = null;
			setFreezePageId(frozen);
		}
		detach();
	}

	/**
	 * Repeaters add their items, and components decide whether they are visible, before they are
	 * rendered. A listener relies on both.
	 */
	private void prepareAsRendered()
	{
		try (FeedbackDelay delay = new FeedbackDelay(RequestCycle.get()))
		{
			beforeRender();
			markRendering(false);
		}
	}

	/**
	 * Lets Java serialization write the state in place of the page.
	 *
	 * @return the replacement
	 */
	protected final Object writeReplace()
	{
		return PageSnapshot.of(this, memories == null ? collectMemories() : memories);
	}
}
