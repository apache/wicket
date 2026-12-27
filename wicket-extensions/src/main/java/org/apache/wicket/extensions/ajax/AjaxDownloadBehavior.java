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
package org.apache.wicket.extensions.ajax;

import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.Locale;
import jakarta.servlet.http.Cookie;
import org.apache.wicket.Component;
import org.apache.wicket.IRequestListener;
import org.apache.wicket.MetaDataKey;
import org.apache.wicket.Session;
import org.apache.wicket.WicketRuntimeException;
import org.apache.wicket.ajax.AbstractDefaultAjaxBehavior;
import org.apache.wicket.ajax.AjaxRequestTarget;
import org.apache.wicket.ajax.json.JSONFunction;
import org.apache.wicket.behavior.Behavior;
import org.apache.wicket.core.request.handler.IPartialPageRequestHandler;
import org.apache.wicket.markup.head.IHeaderResponse;
import org.apache.wicket.markup.head.JavaScriptHeaderItem;
import org.apache.wicket.request.Response;
import org.apache.wicket.request.cycle.RequestCycle;
import org.apache.wicket.request.handler.resource.ResourceReferenceRequestHandler;
import org.apache.wicket.request.handler.resource.ResourceRequestHandler;
import org.apache.wicket.request.http.WebResponse;
import org.apache.wicket.request.mapper.parameter.PageParameters;
import org.apache.wicket.request.resource.ContentDisposition;
import org.apache.wicket.request.resource.IResource;
import org.apache.wicket.request.resource.IResource.Attributes;
import org.apache.wicket.request.resource.JavaScriptResourceReference;
import org.apache.wicket.request.resource.ResourceReference;
import org.apache.wicket.util.cookies.CookieDefaults;
import org.apache.wicket.util.cookies.CookieUtils;
import org.apache.wicket.util.lang.Args;

import com.github.openjson.JSONObject;

/**
 * Download resources via Ajax.
 * <p>
 * Usage:
 *
 * <pre>
 * final AjaxDownloadBehavior download = new AjaxDownloadBehavior(resource);
 * add(download);
 *
 * add(new AjaxButton("download")
 * {
 * 	&#64;Override
 * 	protected void onSubmit(IPartialPageRequestHandler handler, Form&lt;?&gt; form)
 * 	{
 * 		download.initiate(handler);
 * 	}
 * });
 * </pre>
 *
 * <p>To set the name of the downloaded resource make use of
 * {@link org.apache.wicket.request.resource.ResourceStreamResource#setFileName(String)} or
 * {@link org.apache.wicket.request.resource.AbstractResource.ResourceResponse#setFileName(String)}</p>
 *
 * <p>When Ajax debugging is enabled, as it is by default in development mode, the
 * browser logs one warning if a download using {@link Location#IFrame},
 * {@link Location#SameWindow}, or {@link Location#NewWindow} has reported no result
 * after 30 seconds or when the {@link #setPollingTimeout(Duration) polling limit}
 * expires, whichever comes first. If the download uses a {@link ResourceReference},
 * check that its resource calls {@link #markCompleted(Attributes)} when responding.
 * The warning itself does not stop polling.</p>
 *
 * @author svenmeier
 * @author Martin Grigorov
 * @author Maxim Solodovnik
 */
public class AjaxDownloadBehavior extends AbstractDefaultAjaxBehavior
{
	private static final long serialVersionUID = 1L;

	public enum Location {
		/**
		 * The resource will be downloaded into a {@code blob}.
		 * <p>
		 * This is recommended for modern browsers.
		 */
		Blob,

		/**
		 * The resource will be downloaded via a temporary created iframe, the resource has to be a
		 * {@link ContentDisposition#ATTACHMENT}.
		 * <p>
		 * This is recommended when there are resources in the DOM which will be
		 * closed automatically on JavaScript <em>unload</em> event, like WebSockets.
		 * Supports both <em>success</em> and <em>failure</em> callbacks!
		 */
		IFrame,

		/**
		 * The resource will be downloaded by changing the location of the current DOM document,
		 * the resource has to be a {@link ContentDisposition#ATTACHMENT}.
		 * <p>
		 * Note: This will trigger JavaScript <em>unload</em> event on the page!
		 * Does not support {@link AjaxDownloadBehavior#onDownloadFailed(AjaxRequestTarget)} callback,
		 * i.e. it is not possible to detect when the download has failed!
		 */
		SameWindow,

		/**
		 * The resource will be downloaded in a new browser window by using JavaScript <code>window.open()</code> API,
		 * the resource has to be a {@link ContentDisposition#INLINE}.
		 */
		NewWindow
	}

	/**
	 * Name of parameter used to transfer the download identifier to the resource.
	 *
	 * @see #markCompleted(Attributes)
	 */
	private static final String RESOURCE_PARAMETER_NAME = "wicket-ajaxdownload";

	private static final ResourceReference JS = new JavaScriptResourceReference(
		AjaxDownloadBehavior.class, "wicket-ajaxdownload.js");

	private final ResourceReference resourceReference;

	private final ResourceBehavior resourceBehavior;

	private PageParameters resourceParameters;

	private Location location = Location.Blob;

	private long pollingTimeoutMillis;

	private CookieDefaults.SameSite sameSite = CookieDefaults.SameSite.Lax;

	/**
	 * The names this behavior handed out in the session for downloads of a
	 * {@link ResourceReference}, so that {@link #markCompleted(Attributes)} sets its cookie only
	 * under one of them.
	 */
	private static final MetaDataKey<LinkedHashSet<String>> INITIATED_NAMES = new InitiatedNamesKey();

	/**
	 * How many names {@link #INITIATED_NAMES} keeps per session, the least recently initiated
	 * being dropped first.
	 */
	private static final int MAX_INITIATED_NAMES = 32;

	/**
	 * Download of a {@link IResource}.
	 * <p>
	 * The resource is served from the listener URL of the component this behavior is bound to
	 * rather than from a resource URL of its own, and the
	 * {@link org.apache.wicket.authorization.IAuthorizationStrategy} authorizes it on every
	 * request, exactly as it does for a {@link ResourceReference}.
	 *
	 * @param resource
	 *            resource to download
	 */
	public AjaxDownloadBehavior(IResource resource)
	{
		Args.notNull(resource, "resource");
		this.resourceBehavior = new ResourceBehavior(resource);
		this.resourceReference = null;
	}

	/**
	 * Download of a {@link ResourceReference}.
	 * <p>
	 * The {@link IResource} returned by {@link ResourceReference#getResource()} must call
	 * {@link #markCompleted(Attributes)} when responding, otherwise the callback
	 * {@link #onDownloadSuccess(AjaxRequestTarget)} will not work.
	 *
	 * @param reference
	 *            reference to resource to download
	 */
	public AjaxDownloadBehavior(ResourceReference reference)
	{
		this(reference, null);
	}

	/**
	 * Download of a {@link ResourceReference}.
	 * <p>
	 * The {@link IResource} returned by {@link ResourceReference#getResource()} must call
	 * {@link #markCompleted(Attributes)} when responding, otherwise the callback
	 * {@link #onDownloadSuccess(AjaxRequestTarget)} will not work.
	 *
	 * @param reference
	 *            reference to resource to download
	 * @param resourceParameters
	 *            parameters for the resource
	 */
	public AjaxDownloadBehavior(ResourceReference reference, PageParameters resourceParameters)
	{
		this.resourceBehavior = null;

		this.resourceReference = Args.notNull(reference, "reference");
		this.resourceParameters = resourceParameters;
	}

	@Override
	protected void onBind()
	{
		super.onBind();

		if (resourceBehavior != null)
		{
			getComponent().add(resourceBehavior);
		}
	}

	@Override
	protected void onUnbind()
	{
		super.onUnbind();

		if (resourceBehavior != null)
		{
			getComponent().remove(resourceBehavior);
		}
	}

	/**
	 * Call this method to initiate the download. You can use the {@link #resourceParameters} to dynamically pass
	 * information to the {@link org.apache.wicket.request.resource.IResource} in order to generate contents.
	 *
	 * @param handler
	 *          the initiating RequestHandler
	 * @param resourceParameters
	 *          Some PageParameters that might be used by the resource in order to generate content
	 */
	public void initiate(IPartialPageRequestHandler handler, PageParameters resourceParameters)
	{
		this.resourceParameters = resourceParameters;
		initiate(handler);
	}

	/**
	 * Call this method to initiate the download.
	 *
	 * @param handler
	 *            the initiating RequestHandler
	 */
	public void initiate(IPartialPageRequestHandler handler)
	{
		if (getComponent() == null)
		{
			throw new WicketRuntimeException("not bound to a component");
		}

		CharSequence url;
		if (resourceBehavior == null)
		{
			if (resourceReference.canBeRegistered())
			{
				getComponent().getApplication().getResourceReferenceRegistry()
					.registerResourceReference(resourceReference);
			}

			PageParameters parameters = new PageParameters();
			if (resourceParameters != null)
			{
				parameters.mergeWith(resourceParameters);
			}
			String name = getName();
			parameters.set(RESOURCE_PARAMETER_NAME, name);
			rememberInitiated(getComponent().getSession(), name);

			url = getComponent().getRequestCycle()
				.urlFor(new ResourceReferenceRequestHandler(resourceReference, parameters));
		}
		else
		{
			url = resourceBehavior.getUrl();
		}

		JSONObject settings = new JSONObject();
		settings.put("attributes", new JSONFunction(renderAjaxAttributes(getComponent())));
		settings.put("name", getName());
		settings.put("downloadUrl", url);
		settings.put("sameSite", generateSameSiteAttribute());
		settings.put("method", getLocation().name().toLowerCase(Locale.ROOT));

		if (pollingTimeoutMillis > 0)
		{
			settings.put("pollingTimeoutMillis", pollingTimeoutMillis);
		}

		handler.appendJavaScript(String.format("Wicket.AjaxDownload.initiate(%s);", settings));

		onBeforeDownload(handler);
	}

	private String generateSameSiteAttribute()
	{
		StringBuilder stringBuffer = new StringBuilder(30);
		if (sameSite.equals(CookieDefaults.SameSite.None))
		{
			stringBuffer.append("; Secure");
		}

		stringBuffer.append("; SameSite=");
		stringBuffer.append(sameSite.name());

		return stringBuffer.toString();

	}

	protected void onBeforeDownload(IPartialPageRequestHandler handler)
	{
	}

	/**
	 * A callback executed when the download of the resource finished successfully.
	 *
	 * @param target The Ajax request handler
	 */
	protected void onDownloadSuccess(AjaxRequestTarget target)
	{
	}

	/**
	 * A callback executed when the download of the resource failed for some reason,
	 * e.g. an error at the server side.
	 * <p>
	 * Since the HTTP status code of the download is not available to Wicket, any HTML in the resource response
	 * will be interpreted as a failure HTTP status message. Thus is it not possible to download HTML resources
	 * via {@link AjaxDownloadBehavior}.
	 *
	 * @param target The Ajax request handler
	 */
	protected void onDownloadFailed(AjaxRequestTarget target)
	{
	}

	/**
	 * A callback executed when the download of the resource finished successfully or with a failure.
	 *
	 * @param target The Ajax request handler
	 */
	protected void onDownloadCompleted(AjaxRequestTarget target)
	{
	}

	@Override
	public void renderHead(Component component, IHeaderResponse response)
	{
		super.renderHead(component, response);

		response.render(JavaScriptHeaderItem.forReference(JS));
	}

	@Override
	protected void respond(AjaxRequestTarget target)
	{
		String result = getComponent().getRequest().getRequestParameters().getParameterValue("result")
			.toOptionalString();
		if ("success".equals(result))
		{
			onDownloadSuccess(target);
		}
		else if ("failed".equals(result))
		{
			onDownloadFailed(target);
		}
		onDownloadCompleted(target);
	}

	public Location getLocation()
	{
		return location;
	}

	public AjaxDownloadBehavior setLocation(final Location location)
	{
		this.location = Args.notNull(location, "location");
		return this;
	}

	/**
	 * Sets the time limit for checking the result of a download using {@link Location#IFrame},
	 * {@link Location#SameWindow}, or {@link Location#NewWindow}. By default checking has no
	 * time limit. When the limit expires without a result, the browser stops checking and
	 * leaves the iframe or window in place. No download callback is invoked on expiry.
	 * <p>
	 * The limit is converted to milliseconds. A positive duration shorter than one
	 * millisecond is treated as one millisecond.
	 *
	 * @param timeout
	 *            polling time limit, or {@link Duration#ZERO} to disable the limit
	 * @return this behavior, for method chaining
	 * @throws IllegalArgumentException
	 *             if the timeout is null or negative
	 * @throws ArithmeticException
	 *             if the timeout cannot be represented in milliseconds as a long
	 * @since 12.0.0
	 */
	public AjaxDownloadBehavior setPollingTimeout(Duration timeout)
	{
		Args.notNull(timeout, "timeout");
		Args.isTrue(!timeout.isNegative(), "Polling timeout must not be negative");
		pollingTimeoutMillis = timeout.isZero() ? 0 : Math.max(1L, timeout.toMillis());
		return this;
	}

	/**
	 * Identifying name of this behavior.
	 */
	private String getName()
	{
		return String.format("wicket-ajaxdownload-%s-%s", getComponent().getMarkupId(),
			getComponent().getBehaviorId(this));
	}

	/**
	 * The behavior responding with the actual resource.
	 */
	private class ResourceBehavior extends Behavior implements IRequestListener
	{
		private static final long serialVersionUID = 1L;
		private final IResource resource;

		private ResourceBehavior(IResource resource)
		{
			this.resource = Args.notNull(resource, "resource");
		}

		@Override
		public boolean rendersPage()
		{
			return false;
		}

		/**
		 * Responds with the resource, once the
		 * {@link org.apache.wicket.authorization.IAuthorizationStrategy} has authorized it.
		 * <p>
		 * The handler is created before the cookie is added, because it is its constructor that
		 * asks the strategy. That cookie is what tells wicket-ajaxdownload.js that the download
		 * finished, it is looked at there before the response body is, and a buffered response
		 * replays a cookie ahead of the error the strategy causes - so a refused download must not
		 * leave one behind, or it would be reported as
		 * {@link AjaxDownloadBehavior#onDownloadSuccess(AjaxRequestTarget)}.
		 */
		@Override
		public void onRequest()
		{
			final RequestCycle requestCycle = RequestCycle.get();
			final Response response = requestCycle.getResponse();

			ResourceRequestHandler handler = new ResourceRequestHandler(resource, null);

			((WebResponse)response).addCookie(cookie(getName(), sameSite));

			handler.respond(requestCycle);
		}

		public CharSequence getUrl()
		{
			return getComponent().urlForListener(this, null);
		}
	}

	/**
	 * Mark a resource as complete.
	 * <p>
	 * Has to be called from {@link IResource#respond(Attributes)} when downloaded via
	 * {@link #AjaxDownloadBehavior(ResourceReference)}.
	 * <p>
	 * The download is marked only when the request names a download this behavior initiated in
	 * the current session; otherwise the response is left as it is.
	 *
	 * @param attributes
	 *            resource attributes
	 */
	public static void markCompleted(IResource.Attributes attributes)
	{
		markCompleted(attributes, CookieDefaults.SameSite.Lax);
	}

	/**
	 * Mark a resource as complete.
	 * <p>
	 * Has to be called from {@link IResource#respond(Attributes)} when downloaded via
	 * {@link #AjaxDownloadBehavior(ResourceReference)}.
	 * <p>
	 * The download is marked only when the request names a download this behavior initiated in
	 * the current session; otherwise the response is left as it is.
	 *
	 * @param attributes
	 *            resource attributes
	 * @param sameSite
	 * 			  The same site attribute used to mark a download completed.
	 *
	 */
	public static void markCompleted(IResource.Attributes attributes, CookieDefaults.SameSite sameSite)
	{
		String cookieName = attributes.getParameters().get(RESOURCE_PARAMETER_NAME).toOptionalString();

		if (cookieName != null && isInitiated(cookieName))
		{
			((WebResponse)attributes.getResponse()).addCookie(cookie(cookieName, sameSite));
		}
	}

	/**
	 * Remembers a name handed out for a download in the session, so that
	 * {@link #markCompleted(Attributes, CookieDefaults.SameSite)} accepts it.
	 */
	private static void rememberInitiated(Session session, String name)
	{
		if (session.isTemporary())
		{
			session.bind();
		}

		// the set is replaced rather than changed, so that a concurrent reader always sees a
		// complete one and the session store notices the change
		synchronized (session)
		{
			LinkedHashSet<String> names = new LinkedHashSet<>();
			LinkedHashSet<String> previous = session.getMetaData(INITIATED_NAMES);
			if (previous != null)
			{
				names.addAll(previous);
			}
			names.remove(name);
			names.add(name);
			while (names.size() > MAX_INITIATED_NAMES)
			{
				names.remove(names.iterator().next());
			}
			session.setMetaData(INITIATED_NAMES, names);
		}
	}

	/**
	 * @return whether the name was handed out for a download in the session of the current
	 *         request
	 */
	private static boolean isInitiated(String name)
	{
		if (Session.exists() == false)
		{
			return false;
		}

		LinkedHashSet<String> names = Session.get().getMetaData(INITIATED_NAMES);
		return names != null && names.contains(name);
	}

	private static Cookie cookie(String name, CookieDefaults.SameSite sameSite)
	{
		Cookie cookie = new Cookie(name, "complete");

		// has to be on root, otherwise JavaScript will not be able to access the
		// cookie when it is set from a different path - which is the case when a
		// ResourceReference is used
		cookie.setPath("/");
		CookieUtils.setAttribute(cookie, "SameSite", sameSite.name());

		return cookie;
	}

	/**
	 * @return The {@link org.apache.wicket.util.cookies.CookieDefaults.SameSite} attribute to be used for the complete download.
	 */
	public CookieDefaults.SameSite getSameSite()
	{
		return sameSite;
	}

	/**
	 * Setter for the same {@link org.apache.wicket.util.cookies.CookieDefaults.SameSite}
	 *
	 * @param sameSite The non-null sameSite attribute
	 */
	public void setSameSite(CookieDefaults.SameSite sameSite)
	{
		Args.notNull(sameSite, "sameSite");
		this.sameSite = sameSite;
	}

	/**
	 * Key of {@link AjaxDownloadBehavior#INITIATED_NAMES}.
	 */
	private static class InitiatedNamesKey extends MetaDataKey<LinkedHashSet<String>>
	{
		private static final long serialVersionUID = 1L;
	}
}
