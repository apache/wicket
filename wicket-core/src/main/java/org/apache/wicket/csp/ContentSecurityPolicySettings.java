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
package org.apache.wicket.csp;

import org.apache.wicket.Application;
import org.apache.wicket.MetaDataKey;
import org.apache.wicket.Page;
import org.apache.wicket.core.request.handler.IPageRequestHandler;
import org.apache.wicket.markup.head.HeaderItem;
import org.apache.wicket.markup.head.MetaDataHeaderItem;
import org.apache.wicket.markup.html.WebPage;
import org.apache.wicket.protocol.http.WebApplication;
import org.apache.wicket.request.cycle.RequestCycle;
import org.apache.wicket.request.resource.AbstractResource;
import org.apache.wicket.request.resource.IResource;
import org.apache.wicket.settings.JavaScriptLibrarySettings;
import org.apache.wicket.util.lang.Args;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Build the CSP configuration like this:
 * 
 * <pre>
 * {@code
 *  myApplication.getPageCspSettings().blocking().clear()
 *      .add(CSPDirective.DEFAULT_SRC, CSPDirectiveSrcValue.NONE)
 *      .add(CSPDirective.SCRIPT_SRC, CSPDirectiveSrcValue.SELF)
 *      .add(CSPDirective.IMG_SRC, CSPDirectiveSrcValue.SELF)
 *      .add(CSPDirective.FONT_SRC, CSPDirectiveSrcValue.SELF));
 *
 *  myApplication.getPageCspSettings().reporting().strict();
 * 	}
 * </pre>
 * 
 * See {@link CSPHeaderConfiguration} for more details on specifying the configuration.
 * <p>
 * An application has two of these settings, which are independent: the ones of
 * {@link WebApplication#getPageCspSettings()} hold the policy of its pages, and the ones of
 * {@link WebApplication#getResourceCspSettings()} the policy its resources are served with.
 * Disabling or changing one leaves the other as it is.
 *
 * @param <T>
 *            the type of what these settings protect: {@link WebPage} for the pages,
 *            {@link IResource} for the resources
 * @see <a href="https://www.w3.org/TR/CSP2/">https://www.w3.org/TR/CSP2</a>
 * @see <a href=
 *      "https://developer.mozilla.org/en-US/docs/Web/Security/CSP">https://developer.mozilla.org/en-US/docs/Web/Security/CSP</a>
 *
 * @author Sven Haster
 * @author Emond Papegaaij
 */
public class ContentSecurityPolicySettings<T>
{
	// The number of bytes to use for a nonce, 18 will result in a 24 char nonce.
	private static final int NONCE_LENGTH = 18;

	public static final MetaDataKey<String> NONCE_KEY = new MetaDataKey<>()
	{
		private static final long serialVersionUID = 1L;
	};

	/**
	 * The metadata of a request cycle that updates a document whose nonce it knows, as a message of
	 * a WebSocket connection does. {@link #getNonce(RequestCycle)} prefers it to the nonce of the
	 * page, which may have been rendered again since.
	 *
	 * @since 12.0.0
	 */
	public static final MetaDataKey<String> DOCUMENT_NONCE_KEY = new MetaDataKey<>()
	{
		private static final long serialVersionUID = 1L;
	};

	/**
	 * The name of the {@code meta} element that makes Wicket's JavaScript create and use the
	 * Trusted Types policy {@value CSPHeaderConfiguration#TRUSTED_TYPES_POLICY}.
	 *
	 * @since 12.0.0
	 */
	public static final String TRUSTED_TYPES_META_NAME = "wicket-trusted-types";

	private final Map<CSPHeaderMode, CSPHeaderConfiguration> configs = new EnumMap<>(
		CSPHeaderMode.class);

	private final CSPHeaderWriter cspHeaderWriter;

	private Predicate<T> protectedFilter = protectable -> true;

	private Supplier<String> nonceCreator;

	public ContentSecurityPolicySettings(Application application)
	{
		Args.notNull(application, "application");

		cspHeaderWriter = new CSPHeaderWriter(this);

		nonceCreator = () ->
				application.getSecuritySettings().getRandomSupplier().getRandomBase64(NONCE_LENGTH);
	}

	public CSPHeaderWriter getHeaderWriter()
	{
		return cspHeaderWriter;
	}

	public CSPHeaderConfiguration blocking()
	{
		return configs.computeIfAbsent(CSPHeaderMode.BLOCKING, x -> new CSPHeaderConfiguration());
	}

	public CSPHeaderConfiguration reporting()
	{
		return configs.computeIfAbsent(CSPHeaderMode.REPORT_ONLY,
			x -> new CSPHeaderConfiguration());
	}

	/**
	 * Sets the creator of nonces.
	 * 
	 * @param nonceCreator
	 *            The new creator, must not be null.
	 * @return {@code this} for chaining.
	 */
	public ContentSecurityPolicySettings<T> setNonceCreator(Supplier<String> nonceCreator)
	{
		Args.notNull(nonceCreator, "nonceCreator");
		this.nonceCreator = nonceCreator;
		return this;
	}

	/**
	 * Sets the predicate that determines which pages or resources, depending on the settings, are
	 * protected by the CSP. One the predicate rejects is sent without the headers: a page renders
	 * without them, and the document the browser makes of the response of a resource is held to
	 * no policy.
	 *
	 * @param protectedFilter
	 *            The new filter, must not be null.
	 * @return {@code this} for chaining.
	 */
	public ContentSecurityPolicySettings<T> setProtectedFilter(Predicate<T> protectedFilter)
	{
		Args.notNull(protectedFilter, "protectedFilter");
		this.protectedFilter = protectedFilter;
		return this;
	}

	/**
	 * Should the given page or resource be protected by CSP. {@link WebPage} asks this of the
	 * settings of {@link WebApplication#getPageCspSettings()}, and {@link AbstractResource} of the
	 * ones of {@link WebApplication#getResourceCspSettings()}; an {@link IResource} that does not
	 * extend it asks and writes the headers with {@link #getHeaderWriter()} itself.
	 *
	 * @param protectable
	 *            the page being rendered or the resource being served
	 * @return <code>true</code> by default for all of them, while the settings are enabled
	 *
	 * @see #setProtectedFilter(Predicate)
	 */
	public boolean mustProtect(T protectable)
	{
		return isEnabled() && protectedFilter.test(protectable);
	}

	/**
	 * Returns true if any of the headers includes a directive with a nonce.
	 * 
	 * @return If a nonce is used in the CSP.
	 */
	public final boolean isNonceEnabled()
	{
		return configs.values().stream().anyMatch(CSPHeaderConfiguration::isNonceEnabled);
	}

	/**
	 * Returns true if any of the headers allows the Trusted Types policy
	 * {@value CSPHeaderConfiguration#TRUSTED_TYPES_POLICY}.
	 *
	 * @return If Wicket's JavaScript has to create and use its Trusted Types policy.
	 * @since 12.0.0
	 * @see CSPHeaderConfiguration#requireTrustedTypes()
	 */
	public final boolean isTrustedTypesEnabled()
	{
		return configs.values().stream().anyMatch(CSPHeaderConfiguration::isTrustedTypesEnabled);
	}

	/**
	 * Returns the {@code meta} element that makes Wicket's JavaScript create and use its Trusted
	 * Types policy. It is a dependency of the Wicket Ajax JavaScript, and it is only present when
	 * the CSP of the page that is rendered allows the policy.
	 *
	 * @param settings
	 *            the settings of the CSP of the pages
	 * @param cycle
	 *            the current request cycle, may be {@code null}
	 * @return the header item, empty if the JavaScript has to leave its values as strings
	 * @since 12.0.0
	 */
	public static Optional<HeaderItem> getTrustedTypesHeaderItem(
		ContentSecurityPolicySettings<WebPage> settings, RequestCycle cycle)
	{
		if (!settings.isTrustedTypesEnabled())
		{
			return Optional.empty();
		}
		if (cycle != null
			&& IPageRequestHandler.getPage(cycle.getActiveRequestHandler()) instanceof WebPage page
			&& !settings.mustProtect(page))
		{
			return Optional.empty();
		}
		return Optional.of(MetaDataHeaderItem.forMetaTag(TRUSTED_TYPES_META_NAME,
			CSPHeaderConfiguration.TRUSTED_TYPES_POLICY));
	}

	/**
	 * Returns the nonce of the current page. A page gets a new nonce each time it is rendered
	 * completely, because the browser then receives a new document with a policy of its own. An
	 * Ajax request that updates the page gets the nonce of its most recent complete render. A
	 * WebSocket message gets the nonce that the page had when the connection was opened. An Ajax
	 * request that creates the page again, such as one of a stateless page, gets a new nonce. An
	 * Ajax update names its nonce in the header {@code Wicket-Ajax-Nonce}. When the document has
	 * another one, Wicket's JavaScript replaces it wherever the update has {@code nonce="..."}, as
	 * Wicket writes it, also in a string of a script or in a text, but not in the {@code <data>}
	 * elements. This needs the nonce of the document on its own {@code script} element. A script set
	 * with {@link JavaScriptLibrarySettings#setWicketAjaxReference} that is not a copy of Wicket's
	 * has to do this itself. Pages that are rendered in the same request, such as an error page that
	 * replaces another page, may share a nonce.
	 * <p>
	 * Call this method while the nonce is rendered. A nonce that is read before the render starts,
	 * in a constructor, in {@code onInitialize()} or in {@code onClick()} for example, may not be
	 * the one of the document.
	 *
	 * @param cycle
	 *            the current request cycle
	 * @return the nonce
	 */
	public String getNonce(RequestCycle cycle)
	{
		String documentNonce = cycle.getMetaData(DOCUMENT_NONCE_KEY);
		if (documentNonce != null)
		{
			return documentNonce;
		}

		Page currentPage = IPageRequestHandler.getPage(cycle.getActiveRequestHandler());

		// WebPageRenderer removes the nonce of the previous document
		String nonce = currentPage == null ? null : currentPage.getMetaData(NONCE_KEY);
		if (nonce == null)
		{
			nonce = cycle.getMetaData(NONCE_KEY);
			if (nonce == null)
			{
				nonce = createNonce();
				cycle.setMetaData(NONCE_KEY, nonce);
			}
			if (currentPage != null)
			{
				currentPage.setMetaData(NONCE_KEY, nonce);
			}
		}

		return nonce;
	}

	/**
	 * Create a new nonce.
	 *
	 * @return nonce
	 * 
	 * @see #setNonceCreator(Supplier)
	 */
	protected String createNonce()
	{
		return nonceCreator.get();
	}

	/**
	 * Returns the CSP configuration per {@link CSPHeaderMode}.
	 * 
	 * @return the CSP configuration per {@link CSPHeaderMode}.
	 */
	public Map<CSPHeaderMode, CSPHeaderConfiguration> getConfiguration()
	{
		return Collections.unmodifiableMap(configs);
	}

	/**
	 * Installs these settings in the application: mounts the mapper that logs the violations
	 * reported back to it and, for the settings of {@link WebApplication#getPageCspSettings()}, makes
	 * the header items of a page carry the nonce. Writing the headers does not depend on this
	 * call: pages and resources write them whenever their settings are enabled.
	 * {@link WebApplication} calls it when it starts, for the settings that are enabled by then.
	 *
	 * @param application
	 *            the application these settings belong to
	 * @since 12.0.0
	 */
	public void install(WebApplication application)
	{
		if (this == application.getPageCspSettings())
		{
			application.getHeaderResponseDecorators()
				.addPreResourceAggregationDecorator(
					response -> new CSPNonceHeaderResponseDecorator(response, this));
		}
		application.mount(new ReportCSPViolationMapper(this));
	}

	/**
	 * Does what {@link #install(WebApplication)} does.
	 *
	 * @param application
	 *            application
	 * @deprecated the headers are written without this call, so it enforces nothing. Use
	 *             {@link #install(WebApplication)}.
	 */
	@Deprecated(since = "12.0.0", forRemoval = true)
	public void enforce(WebApplication application)
	{
		install(application);
	}

	/**
	 * Is CSP enabled.
	 */
	public boolean isEnabled()
	{
		return configs.values().stream().anyMatch(CSPHeaderConfiguration::isSet);
	}
}
