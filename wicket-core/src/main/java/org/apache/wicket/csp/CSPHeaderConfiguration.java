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

import static java.util.function.Predicate.not;
import static org.apache.wicket.csp.CSPDirective.BASE_URI;
import static org.apache.wicket.csp.CSPDirective.CHILD_SRC;
import static org.apache.wicket.csp.CSPDirective.CONNECT_SRC;
import static org.apache.wicket.csp.CSPDirective.DEFAULT_SRC;
import static org.apache.wicket.csp.CSPDirective.FONT_SRC;
import static org.apache.wicket.csp.CSPDirective.FORM_ACTION;
import static org.apache.wicket.csp.CSPDirective.FRAME_ANCESTORS;
import static org.apache.wicket.csp.CSPDirective.FRAME_SRC;
import static org.apache.wicket.csp.CSPDirective.IMG_SRC;
import static org.apache.wicket.csp.CSPDirective.MANIFEST_SRC;
import static org.apache.wicket.csp.CSPDirective.OBJECT_SRC;
import static org.apache.wicket.csp.CSPDirective.REPORT_TO;
import static org.apache.wicket.csp.CSPDirective.REPORT_URI;
import static org.apache.wicket.csp.CSPDirective.REQUIRE_TRUSTED_TYPES_FOR;
import static org.apache.wicket.csp.CSPDirective.SANDBOX;
import static org.apache.wicket.csp.CSPDirective.SCRIPT_SRC;
import static org.apache.wicket.csp.CSPDirective.STYLE_SRC;
import static org.apache.wicket.csp.CSPDirective.TRUSTED_TYPES;
import static org.apache.wicket.csp.CSPDirectiveSrcValue.NONCE;
import static org.apache.wicket.csp.CSPDirectiveSrcValue.NONE;
import static org.apache.wicket.csp.CSPDirectiveSrcValue.SELF;
import static org.apache.wicket.csp.CSPDirectiveSrcValue.UNSAFE_EVAL;
import static org.apache.wicket.csp.CSPDirectiveSrcValue.UNSAFE_INLINE;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.apache.wicket.request.cycle.RequestCycle;

/**
 * {@code CSPHeaderConfiguration} contains the configuration for a Content-Security-Policy header.
 * This configuration is constructed using the available {@link CSPDirective}s. An number of default
 * profiles is provided. These profiles can be used as a basis for a specific CSP. Extra directives
 * can be added or existing directives modified.
 *
 * @author papegaaij
 * @see <a href="https://www.w3.org/TR/CSP2/">https://www.w3.org/TR/CSP2</a>
 * @see <a href=
 *      "https://developer.mozilla.org/en-US/docs/Web/Security/CSP">https://developer.mozilla.org/en-US/docs/Web/Security/CSP</a>
 */
public class CSPHeaderConfiguration
{
	public static final String CSP_VIOLATION_REPORTING_URI = "cspviolation";

	/**
	 * The name of the Trusted Types policy created by Wicket's JavaScript.
	 *
	 * @since 12.0.0
	 */
	public static final String TRUSTED_TYPES_POLICY = "wicket";

	private final Map<CSPDirective, List<CSPRenderable>> directives = new EnumMap<>(CSPDirective.class);

	private boolean addLegacyHeaders = false;

	private boolean nonceEnabled = false;

	private boolean trustedTypesEnabled = false;

	private String reportUriMountPath = null;

	private ReportingEndpoint reportingEndpoint = null;

	/**
	 * Removes all directives from the CSP, including {@code report-uri} and {@code report-to},
	 * returning an empty configuration.
	 *
	 * @return {@code this} for chaining.
	 */
	public CSPHeaderConfiguration disabled()
	{
		return clear();
	}

	/**
	 * Builds a CSP configuration with the following directives: {@code default-src 'none';}
	 * {@code script-src 'self' 'unsafe-inline' 'unsafe-eval';}
	 * {@code style-src 'self' 'unsafe-inline';} {@code img-src 'self';} {@code connect-src 'self';}
	 * {@code font-src 'self';} {@code manifest-src 'self';} {@code child-src 'self';}
	 * {@code frame-src 'self'} {@code base-uri 'self'}. This will allow resources to be loaded
	 * from {@code 'self'} (the current host). In addition, unsafe inline Javascript,
	 * {@code eval()} and inline CSS is allowed.
	 *
	 * It is recommended to not allow {@code unsafe-inline} or {@code unsafe-eval}, because those
	 * can be used to trigger XSS attacks in your application (often in combination with another
	 * bug). Because older application often rely on inline scripting and styling, this CSP can be
	 * used as a stepping stone for older Wicket applications, before switching to {@link #strict}.
	 * Using a CSP with unsafe directives is still more secure than using no CSP at all.
	 * <p>
	 * A {@code report-uri} or {@code report-to} that is already configured is kept.
	 *
	 * @return {@code this} for chaining.
	 */
	public CSPHeaderConfiguration unsafeInline()
	{
		return clearAllButReporting().add(DEFAULT_SRC, NONE)
			.add(SCRIPT_SRC, SELF, UNSAFE_INLINE, UNSAFE_EVAL)
			.add(STYLE_SRC, SELF, UNSAFE_INLINE)
			.add(IMG_SRC, SELF)
			.add(CONNECT_SRC, SELF)
			.add(FONT_SRC, SELF)
			.add(MANIFEST_SRC, SELF)
			.add(CHILD_SRC, SELF)
			.add(BASE_URI, SELF);
	}

	/**
	 * Builds a strict, very secure CSP configuration with the following directives:
	 * {@code default-src 'none';} {@code script-src 'nonce-XYZ';}
	 * {@code style-src 'nonce-XYZ';} {@code img-src 'self';} {@code connect-src 'self';}
	 * {@code font-src 'self';} {@code manifest-src 'self';} {@code child-src 'self';}
	 * {@code frame-src 'self'} {@code base-uri 'self'} {@code form-action 'self'}, and those of
	 * {@link #enableStrictEmbeddingProtection()}: {@code frame-ancestors 'self'}
	 * {@code object-src 'none'}. This will allow most resources to be loaded from {@code 'self'}
	 * (the current host). Scripts and styles are only allowed when rendered with the correct
	 * nonce.
	 * Wicket will automatically add the nonces to the {@code script} and {@code link} (CSS)
	 * elements of its header items for JavaScript and CSS, and to the headers.
	 * <p>
	 * A {@code script} element without the nonce is blocked, whether it comes with the page, with
	 * an Ajax or WebSocket update, or is created by another script. That includes one in a model
	 * value that is rendered without escaping. The policy does not look at what an allowed script
	 * does: one with the nonce can import modules from any host, and a value that is written into
	 * it unescaped runs with it. Some other markup is not blocked either, such as a link or a frame
	 * of the current host. The policy is an extra layer: values still have to be escaped.
	 * <p>
	 * An application that uses a library which creates {@code script} elements without the nonce
	 * adds the URL they are loaded from to {@link CSPDirective#SCRIPT_SRC}, or
	 * {@link CSPDirectiveSrcValue#STRICT_DYNAMIC} when that is not possible. With the latter an
	 * allowed script can add other scripts, so a script without the nonce also runs in an Ajax or
	 * WebSocket update.
	 * <p>
	 * With {@code frame-ancestors 'self'} a page is only shown in a frame by a page of the current
	 * host. An application that is embedded by another host on purpose adds that host to
	 * {@link CSPDirective#FRAME_ANCESTORS}, or removes the directive.
	 * <p>
	 * With {@code form-action 'self'} a form is only submitted to the current host. An application
	 * whose forms are submitted to another host, or redirect to one after a submit that is not an
	 * Ajax request, adds that host to {@link CSPDirective#FORM_ACTION}, or removes the directive.
	 * <p>
	 * {@link CSPDirectiveSrcValue#NONE} can't be combined with other values. After this preset is
	 * applied, {@code add} throws an {@link IllegalArgumentException} for:
	 * <ul>
	 * <li>any other value, on a directive that holds {@code 'none'}</li>
	 * <li>{@code NONE}, on a directive that holds other values</li>
	 * </ul>
	 * Use {@link #set(CSPDirective, CSPRenderable...)} to replace the values in these cases.
	 * <p>
	 * A {@code report-uri} or {@code report-to} that is already configured is kept.
	 *
	 * @return {@code this} for chaining.
	 */
	public CSPHeaderConfiguration strict()
	{
		return clearAllButReporting().add(DEFAULT_SRC, NONE)
			.add(SCRIPT_SRC, NONCE)
			.add(STYLE_SRC, NONCE)
			.add(IMG_SRC, SELF)
			.add(CONNECT_SRC, SELF)
			.add(FONT_SRC, SELF)
			.add(MANIFEST_SRC, SELF)
			.add(CHILD_SRC, SELF)
			.add(BASE_URI, SELF)
			.add(FORM_ACTION, SELF)
			.enableStrictEmbeddingProtection();
	}

	/**
	 * Hardens the CSP configuration by adding {@code frame-ancestors 'self'} to prevent embedding
	 * (clickjacking) and {@code object-src 'none'} to disable plugin execution. {@link #strict()}
	 * already has both.
	 *
	 * @return {@code this} for chaining.
	 */
	public CSPHeaderConfiguration enableStrictEmbeddingProtection()
	{
		return add(FRAME_ANCESTORS, SELF).add(OBJECT_SRC, NONE);
	}

	/**
	 * Configures the CSP to report violations back at the application, replacing any
	 * {@code report-uri} that is already configured.
	 *
	 * WARNING: CSP reporting can generate a lot of traffic. A single page load can trigger multiple
	 * violations and flood your logs or even DDoS your server. In addition, it is an open endpoint
	 * for your application and can be used by an attacker to flood your application logs. Do not
	 * enable this feature on a production application unless you take the needed precautions to
	 * prevent this.
	 *
	 * @return {@code this} for chaining
	 * @see <a href=
	 *      "https://scotthelme.co.uk/just-how-much-traffic-can-you-generate-using-csp">https://scotthelme.co.uk/just-how-much-traffic-can-you-generate-using-csp</a>
	 */
	public CSPHeaderConfiguration reportBack()
	{
		return reportBackAt(CSP_VIOLATION_REPORTING_URI);
	}

	/**
	 * Configures the CSP to report violations at the specified relative URI inside the application,
	 * replacing any {@code report-uri} that is already configured. Use
	 * {@link #set(CSPDirective, String...)} with {@link CSPDirective#REPORT_URI} to report to an
	 * external collector.
	 *
	 * WARNING: CSP reporting can generate a lot of traffic. A single page load can trigger multiple
	 * violations and flood your logs or even DDoS your server. In addition, it is an open endpoint
	 * for your application and can be used by an attacker to flood your application logs. Do not
	 * enable this feature on a production application unless you take the needed precautions to
	 * prevent this.
	 *
	 * @param mountPath
	 *            The path to report the violations at, relative to the context root. A leading
	 *            {@code /} is accepted and means the same thing.
	 * @return {@code this} for chaining
	 * @throws IllegalArgumentException
	 *             when {@code mountPath} is not a relative URI or is malformed
	 * @see <a href=
	 *      "https://scotthelme.co.uk/just-how-much-traffic-can-you-generate-using-csp">https://scotthelme.co.uk/just-how-much-traffic-can-you-generate-using-csp</a>
	 */
	public CSPHeaderConfiguration reportBackAt(String mountPath)
	{
		return set(REPORT_URI, new RelativeURICSPValue(mountPath));
	}

	/**
	 * Configures the CSP to report violations with the
	 * <a href="https://www.w3.org/TR/reporting-1/">Reporting API</a>, replacing any
	 * {@code report-to} that is already configured. The policy gets {@code report-to <name>}, and a
	 * {@code Reporting-Endpoints} header with the URI of that endpoint is sent along with it.
	 * <p>
	 * A browser that supports {@code report-to} ignores the {@code report-uri} of the same policy,
	 * the one of {@link #reportBack()} included. Configure both to get the reports of other
	 * browsers too. Browsers ignore an endpoint whose URL is neither {@code https} nor on
	 * {@code localhost}, and may deliver a report some time after the violation, together with
	 * others.
	 * <p>
	 * The violations reported to a path inside the application are logged, like those of
	 * {@link #reportBackAt(String)}. The warning given there applies here as well.
	 *
	 * @param name
	 *            The name of the endpoint: lower case letters, digits, {@code _}, {@code -},
	 *            {@code .} and {@code *}, starting with a letter or {@code *}. The policies that
	 *            are sent in one response share their endpoints, so use another name for another
	 *            URI.
	 * @param uri
	 *            The absolute URI of an external collector, or a path inside the application that
	 *            is relative to the context root.
	 * @return {@code this} for chaining
	 * @throws IllegalArgumentException
	 *             when {@code name} or {@code uri} is malformed
	 * @since 12.0.0
	 */
	public CSPHeaderConfiguration reportTo(String name, String uri)
	{
		return set(REPORT_TO, ReportingEndpoint.of(name, uri));
	}

	/**
	 * Adds {@code require-trusted-types-for 'script'; trusted-types wicket} to the CSP, which makes
	 * the browser reject strings at script injection sinks such as {@code innerHTML}. Wicket's own
	 * JavaScript passes the markup and scripts of an Ajax response through the
	 * {@value #TRUSTED_TYPES_POLICY} policy unchanged, so the response of the server stays
	 * trusted as before. Other scripts on the page have to use a policy of their own, to be allowed
	 * with {@link #add(CSPDirective, String...)}. No preset includes these directives. Values that
	 * are already present are not added again, so this method can be called more than once.
	 * <p>
	 * The policy turns every string it is given into a trusted value, so with these directives
	 * application JavaScript must only hand markup and scripts of the server to
	 * {@code Wicket.DOM.replace}, {@code Wicket.DOM.add} and {@code Wicket.Xml.parse}.
	 *
	 * @return {@code this} for chaining
	 * @since 12.0.0
	 */
	public CSPHeaderConfiguration requireTrustedTypes()
	{
		if (!contains(REQUIRE_TRUSTED_TYPES_FOR, "'script'"))
		{
			add(REQUIRE_TRUSTED_TYPES_FOR, "'script'");
		}
		if (!trustedTypesEnabled)
		{
			add(TRUSTED_TYPES, TRUSTED_TYPES_POLICY);
		}
		return this;
	}

	/**
	 * Sets the {@code sandbox} directive to the given values, which the browser treats like the
	 * {@code sandbox} attribute of an {@code iframe}: without values, a document served with this
	 * policy gets an opaque origin, runs no script, submits no form, opens no popup and does not
	 * navigate the top-level page. Each value lifts one restriction again, for example
	 * {@link CSPDirectiveSandboxValue#ALLOW_SCRIPTS}, which needs a {@code script-src} that allows
	 * the scripts as well.
	 * <p>
	 * The values replace those the directive already holds, so pass all of them in one call.
	 * Browsers ignore this directive in a {@code Content-Security-Policy-Report-Only} header.
	 *
	 * @param values
	 *            The values to allow in the sandbox, none for a sandbox that allows nothing.
	 * @return {@code this} for chaining
	 * @since 12.0.0
	 */
	public CSPHeaderConfiguration sandbox(CSPDirectiveSandboxValue... values)
	{
		return values.length == 0
			? set(SANDBOX, CSPDirectiveSandboxValue.EMPTY)
			: set(SANDBOX, values);
	}

	/**
	 * True when the {@code trusted-types} directive allows the {@value #TRUSTED_TYPES_POLICY}
	 * policy, by its name or with {@code *}, which makes Wicket's JavaScript create and use that
	 * policy.
	 *
	 * @return When the {@code trusted-types} directive contains {@value #TRUSTED_TYPES_POLICY} or
	 *         {@code *}.
	 * @since 12.0.0
	 */
	public boolean isTrustedTypesEnabled()
	{
		return trustedTypesEnabled;
	}

	/**
	 * Returns the report URI mount path.
	 *
	 * @return the report URI mount path.
	 */
	String getReportUriMountPath()
	{
		return reportUriMountPath;
	}

	/**
	 * Returns the endpoint of the {@code report-to} directive.
	 *
	 * @return the endpoint, or {@code null} when there is none that Wicket has to declare.
	 */
	ReportingEndpoint getReportingEndpoint()
	{
		return reportingEndpoint;
	}

	/**
	 * True when the {@link CSPDirectiveSrcValue#NONCE} is used in one of the directives.
	 *
	 * @return When any of the directives contains a nonce.
	 */
	public boolean isNonceEnabled()
	{
		return nonceEnabled;
	}

	/**
	 * True when legacy headers should be added.
	 *
	 * @return True when legacy headers should be added.
	 */
	public boolean isAddLegacyHeaders()
	{
		return addLegacyHeaders;
	}

	/**
	 * Enable legacy {@code X-Content-Security-Policy} headers for older browsers, such as IE.
	 *
	 * @param addLegacyHeaders
	 *            True when the legacy headers should be added.
	 * @return {@code this} for chaining
	 */
	public CSPHeaderConfiguration setAddLegacyHeaders(boolean addLegacyHeaders)
	{
		this.addLegacyHeaders = addLegacyHeaders;
		return this;
	}

	/**
	 * Removes the given directive from the configuration. Every {@link ClonedCSPValue} of this
	 * configuration that copies the directive is removed with it, such as the {@code frame-src}
	 * value that is added along with {@code child-src}. A directive left without values by that is
	 * removed as well. A copy of a directive that is removed only because it became empty is not
	 * followed.
	 *
	 * @param directive
	 *            The directive to remove.
	 * @return {@code this} for chaining
	 */
	public CSPHeaderConfiguration remove(CSPDirective directive)
	{
		Predicate<CSPRenderable> isClone = value ->
			value instanceof ClonedCSPValue clone && clone.isCloneOf(this, directive);

		directives.remove(directive);
		directives.replaceAll((other, values) -> values.stream().filter(not(isClone)).toList());
		directives.keySet().removeIf(other -> directives.get(other).isEmpty());
		return recalculateState();
	}

	/**
	 * Adds the given values to the CSP directive on this configuration. A value the directive
	 * already holds is not added again. A {@code report-uri} and a {@code report-to} hold a single
	 * value, so values for {@link CSPDirective#REPORT_URI} and {@link CSPDirective#REPORT_TO}
	 * replace the one that is already configured.
	 *
	 * @param directive
	 *            The directive to add the values to.
	 * @param values
	 *            The values to add.
	 * @return {@code this} for chaining
	 * @throws IllegalArgumentException
	 *             when a value is not valid for the directive. The configuration stays as it was
	 *             then.
	 */
	public CSPHeaderConfiguration add(CSPDirective directive, CSPRenderable... values)
	{
		if (values.length == 0)
		{
			return this;
		}
		if (directive == REPORT_URI || directive == REPORT_TO)
		{
			return set(directive, values);
		}
		return set(directive, join(directives.get(directive), values));
	}

	/**
	 * Adds a free-form value to a directive for the CSP header. This is primarily meant to used for
	 * URIs. A value the directive already holds is not added again. A {@code report-uri} and a
	 * {@code report-to} hold a single value, so values for {@link CSPDirective#REPORT_URI} and
	 * {@link CSPDirective#REPORT_TO} replace the one that is already configured.
	 *
	 * @param directive
	 *            The directive to add the values to.
	 * @param values
	 *            The values to add.
	 * @return {@code this} for chaining
	 * @throws IllegalArgumentException
	 *             when a value is not valid for the directive. The configuration stays as it was
	 *             then.
	 */
	public CSPHeaderConfiguration add(CSPDirective directive, String... values)
	{
		return add(directive, FixedCSPValue.of(values));
	}

	/**
	 * Replaces the values of the CSP directive on this configuration with the given values. A value
	 * that is given more than once is set once. A {@link ClonedCSPValue} in another directive keeps
	 * reading this one.
	 * <p>
	 * Some values can't be combined with those of the {@link #strict()} preset, and
	 * {@link #add(CSPDirective, CSPRenderable...)} throws an exception for them. Use this method to
	 * replace the values of the preset, instead of a {@link #remove(CSPDirective)} followed by an
	 * {@code add}.
	 *
	 * @param directive
	 *            The directive to set the values of.
	 * @param values
	 *            The new values, at least one. Use {@link #remove(CSPDirective)} to drop the
	 *            directive.
	 * @return {@code this} for chaining
	 * @throws IllegalArgumentException
	 *             when no value is given, or when the values are not valid for the directive. The
	 *             directive keeps its values then.
	 * @since 12.0.0
	 */
	public CSPHeaderConfiguration set(CSPDirective directive, CSPRenderable... values)
	{
		if (values.length == 0)
		{
			throw new IllegalArgumentException("Setting " + directive.getValue()
				+ " needs a value, use remove to drop the directive");
		}
		directives.put(directive, directive.distinctCheckedValues(values));
		addFrameSrcForChildSrc(directive);
		return recalculateState();
	}

	/**
	 * Replaces the values of the CSP directive on this configuration with the given free-form
	 * values, see {@link #set(CSPDirective, CSPRenderable...)}.
	 *
	 * @param directive
	 *            The directive to set the values of.
	 * @param values
	 *            The new values, at least one.
	 * @return {@code this} for chaining
	 * @throws IllegalArgumentException
	 *             when no value is given, or when the values are not valid for the directive. The
	 *             directive keeps its values then.
	 * @since 12.0.0
	 */
	public CSPHeaderConfiguration set(CSPDirective directive, String... values)
	{
		return set(directive, FixedCSPValue.of(values));
	}

	private void addFrameSrcForChildSrc(CSPDirective directive)
	{
		// Add backwards compatible frame-src
		// see http://caniuse.com/#feat=contentsecuritypolicy2
		if (directive == CHILD_SRC && !directives.containsKey(FRAME_SRC))
		{
			set(FRAME_SRC, new ClonedCSPValue(this, CHILD_SRC));
		}
	}

	/**
	 * Returns an unmodifiable map of the directives set for this header, with unmodifiable lists of
	 * their values. A list may not reflect later changes to this configuration.
	 *
	 * @return The directives set for this header.
	 */
	public Map<CSPDirective, List<CSPRenderable>> getDirectives()
	{
		return Collections.unmodifiableMap(directives);
	}

	/**
	 * @return true if this {@code CSPHeaderConfiguration} has any directives configured.
	 */
	public boolean isSet()
	{
		return !directives.isEmpty();
	}

	/**
	 * Removes all CSP directives from the configuration, including {@code report-uri} and
	 * {@code report-to}.
	 *
	 * @return {@code this} for chaining.
	 */
	public CSPHeaderConfiguration clear()
	{
		directives.clear();
		return recalculateState();
	}

	private CSPHeaderConfiguration clearAllButReporting()
	{
		directives.keySet()
			.removeIf(directive -> directive != REPORT_URI && directive != REPORT_TO);
		return recalculateState();
	}

	private CSPHeaderConfiguration recalculateState()
	{
		nonceEnabled = directives.values()
			.stream()
			.flatMap(List::stream)
			.anyMatch(value -> value == CSPDirectiveSrcValue.NONCE);

		trustedTypesEnabled = contains(TRUSTED_TYPES, TRUSTED_TYPES_POLICY)
			|| contains(TRUSTED_TYPES, "*");

		reportUriMountPath = null;
		List<CSPRenderable> reportValues = directives.get(CSPDirective.REPORT_URI);
		if (reportValues != null)
		{
			CSPRenderable reportUri = reportValues.get(0);
			if (reportUri instanceof RelativeURICSPValue)
			{
				reportUriMountPath = reportUri.toString();
			}
		}

		reportingEndpoint = directives.getOrDefault(REPORT_TO, List.of())
			.stream()
			.filter(ReportingEndpoint.class::isInstance)
			.map(ReportingEndpoint.class::cast)
			.findFirst()
			.orElse(null);
		return this;
	}

	private boolean contains(CSPDirective directive, String value)
	{
		return directives.getOrDefault(directive, List.of())
			.stream()
			.anyMatch(existing -> existing instanceof FixedCSPValue
				&& value.equals(existing.toString()));
	}

	/**
	 * Renders this {@code CSPHeaderConfiguration} into an HTTP header. The returned String will be
	 * in the form {@code "key1 value1a value1b; key2 value2a; key3 value3a value3b value3c"}. A
	 * directive without values, such as a {@code sandbox} that allows nothing, is rendered as its
	 * name alone.
	 *
	 * @param settings
	 *            The {@link ContentSecurityPolicySettings} that renders the header.
	 * @param cycle
	 *            The current {@link RequestCycle}.
	 * @return the rendered header.
	 */
	public String renderHeaderValue(ContentSecurityPolicySettings<?> settings, RequestCycle cycle)
	{
		return directives.entrySet()
			.stream()
			.map(e -> Stream
				.concat(Stream.of(e.getKey().getValue()),
					e.getValue().stream().map(r -> r.render(settings, cycle)))
				.filter(Predicate.not(String::isEmpty))
				.collect(Collectors.joining(" ")))
			.collect(Collectors.joining("; "));
	}

	private static CSPRenderable[] join(List<CSPRenderable> values, CSPRenderable... newValues)
	{
		if (values == null)
		{
			return newValues;
		}
		return Stream.concat(values.stream(), Stream.of(newValues)).toArray(CSPRenderable[]::new);
	}
}
