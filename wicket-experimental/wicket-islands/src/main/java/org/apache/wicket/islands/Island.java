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
package org.apache.wicket.islands;

import java.io.Serializable;

import org.apache.wicket.IGenericComponent;
import org.apache.wicket.markup.ComponentTag;
import org.apache.wicket.markup.MarkupStream;
import org.apache.wicket.markup.head.IHeaderResponse;
import org.apache.wicket.markup.html.WebComponent;
import org.apache.wicket.model.IModel;
import org.apache.wicket.util.lang.Args;

/**
 * A component whose body is rendered in the browser by a JavaScript framework component, its
 * client-side peer.
 * <p>
 * The island renders an empty host element that names its type. The client-side runtime mounts
 * the framework component registered for that type into it, and hands it the island's props: the
 * object of the island's model, converted to JSON. Calls registered with {@code onCall} can be
 * invoked by the peer; they run on the server in the context of this component, under the page
 * lock, and travel as Wicket Ajax requests, so a handler can update other components through
 * {@link IslandCall#getTarget()}.
 * <p>
 * <strong>The props are written into the page, where the user can read them.</strong> The model
 * should hold an explicit projection made for the client, never a domain object with fields the
 * user must not see. The JSON is escaped for the <code>&lt;script&gt;</code> element it is
 * written into.
 * <p>
 * <strong>Call payloads come from the browser and are untrusted.</strong> A request type should
 * contain only what the interaction may change; the handler validates it and applies it to the
 * server-side state.
 * <p>
 * The body of the island's tag in the markup is a placeholder, such as a skeleton of what the
 * peer will show: it is written into the element the peer is mounted into, and replaced when the
 * peer is mounted, or cleared when it fails to mount. It is part of the page's markup and is
 * written as is, without escaping. It must be plain HTML: an island has no children, so a
 * {@code wicket:id}, a {@code wicket:} tag or any other tag Wicket processes, such as one with a
 * relative URL Wicket would rewrite, fails at render.
 * <p>
 * <strong>The island's module is trusted like the page's markup.</strong> It runs with the page's
 * privileges: it can invoke any listener on the page as the user and read the handles of every
 * island. That trust extends to every npm package the application's build bundles, so its
 * dependency tree deserves the same scrutiny as its Java dependencies.
 * <p>
 * When Wicket re-renders an island, e.g. because an ancestor was added to an Ajax request target,
 * the mounted peer is moved into the new host element and receives the new props, keeping its
 * client-side state. Moving it out of the document and back drops the focus inside it, pauses
 * audio and video, reloads iframes and may reset the scroll position of elements inside it. An
 * island is recognized by its key, which every new instance of the component gets anew: islands
 * in a repeater that recreates its items on every render, as {@code DataView} does by default, are
 * remounted and lose their client-side state, and issue a new handle for each page-less call with
 * a context. An item reuse strategy such as {@code ReuseIfModelsEqualStrategy} keeps them.
 * <p>
 * The client-side state is not part of the page's versions: after the back button, the peer
 * starts from the props of the version shown, and its calls reach that version, as the calls of
 * any Ajax behavior do. An island inside a Wicket form takes part in the form like any markup: a
 * named input its peer renders is submitted with the form and can collide with the name of a
 * Wicket input, Enter in one of its text inputs submits the form, and a button without
 * <code>type="button"</code> is a submit button.
 *
 * @param <P>
 *            the type of the props
 * @since 12.0.0
 */
public class Island<P> extends WebComponent implements IGenericComponent<P, Island<P>>
{
	private static final long serialVersionUID = 1L;

	/**
	 * The attribute holding the island type.
	 */
	public static final String ATTR_TYPE = "data-wicket-island";

	/**
	 * The attribute holding the island key, which identifies the island across re-renders.
	 */
	public static final String ATTR_KEY = "data-wicket-island-key";

	/**
	 * The attribute marking the script element holding the island's state.
	 */
	public static final String ATTR_STATE = "data-wicket-island-state";

	/**
	 * The attribute marking the element the client-side peer is mounted into.
	 */
	public static final String ATTR_ROOT = "data-wicket-island-root";

	/**
	 * The attribute holding the version of the protocol the island was rendered for.
	 */
	public static final String ATTR_PROTOCOL = "data-wicket-island-protocol";

	/**
	 * The attribute holding the URL of a module of the build the island's module comes from, for
	 * a build that registers all its island types at once.
	 */
	public static final String ATTR_BUILD = "data-wicket-island-build";

	/**
	 * The attribute marking an island that brought the global style sheets of its build.
	 */
	public static final String ATTR_GLOBAL_STYLES = "data-wicket-island-global-styles";

	/**
	 * The version of the protocol between this module and the client-side runtime: the markup of
	 * the host, the island state, the calls and their answers. The islands of separately built
	 * bundles share one runtime on a page, so it also covers the contract between the runtime and
	 * the island modules of the framework adapters, {@code IslandContext} and
	 * {@code IslandModule}. It changes with every change to any of these, additions included,
	 * since a module built against a newer contract may rely on what an older runtime does not
	 * offer. The runtime mounts an island only when it was built for the same version, so a
	 * module built against another version of the runtime, for example one in an outdated
	 * {@linkplain IslandSettings#addLibrary(String, String) library}, is refused rather than run
	 * against a server or a runtime it does not understand.
	 */
	public static final int PROTOCOL = 1;

	private final IslandSupport island;

	/**
	 * Creates an island without props. Its peer gets {@code null} as props.
	 *
	 * @param id
	 *            the component id
	 * @param type
	 *            the island type, naming the client-side module; letters, digits, '-' and '_'
	 */
	public Island(String id, String type)
	{
		this(id, type, null);
	}

	/**
	 * @param id
	 *            the component id
	 * @param type
	 *            the island type, naming the client-side module; letters, digits, '-' and '_'
	 * @param props
	 *            the model of the props, {@code null} for none
	 */
	public Island(String id, String type, IModel<P> props)
	{
		super(id, props);
		island = new IslandSupport(type);
		setOutputMarkupId(true);
		add(island.getBehavior());
	}

	/**
	 * @return the island type
	 */
	public final String getType()
	{
		return island.getType();
	}

	/**
	 * @return the key identifying this island instance across re-renders
	 */
	public final String getKey()
	{
		return island.getKey();
	}

	final IslandSupport getIslandSupport()
	{
		return island;
	}

	/**
	 * Registers a call that returns a result.
	 * <p>
	 * The JSON payload the client sends is converted into the request type, and the result is
	 * written as JSON. Either can be a record or a single value: a call registered with
	 * {@code Long.class} takes the payload of {@code call(name, 42)}, and a {@code String} result
	 * arrives as a string.
	 *
	 * @param <Q>
	 *            the request type
	 * @param <R>
	 *            the result type
	 * @param name
	 *            the name the client calls
	 * @param requestType
	 *            the type the payload is converted into, {@link Void} for a call without payload
	 * @param resultType
	 *            the result type, {@link Void} for a call that answers without a value
	 * @param handler
	 *            the handler
	 * @return {@code this}
	 */
	public final <Q, R> Island<P> onCall(String name, Class<Q> requestType, Class<R> resultType,
		IslandCallHandler<Q, R> handler)
	{
		island.addEndpoint(name, requestType, resultType, handler);
		return this;
	}

	/**
	 * Registers a call that returns no result. The payload is converted into the request type as
	 * for {@link #onCall(String, Class, Class, IslandCallHandler)}.
	 *
	 * @param <Q>
	 *            the request type
	 * @param name
	 *            the name the client calls
	 * @param requestType
	 *            the type the payload is converted into, {@link Void} for a call without payload
	 * @param handler
	 *            the handler
	 * @return {@code this}
	 */
	public final <Q> Island<P> onCall(String name, Class<Q> requestType,
		IslandCallConsumer<Q> handler)
	{
		island.addEndpoint(name, requestType, Void.class, IslandSupport.withoutResult(handler));
		return this;
	}

	/**
	 * Makes a page-less endpoint callable by the client-side peer under the endpoint's id.
	 *
	 * @param endpointId
	 *            the id the endpoint is registered under in {@link PagelessEndpoints}
	 * @return {@code this}
	 */
	public final Island<P> usePageless(String endpointId)
	{
		return usePageless(endpointId, endpointId);
	}

	/**
	 * Makes a page-less endpoint callable by the client-side peer under the given name. The peer
	 * calls it like any other call; it runs outside the page lock and cannot update components.
	 *
	 * @param name
	 *            the name the client calls
	 * @param endpointId
	 *            the id the endpoint is registered under in {@link PagelessEndpoints}
	 * @return {@code this}
	 */
	public final Island<P> usePageless(String name, String endpointId)
	{
		island.addPageless(name, endpointId, null);
		return this;
	}

	/**
	 * Makes a page-less endpoint callable by the client-side peer under the given name, with a
	 * handle for the given context. The context is read when the island renders and kept on the
	 * server, in the {@link IslandSettings#getHandleStore() handle store}; the client only holds the
	 * handle and sends it with each call, and the endpoint reads the context with
	 * {@link PagelessCall#getHandle(Class)}. Use it for context the client must not choose, such as
	 * the record the page shows. The handle is reissued when the context changes.
	 * <p>
	 * The store keeps the object the model returns, not the model. The default
	 * {@link SessionHandleStore} puts it in the session, where it stays, with up to
	 * {@value SessionHandleStore#DEFAULT_CAPACITY} others, until newer handles push it out or the
	 * session ends, and it is replicated with the session in a cluster. Pass an identifier, such as
	 * the id of the record, not the record itself.
	 * <p>
	 * <strong>A handle is not an authorization mechanism.</strong> The endpoint still checks that
	 * the session may access the context.
	 *
	 * @param name
	 *            the name the client calls
	 * @param endpointId
	 *            the id the endpoint is registered under in {@link PagelessEndpoints}
	 * @param context
	 *            the context of the calls; small, serializable and with a meaningful
	 *            {@code equals}
	 * @return {@code this}
	 */
	public final Island<P> usePageless(String name, String endpointId,
		IModel<? extends Serializable> context)
	{
		island.addPageless(name, endpointId, Args.notNull(context, "context"));
		return this;
	}

	/**
	 * Sets whether this island brings the global style sheets of its build, such as the theme and
	 * the reset of an Angular application's <code>styles</code>, which a whole screen wants and an
	 * island embedded in a Wicket page, such as a form field, does not. Islands want them by
	 * default. A build of Vite has none.
	 * <p>
	 * <strong>Global style sheets are global.</strong> They are rendered when at least one island
	 * on the page wants them, and then style the whole page, every other island included, until
	 * the page is left. Turning them off for an island has no effect on a page where another
	 * island brings them.
	 * <p>
	 * They are rendered before the island's own module. On a full render, with Wicket's default
	 * header order, they come before the page's own style sheets, which then win at equal
	 * specificity. When they first arrive with an Ajax response, they come after the page's
	 * style sheets and win. A
	 * {@link org.apache.wicket.markup.head.PriorityFirstComparator PriorityFirstComparator} that
	 * renders the page's items first, set with
	 * {@code getResourceSettings().setHeaderItemComparator(new PriorityFirstComparator(true))},
	 * makes them win in both cases; the builder option {@code globalCss: 'layered'} makes them
	 * lose in both.
	 *
	 * @param globalStyles
	 *            whether this island brings the global style sheets of its build
	 * @return {@code this}
	 */
	public final Island<P> setGlobalStyles(boolean globalStyles)
	{
		island.setGlobalStyles(globalStyles);
		return this;
	}

	/**
	 * @return whether this island brings the global style sheets of its build
	 * @see #setGlobalStyles(boolean)
	 */
	public final boolean isGlobalStyles()
	{
		return island.isGlobalStyles();
	}

	/**
	 * Lets island calls reach a page Wicket recreated after the original expired. The recreated
	 * island has a new key, so the call is answered as expired instead of being handled. Other
	 * behaviors on the island are only called on such a page when they would be on any component,
	 * see {@link org.apache.wicket.Component#canCallListenerAfterExpiry()}.
	 */
	@Override
	public boolean canCallListenerAfterExpiry()
	{
		return island.getBehavior().isRequested() || super.canCallListenerAfterExpiry();
	}

	@Override
	protected void onComponentTag(ComponentTag tag)
	{
		super.onComponentTag(tag);

		island.onComponentTag(tag);
	}

	@Override
	public void onComponentTagBody(MarkupStream markupStream, ComponentTag openTag)
	{
		replaceComponentTagBody(markupStream, openTag, island.renderState(getModelObject(), null,
			IslandSupport.readPlaceholder(markupStream, openTag)));
	}

	@Override
	public void renderHead(IHeaderResponse response)
	{
		super.renderHead(response);

		island.renderHead(this, response);
	}

	@Override
	protected void onDetach()
	{
		island.detach();
		super.onDetach();
	}
}
