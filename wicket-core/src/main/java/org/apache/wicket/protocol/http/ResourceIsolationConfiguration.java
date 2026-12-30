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
package org.apache.wicket.protocol.http;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

import jakarta.servlet.http.HttpServletResponse;

import org.apache.wicket.protocol.http.ResourceIsolationRequestCycleListener.CsrfAction;
import org.apache.wicket.settings.SecuritySettings;
import org.apache.wicket.util.lang.Args;
import org.apache.wicket.util.string.Strings;

/**
 * Configures the {@link ResourceIsolationRequestCycleListener} that {@link WebApplication}
 * registers to protect the application against <em>Cross-Site Request Forgery</em>. Obtain it from
 * {@link SecuritySettings#getResourceIsolationConfiguration()} and change it in
 * {@link WebApplication#init()}: the listener is created from it once, when the application has
 * been initialized, and changes made later have no effect.
 * <p>
 * By default the listener is enabled, consults only {@link FetchMetadataResourceIsolationPolicy},
 * and aborts a listener invocation with {@code 403 Forbidden} when that policy disallows it or
 * cannot decide, which is the case for a request that carries no {@code Sec-Fetch-Site} header.
 * It also aborts the render of a page that another origin loads without navigating to it, see
 * {@link #setRenderChecked(boolean)}.
 * Every setting that relaxes this - an exempted path, a policy that allows more, an action other
 * than {@link CsrfAction#ABORT} - lets requests from other origins invoke listeners that the
 * default would refuse.
 *
 * @since 12.0.0
 */
public class ResourceIsolationConfiguration
{
	private boolean enabled = true;

	private List<IResourceIsolationPolicy> policies = List
		.of(new FetchMetadataResourceIsolationPolicy());

	private final List<IResourceIsolationPolicy> fallbackPolicies = new ArrayList<>();

	private CsrfAction unknownOutcomeAction = CsrfAction.ABORT;

	private CsrfAction disallowedOutcomeAction = CsrfAction.ABORT;

	private int errorCode = HttpServletResponse.SC_FORBIDDEN;

	private String errorMessage = ResourceIsolationRequestCycleListener.ERROR_MESSAGE;

	private boolean renderChecked = true;

	private final Set<String> exemptedPaths = new LinkedHashSet<>();

	private Function<ResourceIsolationConfiguration, ResourceIsolationRequestCycleListener>
		factory = ResourceIsolationRequestCycleListener::new;

	/**
	 * Sets whether {@link WebApplication} registers the listener. Disabling it removes the
	 * protection against <em>Cross-Site Request Forgery</em> that the listener gives. It does not
	 * allow the application to register a {@link ResourceIsolationRequestCycleListener} itself:
	 * {@link WebApplication} refuses to start when it finds one.
	 *
	 * @param enabled
	 *            {@code false} to register no listener
	 * @return {@code this}, for chaining
	 */
	public ResourceIsolationConfiguration setEnabled(boolean enabled)
	{
		this.enabled = enabled;
		return this;
	}

	/**
	 * @return whether {@link WebApplication} registers the listener, {@code true} by default
	 */
	public boolean isEnabled()
	{
		return enabled;
	}

	/**
	 * Sets the policies the listener consults, replacing the current ones. They are consulted in
	 * order, and the first outcome other than {@code UNKNOWN} decides. The
	 * {@link #addFallbackPolicies(IResourceIsolationPolicy...) fallback policies} are not replaced:
	 * they are consulted after these, when none of these can decide. To configure
	 * the default policy, pass a new instance of it, for example
	 * {@code setPolicies(new FetchMetadataResourceIsolationPolicy().setSameSiteAllowed(true))}.
	 *
	 * @param policies
	 *            the policies, at least one
	 * @return {@code this}, for chaining
	 */
	public ResourceIsolationConfiguration setPolicies(IResourceIsolationPolicy... policies)
	{
		Args.notEmpty(Arrays.asList(Args.notNull(policies, "policies")), "policies");
		this.policies = List.of(policies);
		return this;
	}

	/**
	 * @return the policies the listener consults, in order; only
	 *         {@link FetchMetadataResourceIsolationPolicy} by default
	 */
	public List<IResourceIsolationPolicy> getPolicies()
	{
		return policies;
	}

	/**
	 * Adds policies the listener consults after {@link #getPolicies() the policies}, when none of
	 * those can decide. This is where a library adds a policy for the requests it introduces:
	 * {@link #setPolicies(IResourceIsolationPolicy...)} does not remove it, so an application that
	 * configures its own policies keeps it. {@code wicket-native-websocket} adds one here that
	 * judges a WebSocket handshake by its {@code Origin} when the browser sent no Fetch Metadata
	 * with it.
	 * <p>
	 * A fallback policy is consulted for every request the policies cannot decide, so it has to
	 * answer {@link IResourceIsolationPolicy.ResourceIsolationOutcome#UNKNOWN UNKNOWN} for every
	 * request it is not meant to judge.
	 *
	 * @param policies
	 *            the policies to add, consulted in order after the ones added before
	 * @return {@code this}, for chaining
	 */
	public ResourceIsolationConfiguration addFallbackPolicies(IResourceIsolationPolicy... policies)
	{
		for (IResourceIsolationPolicy policy : Args.notNull(policies, "policies"))
		{
			fallbackPolicies.add(Args.notNull(policy, "policy"));
		}
		return this;
	}

	/**
	 * @return the policies consulted after {@link #getPolicies() the policies}, in order; none by
	 *         default
	 */
	public List<IResourceIsolationPolicy> getFallbackPolicies()
	{
		return Collections.unmodifiableList(fallbackPolicies);
	}

	/**
	 * Sets what the listener does when none of the policies can decide on a listener invocation,
	 * such as for a request that carries no Fetch Metadata. {@link CsrfAction#ALLOW} lets such a
	 * request through, whichever origin it comes from.
	 *
	 * @param action
	 *            the action, {@link CsrfAction#ABORT} by default
	 * @return {@code this}, for chaining
	 */
	public ResourceIsolationConfiguration setUnknownOutcomeAction(CsrfAction action)
	{
		this.unknownOutcomeAction = Args.notNull(action, "action");
		return this;
	}

	/**
	 * @return what the listener does when none of the policies can decide
	 */
	public CsrfAction getUnknownOutcomeAction()
	{
		return unknownOutcomeAction;
	}

	/**
	 * Sets what the listener does when a policy disallows a listener invocation or the render of a
	 * page. {@link CsrfAction#ALLOW} only logs such a request and lets it through. A render has no
	 * listener to suppress, so {@link CsrfAction#SUPPRESS} aborts it.
	 *
	 * @param action
	 *            the action, {@link CsrfAction#ABORT} by default
	 * @return {@code this}, for chaining
	 */
	public ResourceIsolationConfiguration setDisallowedOutcomeAction(CsrfAction action)
	{
		this.disallowedOutcomeAction = Args.notNull(action, "action");
		return this;
	}

	/**
	 * @return what the listener does when a policy disallows a listener invocation or a render
	 */
	public CsrfAction getDisallowedOutcomeAction()
	{
		return disallowedOutcomeAction;
	}

	/**
	 * Sets the HTTP status code of the response to a request the listener aborts.
	 *
	 * @param errorCode
	 *            the status code, {@code 403 Forbidden} by default
	 * @return {@code this}, for chaining
	 */
	public ResourceIsolationConfiguration setErrorCode(int errorCode)
	{
		this.errorCode = errorCode;
		return this;
	}

	/**
	 * @return the HTTP status code of the response to a request the listener aborts
	 */
	public int getErrorCode()
	{
		return errorCode;
	}

	/**
	 * Sets the message of the response to a request the listener aborts.
	 *
	 * @param errorMessage
	 *            the message, {@value ResourceIsolationRequestCycleListener#ERROR_MESSAGE} by
	 *            default
	 * @return {@code this}, for chaining
	 */
	public ResourceIsolationConfiguration setErrorMessage(String errorMessage)
	{
		this.errorMessage = errorMessage;
		return this;
	}

	/**
	 * @return the message of the response to a request the listener aborts
	 */
	public String getErrorMessage()
	{
		return errorMessage;
	}

	/**
	 * Sets whether the listener asks the policies about the renders of pages as well. By default it
	 * does, and {@link FetchMetadataResourceIsolationPolicy} lets another origin reach a page only
	 * by navigating to it. A page that is loaded by another origin as a script, an image or another
	 * subresource, through {@code fetch}, or inside an {@code <object>} or {@code <embed>} is
	 * refused before it is created. A request that none of the policies can decide on, such as one
	 * from a client that sends no Fetch Metadata, is always rendered.
	 * <p>
	 * To let other origins load only some pages, put a policy in front that answers
	 * {@link IResourceIsolationPolicy#isRenderAllowed} for those. Unlike an
	 * {@link #addExemptedPaths(String...) exempted path}, that does not let other origins invoke
	 * the listeners of these pages.
	 *
	 * @param renderChecked
	 *            {@code false} to let any origin load the pages in any way
	 * @return {@code this}, for chaining
	 */
	public ResourceIsolationConfiguration setRenderChecked(boolean renderChecked)
	{
		this.renderChecked = renderChecked;
		return this;
	}

	/**
	 * @return whether the listener asks the policies about the renders of pages, {@code true} by
	 *         default
	 */
	public boolean isRenderChecked()
	{
		return renderChecked;
	}

	/**
	 * Exempts paths that are meant to be used from other origins: the listener does not check a
	 * request to them, so any origin can invoke the listeners of the pages they lead to. A path is
	 * compared with {@link jakarta.servlet.http.HttpServletRequest#getPathInfo()} of the request,
	 * as an exact string match. Empty paths are ignored.
	 *
	 * @param paths
	 *            the paths to exempt
	 * @return {@code this}, for chaining
	 */
	public ResourceIsolationConfiguration addExemptedPaths(String... paths)
	{
		Arrays.stream(paths).filter(path -> !Strings.isEmpty(path)).forEach(exemptedPaths::add);
		return this;
	}

	/**
	 * @return the exempted paths
	 */
	public Set<String> getExemptedPaths()
	{
		return Collections.unmodifiableSet(exemptedPaths);
	}

	/**
	 * Sets the factory {@link WebApplication} creates the listener with. Use it to register a
	 * subclass of {@link ResourceIsolationRequestCycleListener}, for instance one that overrides
	 * {@code isChecked} to opt pages out. The factory is given this configuration, and passes it on
	 * to the constructor of the listener that takes one. A library adds what it needs through
	 * {@link #addFallbackPolicies(IResourceIsolationPolicy...)} and
	 * {@link IResourceIsolationExempt}, never through this factory, which is the application's.
	 *
	 * @param factory
	 *            the factory
	 * @return {@code this}, for chaining
	 */
	public ResourceIsolationConfiguration setListenerFactory(
		Function<ResourceIsolationConfiguration, ResourceIsolationRequestCycleListener> factory)
	{
		this.factory = Args.notNull(factory, "factory");
		return this;
	}

	/**
	 * @return the factory {@link WebApplication} creates the listener with
	 */
	public Function<ResourceIsolationConfiguration, ResourceIsolationRequestCycleListener>
		getListenerFactory()
	{
		return factory;
	}
}
