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
package org.apache.wicket.settings;

import org.apache.wicket.Application;
import org.apache.wicket.Component;
import org.apache.wicket.authorization.IAuthorizationStrategy;
import org.apache.wicket.authorization.IUnauthorizedComponentInstantiationListener;
import org.apache.wicket.authorization.IUnauthorizedResourceRequestListener;
import org.apache.wicket.authorization.UnauthorizedInstantiationException;
import org.apache.wicket.coep.CrossOriginEmbedderPolicyConfiguration;
import org.apache.wicket.coep.CrossOriginEmbedderPolicyConfiguration.CoepMode;
import org.apache.wicket.coop.CrossOriginOpenerPolicyConfiguration;
import org.apache.wicket.coop.CrossOriginOpenerPolicyConfiguration.CoopMode;
import org.apache.wicket.protocol.http.ContentTypeOptionsConfiguration;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

import org.apache.wicket.core.random.DefaultSecureRandomSupplier;
import org.apache.wicket.core.random.ISecureRandomSupplier;
import org.apache.wicket.core.util.crypt.AesGcmCryptScheme;
import org.apache.wicket.core.util.crypt.ICryptFactory;
import org.apache.wicket.core.util.crypt.ICryptScheme;
import org.apache.wicket.core.util.crypt.KeyInSessionCryptFactory;
import org.apache.wicket.markup.html.link.ExternalLink;
import org.apache.wicket.protocol.http.ResourceIsolationConfiguration;
import org.apache.wicket.util.lang.Args;

/**
 * Class for security related settings
 *
 * @author Jonathan Locke
 * @author Chris Turner
 * @author Eelco Hillenius
 * @author Juergen Donnerstag
 * @author Johan Compagner
 * @author Igor Vaynberg (ivaynberg)
 * @author Martijn Dashorst
 * @author James Carman
 */
public class SecuritySettings
{
	/**
	 * http, https and the <a href=
	 * "https://html.spec.whatwg.org/multipage/system-state.html#safelisted-scheme">safelisted
	 * schemes</a> of the HTML Standard
	 */
	private static final Set<String> DEFAULT_EXTERNAL_LINK_SCHEMES = Set.of("http", "https",
		"bitcoin", "ftp", "ftps", "geo", "im", "irc", "ircs", "magnet", "mailto", "matrix", "mms",
		"news", "nntp", "openpgp4fpr", "sftp", "sip", "sms", "smsto", "ssh", "tel", "urn", "webcal",
		"wtai", "xmpp");

	/** The authorization strategy. */
	private IAuthorizationStrategy authorizationStrategy = IAuthorizationStrategy.ALLOW_ALL;

	/** factory for creating crypt objects */
	private ICryptFactory cryptFactory;

	/** the scheme used to encrypt (the strongest configured scheme) */
	private ICryptScheme cryptScheme;

	/** the schemes accepted for decryption (downgrade protection) */
	private Collection<ICryptScheme> whitelistedCryptSchemes;

	/** supplier of random data and SecureRandom */
	private ISecureRandomSupplier randomSupplier;

	/**
	 * Whether mounts should be enforced. If {@code true}, requests for a page will be
	 * allowed only if the page has been explicitly mounted in {@link Application#init() MyApplication#init()}.
	 *
	 * This setting basically disables {@link org.apache.wicket.core.request.mapper.BookmarkableMapper}
	 */
	private boolean enforceMounts = false;

	/** the schemes of the urls an {@link ExternalLink} renders */
	private Set<String> externalLinkSchemes = DEFAULT_EXTERNAL_LINK_SCHEMES;

	/**
	 * Represents the configuration for X-Content-Type-Options headers
	 */
	private final ContentTypeOptionsConfiguration contentTypeOptionsConfiguration =
		new ContentTypeOptionsConfiguration();

	/**
	 * Represents the configuration for Cross-Origin-Opener-Policy headers
	 */
	private CrossOriginOpenerPolicyConfiguration crossOriginOpenerPolicyConfiguration = new CrossOriginOpenerPolicyConfiguration(
		CoopMode.SAME_ORIGIN);

	/**
	 * Represents the configuration for Cross-Origin-Embedder-Policy headers
	 */
	private CrossOriginEmbedderPolicyConfiguration crossOriginEmbedderPolicyConfiguration = new CrossOriginEmbedderPolicyConfiguration(
		CoepMode.REPORTING);

	private final ResourceIsolationConfiguration resourceIsolationConfiguration =
		new ResourceIsolationConfiguration();

	/** Authorizer for component instantiations */
	private static final IUnauthorizedComponentInstantiationListener DEFAULT_UNAUTHORIZED_COMPONENT_INSTANTIATION_LISTENER = new IUnauthorizedComponentInstantiationListener()
	{
		/**
		 * Called when an unauthorized component instantiation is about to take place (but before it
		 * happens).
		 * 
		 * @param component
		 *            The partially constructed component (only the id is guaranteed to be valid).
		 */
		@Override
		public void onUnauthorizedInstantiation(final Component component)
		{
			throw new UnauthorizedInstantiationException(component.getClass());
		}
	};

	private IUnauthorizedComponentInstantiationListener unauthorizedComponentInstantiationListener =
			DEFAULT_UNAUTHORIZED_COMPONENT_INSTANTIATION_LISTENER;

	private static final IUnauthorizedResourceRequestListener DEFAULT_UNAUTHORIZED_RESOURCE_REQUEST_LISTENER =
			new DefaultUnauthorizedResourceRequestListener();

	private IUnauthorizedResourceRequestListener unauthorizedResourceRequestListener = DEFAULT_UNAUTHORIZED_RESOURCE_REQUEST_LISTENER;

	/**
	 * Gets the authorization strategy.
	 *
	 * @return Returns the authorizationStrategy.
	 */
	public IAuthorizationStrategy getAuthorizationStrategy()
	{
		return authorizationStrategy;
	}

	/**
	 * Returns the {@link ICryptFactory}. If no factory is set, a {@link KeyInSessionCryptFactory}
	 * is used.
	 *
	 * @return crypt factory used to generate crypt objects
	 */
	public synchronized ICryptFactory getCryptFactory()
	{
		if (cryptFactory == null)
		{
			cryptFactory = new KeyInSessionCryptFactory();
		}
		return cryptFactory;
	}

	/**
	 * Returns the {@link ICryptScheme} used to <em>encrypt</em> (the strongest configured scheme).
	 * If none is set, {@link AesGcmCryptScheme} (JDK-native authenticated AES-256-GCM) is used.
	 *
	 * @return the encryption scheme
	 */
	public synchronized ICryptScheme getCryptScheme()
	{
		if (cryptScheme == null)
		{
			cryptScheme = new AesGcmCryptScheme();
		}
		return cryptScheme;
	}

	/**
	 * Sets the {@link ICryptScheme} used for all encryption. This should be the strongest scheme
	 * available; existing data encrypted with an older scheme keeps decrypting only while that
	 * scheme is whitelisted (see {@link #setWhitelistedCryptSchemes(Collection)}).
	 *
	 * @param cryptScheme
	 *            the encryption scheme, must not be null
	 * @return {@code this} object for chaining
	 */
	public synchronized SecuritySettings setCryptScheme(ICryptScheme cryptScheme)
	{
		this.cryptScheme = Args.notNull(cryptScheme, "cryptScheme");
		return this;
	}

	/**
	 * Returns the schemes accepted for <em>decryption</em>. Ciphertext whose scheme marker is not
	 * in this set is refused, which protects against downgrade attacks. The encryption scheme
	 * (see {@link #getCryptScheme()}) is always accepted for decryption regardless of this set.
	 * If none is set, only the encryption scheme is accepted.
	 *
	 * @return the whitelisted decryption schemes
	 */
	public synchronized Collection<ICryptScheme> getWhitelistedCryptSchemes()
	{
		if (whitelistedCryptSchemes == null)
		{
			return List.of(getCryptScheme());
		}
		return whitelistedCryptSchemes;
	}

	/**
	 * Sets the schemes accepted for decryption (downgrade protection). To migrate to a stronger
	 * scheme, temporarily include the old scheme here (so existing data still decrypts) while
	 * setting the new scheme via {@link #setCryptScheme(ICryptScheme)}; drop the old scheme once
	 * the data has been rewritten.
	 *
	 * @param whitelistedCryptSchemes
	 *            the accepted decryption schemes, must not be null
	 * @return {@code this} object for chaining
	 */
	public synchronized SecuritySettings setWhitelistedCryptSchemes(
		Collection<ICryptScheme> whitelistedCryptSchemes)
	{
		this.whitelistedCryptSchemes = Args.notNull(whitelistedCryptSchemes,
			"whitelistedCryptSchemes");
		return this;
	}

	/**
	 * Returns the {@link ISecureRandomSupplier} to use for secure random data. If no custom
	 * supplier is set, a {@link DefaultSecureRandomSupplier} is used.
	 * 
	 * @return The {@link ISecureRandomSupplier} to use for secure random data.
	 */
	public ISecureRandomSupplier getRandomSupplier()
	{
		if (randomSupplier == null)
		{
			randomSupplier = new DefaultSecureRandomSupplier();
		}
		return randomSupplier;
	}

	/**
	 * Gets whether page mounts should be enforced. If {@code true}, requests for a page will be
	 * allowed only if the page has been explicitly mounted in {@link Application#init() MyApplication#init()}.
	 *
	 * This setting basically disables {@link org.apache.wicket.core.request.mapper.BookmarkableMapper}
	 *
	 * @return Whether mounts should be enforced
	 */
	public boolean getEnforceMounts()
	{
		return enforceMounts;
	}

	/**
	 * @return The listener
	 * @see IUnauthorizedComponentInstantiationListener
	 */
	public IUnauthorizedComponentInstantiationListener getUnauthorizedComponentInstantiationListener()
	{
		return unauthorizedComponentInstantiationListener;
	}

	/**
	 * Sets the authorization strategy.
	 *
	 * @param strategy
	 *            new authorization strategy
	 * @return {@code this} object for chaining
	 */
	public SecuritySettings setAuthorizationStrategy(IAuthorizationStrategy strategy)
	{
		Args.notNull(strategy, "strategy");
		authorizationStrategy = strategy;
		return this;
	}

	/**
	 * Sets the factory that will be used to create crypt objects. The crypt object returned from
	 * the first call is cached.
	 *
	 * @param cryptFactory
	 * @return {@code this} object for chaining
	 */
	public SecuritySettings setCryptFactory(ICryptFactory cryptFactory)
	{
		Args.notNull(cryptFactory, "cryptFactory");
		this.cryptFactory = cryptFactory;
		return this;
	}
	
	/**
	 * Sets the supplier of secure random data for Wicket. The implementation must use a strong
	 * source of random data and be able to generate a lot of random data without running out of
	 * entropy.
	 * 
	 * @param randomSupplier
	 *            The new supplier, must not be null.
	 * @return {@code this} object for chaining
	 */
	public SecuritySettings setRandomSupplier(ISecureRandomSupplier randomSupplier)
	{
		Args.notNull(randomSupplier, "randomSupplier");
		this.randomSupplier = randomSupplier;
		return this;
	}

	/**
	 * Sets whether mounts should be enforced. If true, requests for mounted targets have to done
	 * through the mounted paths. If, for instance, a bookmarkable page is mounted to a path, a
	 * request to that same page via the bookmarkablePage parameter will be denied.
	 *
	 * @param enforce
	 *            Whether mounts should be enforced
	 * @return {@code this} object for chaining
	 */
	public SecuritySettings setEnforceMounts(boolean enforce)
	{
		enforceMounts = enforce;
		return this;
	}

	/**
	 * @param listener
	 *            The listener to set
	 * @see IUnauthorizedComponentInstantiationListener
	 * @return {@code this} object for chaining
	 */
	public SecuritySettings setUnauthorizedComponentInstantiationListener(
		IUnauthorizedComponentInstantiationListener listener)
	{
		this.unauthorizedComponentInstantiationListener = listener == null ?
				DEFAULT_UNAUTHORIZED_COMPONENT_INSTANTIATION_LISTENER :
				listener;
		return this;
	}

	/**
	 * @return The listener that will be used when a request to an IResource is not allowed for some reason
	 */
	public IUnauthorizedResourceRequestListener getUnauthorizedResourceRequestListener()
	{
		return unauthorizedResourceRequestListener;
	}

	/**
	 * Sets a listener that will be used when a request to an IResource is not allowed for some reason
	 *
	 * @param listener
	 *          The listener
	 * @return {@code this} object for chaining
	 */
	public SecuritySettings setUnauthorizedResourceRequestListener(IUnauthorizedResourceRequestListener listener)
	{
		this.unauthorizedResourceRequestListener = listener == null ?
				DEFAULT_UNAUTHORIZED_RESOURCE_REQUEST_LISTENER :
				listener;
		return this;
	}

	/**
	 * Returns the schemes of the urls that an {@link ExternalLink} renders. By default these are
	 * {@code http}, {@code https} and the
	 * <a href="https://html.spec.whatwg.org/multipage/system-state.html#safelisted-scheme">safelisted
	 * schemes</a> of the HTML Standard, such as {@code mailto} and {@code tel}. The url of a link can
	 * come from data that a user entered, and a {@code javascript:} url runs as a script of the page
	 * when the link is followed.
	 *
	 * @return the schemes in lower case, as an unmodifiable set
	 * @see ExternalLink
	 * @since 12.0.0
	 */
	public Set<String> getExternalLinkSchemes()
	{
		return externalLinkSchemes;
	}

	/**
	 * Replaces the schemes of the urls that an {@link ExternalLink} renders. A url without a scheme
	 * is always rendered.
	 *
	 * @param schemes
	 *            the schemes without the colon, in any case, must not be null
	 * @return {@code this} object for chaining
	 * @see #getExternalLinkSchemes()
	 * @since 12.0.0
	 */
	public SecuritySettings setExternalLinkSchemes(Collection<String> schemes)
	{
		Args.notNull(schemes, "schemes");
		Set<String> lowerCaseSchemes = new TreeSet<>();
		for (String scheme : schemes)
		{
			lowerCaseSchemes.add(Args.notEmpty(scheme, "scheme").toLowerCase(Locale.ROOT));
		}
		externalLinkSchemes = Set.copyOf(lowerCaseSchemes);
		return this;
	}

	/**
	 * Adds schemes to those of the urls that an {@link ExternalLink} renders, for example the one of
	 * a desktop application the users of the application have installed.
	 *
	 * @param schemes
	 *            the schemes without the colon, in any case
	 * @return {@code this} object for chaining
	 * @see #getExternalLinkSchemes()
	 * @since 12.0.0
	 */
	public SecuritySettings addExternalLinkSchemes(String... schemes)
	{
		Set<String> allSchemes = new TreeSet<>(externalLinkSchemes);
		allSchemes.addAll(List.of(schemes));
		return setExternalLinkSchemes(allSchemes);
	}

	/**
	 * @return the configuration of the {@code X-Content-Type-Options: nosniff} header, which is set
	 *         on every response unless it is turned off with
	 *         {@link ContentTypeOptionsConfiguration#setEnabled(boolean)}
	 * @see ContentTypeOptionsConfiguration
	 * @since 12.0.0
	 */
	public ContentTypeOptionsConfiguration getContentTypeOptionsConfiguration()
	{
		return contentTypeOptionsConfiguration;
	}

	public CrossOriginOpenerPolicyConfiguration getCrossOriginOpenerPolicyConfiguration()
	{
		return crossOriginOpenerPolicyConfiguration;
	}

	/**
	 * Sets the Cross-Origin Opener Policy's mode and exempted paths. The config values are only
	 * read once at startup in Application#initApplication(), changing the config at runtime will have no effect
	 *
	 * @param mode
	 *            CoopMode, one of the 4 values: UNSAFE_NONE, SAME_ORIGIN, SAME_ORIGIN_ALLOW_POPUPS, DISABLED
	 * @param exemptions
	 *            exempted paths for which COOP will be disabled, in the form described at
	 *            {@link CrossOriginOpenerPolicyConfiguration#addExemptedPath(String)}
	 * @return
	 */
	public SecuritySettings setCrossOriginOpenerPolicyConfiguration(
		CoopMode mode, String... exemptions)
	{
		crossOriginOpenerPolicyConfiguration = new CrossOriginOpenerPolicyConfiguration(mode, exemptions);
		return this;
	}


	public CrossOriginEmbedderPolicyConfiguration getCrossOriginEmbedderPolicyConfiguration()
	{
		return crossOriginEmbedderPolicyConfiguration;
	}

	/**
	 * Sets the Cross-Origin Embedder Policy's mode and exempted paths. The config values are only
	 * read once at startup in Application#initApplication(), changing the config at runtime will
	 * have no effect
	 * 
	 * @param mode
	 *            CoepMode, one of the 3 values: ENFORCING, REPORTING, DISABLED
	 * @param exemptions
	 *            exempted paths for which COEP will be disabled, in the form described at
	 *            {@link CrossOriginEmbedderPolicyConfiguration#addExemptedPath(String)}
	 * @return
	 */
	public SecuritySettings setCrossOriginEmbedderPolicyConfiguration(CoepMode mode,
		String... exemptions)
	{
		crossOriginEmbedderPolicyConfiguration = new CrossOriginEmbedderPolicyConfiguration(mode,
			exemptions);
		return this;
	}

	/**
	 * Returns the configuration of the
	 * {@link org.apache.wicket.protocol.http.ResourceIsolationRequestCycleListener} that
	 * {@link org.apache.wicket.protocol.http.WebApplication} registers to protect the application
	 * against <em>Cross-Site Request Forgery</em>. Change it in {@code init()}: the listener is
	 * created from it once, at the end of the initialization of the application, so changes made
	 * later have no effect.
	 *
	 * @return the configuration, never {@code null}
	 * @see ResourceIsolationConfiguration
	 * @since 12.0.0
	 */
	public ResourceIsolationConfiguration getResourceIsolationConfiguration()
	{
		return resourceIsolationConfiguration;
	}

}
