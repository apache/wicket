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

import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.apache.wicket.Component;
import org.apache.wicket.core.request.handler.ListenerRequestHandler;
import org.apache.wicket.core.request.handler.RenderPageRequestHandler;
import org.apache.wicket.feedback.FeedbackDelay;
import org.apache.wicket.markup.html.WebPage;
import org.apache.wicket.markup.html.form.Form;
import org.apache.wicket.markup.repeater.AbstractRepeater;
import org.apache.wicket.markup.repeater.RepeatingView;
import org.apache.wicket.model.IModel;
import org.apache.wicket.request.IRequestHandler;
import org.apache.wicket.request.cycle.RequestCycle;
import org.apache.wicket.request.mapper.parameter.PageParameters;
import org.apache.wicket.util.lang.Args;
import org.apache.wicket.util.visit.IVisit;
import org.danekja.java.util.function.serializable.SerializableBiFunction;
import org.danekja.java.util.function.serializable.SerializableFunction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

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
 * In development mode the page is restored at the end of each request as a check, and a warning tells
 * which components differ, see {@link #onRestoreDiffers(List)}.
 * <p>
 * Kept in addition to the state are generated markup ids, the ids of the items of repeaters, input
 * that wasn't converted yet, feedback messages that weren't rendered yet and the current page of
 * pageable components.
 * <p>
 * Components that are only added for a render, as the items of a repeater, are added before a
 * listener is called only if it belongs to one of them, or for a repeater in a form. Any other
 * listener finds the repeaters of a restored page empty.
 * <p>
 * The page has to be bookmarkable: it is created with its constructor without arguments or with
 * {@link PageParameters}.
 *
 * @param <S>
 *            the type of the state, which has to be serializable unless another
 *            {@link IStateCodec} than the default one is used
 * @since 12.0.0
 */
public abstract class StatePage<S> extends WebPage
{
	private static final long serialVersionUID = 1L;

	private static final Logger LOG = LoggerFactory.getLogger(StatePage.class);

	private S state;

	private int previousRenderCount;

	private transient Map<String, ComponentMemory> memories;

	private transient Map<String, ComponentMemory> memoriesToRestore;

	/** a page is detached by each handler of a request, but only the first time counts */
	private transient RequestCycle detachedIn;

	private transient boolean fullyRendered;

	private transient boolean partlyPrepared;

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
		build(stateModel());
	}

	private IModel<S> stateModel()
	{
		return new IModel<>()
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
		};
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
	 * @see StatePages#bind(IModel, SerializableFunction, SerializableBiFunction)
	 */
	protected final <R> IModel<R> bind(SerializableFunction<S, R> getter,
		SerializableBiFunction<S, R, S> wither)
	{
		return StatePages.bind(stateModel(), getter, wither);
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
	protected void onBeforeRender()
	{
		detachedIn = null;
		super.onBeforeRender();
	}

	@Override
	protected void onAfterRender()
	{
		super.onAfterRender();
		fullyRendered = true;
	}

	@Override
	protected void onDetach()
	{
		RequestCycle requestCycle = RequestCycle.get();
		if (memoriesToRestore == null && (requestCycle == null || detachedIn != requestCycle))
		{
			detachedIn = requestCycle;
			// while the models are attached, as a pageable component may count its rows
			memories = collectMemories();

			if (requestCycle != null && getRenderCount() > 0 &&
				getApplication().usesDevelopmentConfig() && !isPageStateless())
			{
				checkRestore();
			}
			fullyRendered = false;
		}

		super.onDetach();
	}

	private void checkRestore()
	{
		try
		{
			StatePage<?> restored = PageSnapshot.of(this, memories).restore(true);
			if (restored == null)
			{
				LOG.warn("The state of {} is gone right after it was encoded", getClass().getName());
				return;
			}
			List<String> differences = RestoreCheck.differences(this, restored, fullyRendered);
			restored.detachedIn = RequestCycle.get();
			restored.detach();
			if (!differences.isEmpty())
			{
				onRestoreDiffers(differences);
			}
		}
		catch (RuntimeException e)
		{
			LOG.warn("{} can't be restored from its state", getClass().getName(), e);
		}
		finally
		{
			// the copy was added to the page manager under the same id, the last one wins
			getSession().getPageManager().touchPage(this);
		}
	}

	/**
	 * Called in development mode at the end of a request when a page restored from the state would
	 * not have the same components, or would show others. Logs a warning by default.
	 * <p>
	 * Not every difference is found: the items of repeaters, the models of the components and the
	 * fields of the page are not compared, and what is visible only after the whole page was
	 * rendered.
	 *
	 * @param differences
	 *            a description of each difference, starting with the path of the component
	 */
	protected void onRestoreDiffers(List<String> differences)
	{
		LOG.warn("{} will differ when it is restored, as its state doesn't tell all of it: {}",
			getClass().getName(), String.join("; ", differences));
	}

	private Map<String, ComponentMemory> collectMemories()
	{
		Map<String, ComponentMemory> collected = new LinkedHashMap<>();
		collectMemory(this, collected);
		visitChildren(Component.class,
			(Component component, IVisit<Void> visit) -> collectMemory(component, collected));
		if (memories != null)
		{
			memories.forEach((path, memory) -> {
				Component component = get(path);
				if (component == null ? isStillShown(path) : isWithoutItems(component))
				{
					collected.merge(path, memory, ComponentMemory::withItemsOf);
				}
			});
		}
		return collected;
	}

	/**
	 * @return whether the browser still shows a component that wasn't needed since the page was
	 *         restored
	 */
	private boolean isStillShown(String path)
	{
		return partlyPrepared && !closestTo(path).hasBeenRendered();
	}

	private static boolean isWithoutItems(Component component)
	{
		return component instanceof AbstractRepeater repeater && repeater.size() == 0;
	}

	/**
	 * @return the component with the longest path that the given one starts with
	 */
	private Component closestTo(String path)
	{
		Component closest = get(path);
		for (int end = path.lastIndexOf(':'); closest == null && end > 0; end = path
			.lastIndexOf(':', end - 1))
		{
			closest = get(path.substring(0, end));
		}
		return closest == null ? this : closest;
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
			ComponentMemory memory = memoriesToRestore.get(component.getPageRelativePath());
			if (memory != null)
			{
				memory.restore(component);
			}
		}
	}

	final void restore(int pageId, int renderCount, S state, Map<String, ComponentMemory> memories,
		boolean complete)
	{
		this.state = state;
		previousRenderCount = renderCount;
		memoriesToRestore = memories;
		this.memories = memories;

		boolean frozen = setFreezePageId(true);
		try
		{
			setNumericId(pageId);
			internalInitialize();
		}
		finally
		{
			setFreezePageId(frozen);
		}

		if (complete)
		{
			prepareAsRendered(null, true);
		}
		else if (renderCount == 0)
		{
			detach();
			memoriesToRestore = null;
		}
		else
		{
			PendingPages.prepareOnceResolved(this);
		}
	}

	/**
	 * A listener relies on the components being configured, and on those that are only added for a
	 * render if it belongs to one of them. Adding them may cost queries, so only the parts of the
	 * page that are needed are prepared.
	 *
	 * @param handler
	 *            what the page was restored for
	 * @param complete
	 *            whether the page is needed as it would be rendered
	 */
	final void prepareAsRendered(IRequestHandler handler, boolean complete)
	{
		boolean frozen = setFreezePageId(true);
		try
		{
			partlyPrepared = !complete && prepareParts(handler);
			if (!partlyPrepared)
			{
				prepare(this, complete);
			}

			if (!complete)
			{
				// what a listener changes must not be hidden by models that are loaded already
				detach();
			}
		}
		finally
		{
			memoriesToRestore = null;
			setFreezePageId(frozen);
		}
	}

	private static void prepare(Component component, boolean withFeedback)
	{
		try (FeedbackDelay delay = new FeedbackDelay(RequestCycle.get()))
		{
			component.beforeRender();
			if (withFeedback)
			{
				delay.beforeRender();
			}
			component.markRendering(false);
		}
	}

	/**
	 * @return <code>false</code> if the whole page has to be prepared instead
	 */
	private boolean prepareParts(IRequestHandler handler)
	{
		ListenerRequestHandler listener = handler instanceof ListenerRequestHandler candidate &&
			candidate.getPage() == this ? candidate : null;
		if (listener == null && !(handler instanceof RenderPageRequestHandler))
		{
			return false;
		}

		if (listener != null)
		{
			// it may ask any component whether it is visible or enabled
			configureAll();
		}

		for (String path : memories.keySet())
		{
			if (!isInRepeater(closestTo(path)) && !prepareFor(path))
			{
				return false;
			}
		}
		if (listener != null && !prepareFor(listener.getComponentPath()))
		{
			return false;
		}
		prepareRepeatersInForms(listener != null);

		visitChildren(RepeatingView.class, (RepeatingView repeater, IVisit<Void> visit) -> {
			ComponentMemory memory = memories.get(repeater.getPageRelativePath());
			if (memory != null)
			{
				memory.skipItemIds(repeater);
			}
		});
		resetConfigured();
		return true;
	}

	/**
	 * Prepares the part of the page that adds a component which is missing.
	 *
	 * @return <code>false</code> if it is not known which part that is
	 */
	private boolean prepareFor(String path)
	{
		Component closest = closestTo(path);
		// a placeholder may be there for the component that its parent adds
		for (Component part : new Component[] { closest, closest.getParent() })
		{
			if (get(path) != null)
			{
				return true;
			}
			if (part == null || part == this)
			{
				return false;
			}
			if (!isConfiguredVisible(part))
			{
				return true;
			}
			prepare(part, false);
			if (part instanceof AbstractRepeater)
			{
				return true;
			}
		}
		return get(path) != null;
	}

	private static boolean isConfiguredVisible(Component component)
	{
		if (component.getParent() != null && !isConfiguredVisible(component.getParent()))
		{
			return false;
		}
		component.configure();
		return component.determineVisibility();
	}

	private static boolean isInRepeater(Component component)
	{
		return component instanceof AbstractRepeater ||
			component.findParent(AbstractRepeater.class) != null;
	}

	/**
	 * The fields in such a repeater are part of what is submitted, and may have input that has to be
	 * rendered again.
	 */
	private void prepareRepeatersInForms(boolean submit)
	{
		List<AbstractRepeater> repeaters = new ArrayList<>();
		visitChildren(AbstractRepeater.class,
			(AbstractRepeater repeater, IVisit<Void> visit) -> {
				if (repeater.size() == 0 && repeater.findParent(Form.class) != null &&
					(submit || hasInput(repeater.getPageRelativePath() + ':')) &&
					isConfiguredVisible(repeater))
				{
					repeaters.add(repeater);
					visit.dontGoDeeper();
				}
			});
		repeaters.forEach(repeater -> prepare(repeater, false));
	}

	private boolean hasInput(String prefix)
	{
		return memories.entrySet()
			.stream()
			.anyMatch(memory -> memory.getKey().startsWith(prefix) && memory.getValue().hasInput());
	}

	private void configureAll()
	{
		configure();
		visitChildren(Component.class, (Component component, IVisit<Void> visit) -> {
			component.configure();
			if (!component.determineVisibility())
			{
				visit.dontGoDeeper();
			}
		});

		resetConfigured();
	}

	private void resetConfigured()
	{
		internalResetConfigured();
		visitChildren(Component.class,
			(Component component, IVisit<Void> visit) -> component.internalResetConfigured());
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
