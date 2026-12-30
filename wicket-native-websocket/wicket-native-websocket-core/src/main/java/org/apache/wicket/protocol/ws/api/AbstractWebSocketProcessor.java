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
package org.apache.wicket.protocol.ws.api;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpSession;

import org.apache.wicket.Application;
import org.apache.wicket.MarkupContainer;
import org.apache.wicket.Page;
import org.apache.wicket.Session;
import org.apache.wicket.ThreadContext;
import org.apache.wicket.authorization.IAuthorizationStrategy;
import org.apache.wicket.csp.ContentSecurityPolicySettings;
import org.apache.wicket.markup.IMarkupResourceStreamProvider;
import org.apache.wicket.markup.html.WebPage;
import org.apache.wicket.page.IPageManager;
import org.apache.wicket.protocol.http.ResourceIsolationRequestCycleListener;
import org.apache.wicket.protocol.http.WebApplication;
import org.apache.wicket.protocol.http.WicketFilter;
import org.apache.wicket.protocol.ws.WebSocketHandshakePolicy;
import org.apache.wicket.protocol.ws.WebSocketSettings;
import org.apache.wicket.protocol.ws.api.event.WebSocketAbortedPayload;
import org.apache.wicket.protocol.ws.api.event.WebSocketBinaryPayload;
import org.apache.wicket.protocol.ws.api.event.WebSocketClosedPayload;
import org.apache.wicket.protocol.ws.api.event.WebSocketConnectedPayload;
import org.apache.wicket.protocol.ws.api.event.WebSocketErrorPayload;
import org.apache.wicket.protocol.ws.api.event.WebSocketPayload;
import org.apache.wicket.protocol.ws.api.event.WebSocketPushPayload;
import org.apache.wicket.protocol.ws.api.event.WebSocketTextPayload;
import org.apache.wicket.protocol.ws.api.message.AbortedMessage;
import org.apache.wicket.protocol.ws.api.message.BinaryMessage;
import org.apache.wicket.protocol.ws.api.message.ClosedMessage;
import org.apache.wicket.protocol.ws.api.message.ConnectedMessage;
import org.apache.wicket.protocol.ws.api.message.ErrorMessage;
import org.apache.wicket.protocol.ws.api.message.IWebSocketMessage;
import org.apache.wicket.protocol.ws.api.message.IWebSocketPushMessage;
import org.apache.wicket.protocol.ws.api.message.TextMessage;
import org.apache.wicket.protocol.ws.api.registry.IKey;
import org.apache.wicket.protocol.ws.api.registry.IWebSocketConnectionRegistry;
import org.apache.wicket.protocol.ws.api.registry.PageIdKey;
import org.apache.wicket.protocol.ws.api.registry.ResourceNameKey;
import org.apache.wicket.protocol.ws.api.registry.ResourceNameTokenKey;
import org.apache.wicket.request.IRequestHandler;
import org.apache.wicket.request.Url;
import org.apache.wicket.request.cycle.IRequestCycleListener;
import org.apache.wicket.request.cycle.RequestCycle;
import org.apache.wicket.request.cycle.RequestCycleContext;
import org.apache.wicket.request.cycle.RequestCycleListenerCollection;
import org.apache.wicket.request.http.WebRequest;
import org.apache.wicket.request.http.WebResponse;
import org.apache.wicket.request.mapper.parameter.PageParameters;
import org.apache.wicket.request.resource.IResource;
import org.apache.wicket.request.resource.SharedResourceReference;
import org.apache.wicket.session.ISessionStore;
import org.apache.wicket.util.lang.Args;
import org.apache.wicket.util.lang.Checks;
import org.apache.wicket.util.resource.IResourceStream;
import org.apache.wicket.util.resource.StringResourceStream;
import org.apache.wicket.util.string.Strings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The base implementation of IWebSocketProcessor. Provides the common logic
 * for registering a web socket connection and broadcasting its events.
 *
 * @since 6.0
 */
public abstract class AbstractWebSocketProcessor implements IWebSocketProcessor
{
	private static final Logger LOG = LoggerFactory.getLogger(AbstractWebSocketProcessor.class);

	/**
	 * A pageId indicating that the endpoint is WebSocketResource
	 */
	static final int NO_PAGE_ID = -1;

	/**
	 * The reason given to a client whose shared {@link WebSocketResource} the
	 * {@link IAuthorizationStrategy} refused. It is sent with close code
	 * {@value WebSocketConnectionOriginFilter#POLICY_VIOLATION_ERROR_CODE}, the policy violation
	 * code of RFC 6455, which is the one a rejected connection already uses.
	 */
	static final String NOT_AUTHORIZED = "Not authorized";

	/**
	 * The reason given to a client whose handshake named a shared resource that is not a
	 * {@link WebSocketResource}: nothing is registered under the name, or another kind of resource
	 * is. It is sent with close code
	 * {@value WebSocketConnectionOriginFilter#POLICY_VIOLATION_ERROR_CODE}, the policy violation
	 * code of RFC 6455, which is the one a rejected connection already uses.
	 */
	static final String RESOURCE_NOT_FOUND = "Resource not found";

	/**
	 * The reason given to a client whose HTTP session has ended. It is sent with close code
	 * {@value WebSocketConnectionOriginFilter#POLICY_VIOLATION_ERROR_CODE}, the policy violation
	 * code of RFC 6455, which is the one a rejected connection already uses.
	 */
	static final String SESSION_ENDED = "Session ended";

	/**
	 * The reason given to a client whose session is still there but whose page is not: the page
	 * store no longer holds the page the connection was opened for. It is sent with close code
	 * {@value WebSocketConnectionOriginFilter#POLICY_VIOLATION_ERROR_CODE}, like
	 * {@link #SESSION_ENDED}, and tells a client that reloading the page is what helps.
	 */
	static final String PAGE_EXPIRED = "Page expired";

	/**
	 * The reason given to a client whose connection to a page a
	 * {@link ResourceIsolationRequestCycleListener} refused. It is sent with close code
	 * {@value WebSocketConnectionOriginFilter#POLICY_VIOLATION_ERROR_CODE}, the policy violation
	 * code of RFC 6455, which is the one a rejected connection already uses.
	 */
	static final String BLOCKED_BY_RESOURCE_ISOLATION = ResourceIsolationRequestCycleListener.ERROR_MESSAGE;

	/**
	 * The reason given to a client whose connection an {@link IRequestCycleListener} refused, by
	 * stopping the request cycle that announces it. It is sent with close code
	 * {@value WebSocketConnectionOriginFilter#POLICY_VIOLATION_ERROR_CODE}, the policy violation
	 * code of RFC 6455, which is the one a rejected connection already uses.
	 */
	static final String CONNECTION_REFUSED = "Connection refused";

	/**
	 * The internal error close code of RFC 6455, sent to a client whose connection could not be
	 * decided on because processing its {@link ConnectedMessage} failed.
	 */
	static final int INTERNAL_ERROR_CODE = 1011;

	/**
	 * The reason sent with {@link #INTERNAL_ERROR_CODE}.
	 */
	static final String INTERNAL_ERROR = "Internal error";

	private static final String PARAM_NONCE = "wicket-nonce";

	/** the characters that a Content Security Policy allows in a nonce */
	private static final Pattern NONCE = Pattern.compile("[A-Za-z0-9+/_-]+={0,2}");

	private final WebRequest webRequest;
	private final int pageId;
	private final String context;
	private final String resourceName;
	private final String connectionToken;
	private final Url baseUrl;
	private final WebApplication application;
	private final String sessionId;
	private final WebSocketSettings webSocketSettings;
	private final IWebSocketConnectionRegistry connectionRegistry;
	private final IWebSocketConnectionFilter connectionFilter;
	private final HttpServletRequest servletRequest;

	/**
	 * The connection this processor was opened for, set by {@link #onConnect(IWebSocketConnection)}.
	 */
	private volatile IWebSocketConnection connection;

	/**
	 * Whether {@link #connection} was accepted and announced with a {@link ConnectedMessage}. Only
	 * then are the frames and the close of the connection delivered, whether or not another
	 * connection has taken its key in the registry since.
	 */
	private volatile boolean accepted;

	/**
	 * The Content Security Policy nonce of the document that opened this connection, or
	 * {@code null}. The document only accepts its own, and the page has another one once it is
	 * rendered again, in a second tab for example. A client that does not pass it on gets the one
	 * that the page had when the connection was accepted.
	 */
	private volatile String documentNonce;

	/**
	 * Constructor.
	 *
	 * @param request
	 *      the http request that was used to create this {@link IWebSocketProcessor}
	 * @param application
	 *      the current Wicket Application
	 */
	public AbstractWebSocketProcessor(final HttpServletRequest request, final WebApplication application)
	{
		final HttpSession httpSession = request.getSession(true);
		if (httpSession == null)
		{
			throw new IllegalStateException("There is no HTTP Session bound. Without a session Wicket won't be " +
					"able to find the stored page to update its components");
		}
		this.sessionId = httpSession.getId();
		String pageId = request.getParameter("pageId");
		this.context = request.getParameter("context");
		this.resourceName = request.getParameter("resourceName");
		this.connectionToken = request.getParameter("connectionToken");
		String nonce = request.getParameter(PARAM_NONCE);
		if (nonce != null && NONCE.matcher(nonce).matches())
		{
			this.documentNonce = nonce;
		}
		if (Strings.isEmpty(pageId) && Strings.isEmpty(resourceName))
		{
			throw new IllegalArgumentException("The request should have either 'pageId' or 'resourceName' parameter!");
		}
		if (Strings.isEmpty(pageId) == false)
		{
			try
			{
				this.pageId = Integer.parseInt(pageId, 10);
			}
			catch (NumberFormatException e)
			{
				throw new IllegalArgumentException("Request parameter 'pageId' must be a number", e);
			}
			if (this.pageId < 0)
			{
				throw new IllegalArgumentException("Request parameter 'pageId' must be a non-negative number");
			}
		}
		else
		{
			this.pageId = NO_PAGE_ID;
		}

		String baseUrl = request.getParameter(WebRequest.PARAM_AJAX_BASE_URL);
		Checks.notNull(baseUrl, String.format("Request parameter '%s' is required!", WebRequest.PARAM_AJAX_BASE_URL));
		Url parsedBaseUrl = Url.parse(baseUrl);
		parsedBaseUrl.setProtocol(null);
		parsedBaseUrl.setHost(null);
		parsedBaseUrl.setPort(null);
		// a leading // in the path would render as an authority
		List<String> segments = parsedBaseUrl.getSegments();
		while (segments.size() > 2 && segments.get(0).isEmpty() && segments.get(1).isEmpty())
		{
			segments.remove(0);
		}
		this.baseUrl = parsedBaseUrl;

		WicketFilter wicketFilter = application.getWicketFilter();
		this.servletRequest = new ServletRequestCopy(request);

		this.application = Args.notNull(application, "application");

		this.webSocketSettings = WebSocketSettings.Holder.get(application);

		this.webRequest = webSocketSettings.newWebSocketRequest(request, wicketFilter.getFilterPath());

		this.connectionRegistry = webSocketSettings.getConnectionRegistry();

		this.connectionFilter = webSocketSettings.getConnectionFilter();
	}

	@Override
	public void onMessage(final String message)
	{
		onClientActivity();
		broadcastMessage(new TextMessage(getApplication(), getSessionId(), getRegistryKey(), message));
	}

	@Override
	public void onMessage(byte[] data, int offset, int length)
	{
		onClientActivity();
		BinaryMessage binaryMessage = new BinaryMessage(getApplication(), getSessionId(), getRegistryKey(), data, offset, length);
		broadcastMessage(binaryMessage);
	}

	private void onClientActivity()
	{
		if (accepted && webSocketSettings.isSessionKeptAliveByMessages())
		{
			accessSession();
		}
	}

	/**
	 * Tells the servlet container that the HTTP session of this connection has been accessed, as
	 * a request in that session does, so that the session does not time out.
	 * <p>
	 * Called for every message of the client when
	 * {@link WebSocketSettings#isSessionKeptAliveByMessages()}. This implementation does nothing:
	 * the integration with a servlet container that can access a session outside a request
	 * overrides it.
	 *
	 * @since 12.0.0
	 */
	protected void accessSession()
	{
	}

	/**
	 * A helper that decides whether the opened connection is accepted, and registers it in the
	 * application-level registry when it is.
	 * <p>
	 * The connection may already be closed again when this returns. The
	 * {@link IWebSocketConnectionFilter} is asked first. Broadcasting the {@link ConnectedMessage}
	 * looks up the page the connection was opened for, and when the page store no longer holds it -
	 * after a restart or an eviction, the most common case - the connection is closed with the
	 * reason "Page expired". A connection that named a shared resource that is not a
	 * {@link WebSocketResource} is closed there too, with the reason "Resource not found". The same
	 * broadcast is where the {@link IAuthorizationStrategy} is asked about a shared
	 * {@link WebSocketResource}, and where every
	 * {@link ResourceIsolationRequestCycleListener} of the request cycle is asked about a
	 * connection to a page; a refusal of either closes the connection there too. All of this
	 * happens before the transport registers its message handlers, so no frame of the client can be
	 * delivered to a page that has expired, or to a resource or a page that was refused. When
	 * deciding or registering fails with an exception, the connection is closed with close code
	 * {@value #INTERNAL_ERROR_CODE} rather than left open without being accepted.
	 * <p>
	 * Any other {@link IRequestCycleListener} refuses the connection by throwing before the
	 * {@link ConnectedMessage} is delivered. It is then closed with the reason "Connection
	 * refused".
	 * <p>
	 * The connection is put into the registry only once all of these have accepted it, just before
	 * the {@link ConnectedMessage} is delivered. A connection that is refused is therefore never
	 * found by a push, and it does not take the place of a connection that is already registered
	 * under the same key.
	 *
	 * @param connection
	 *            the web socket connection to use to communicate with the client
	 * @see #onOpen(Object)
	 */
	protected final void onConnect(final IWebSocketConnection connection) {
		this.connection = connection;
		IKey key = getRegistryKey();

		if (connectionFilter != null)
		{
			ConnectionRejected connectionRejected = connectionFilter.doFilter(servletRequest);
			if (connectionRejected != null)
			{
				broadcastMessage(new AbortedMessage(getApplication(), getSessionId(), key), connection, webSocketSettings.isAsynchronousPush(), webSocketSettings.getAsynchronousPushTimeout());
				connection.close(connectionRejected.getCode(), connectionRejected.getReason());
				return;
			}
		}

		broadcastMessage(new ConnectedMessage(getApplication(), getSessionId(), key), connection, webSocketSettings.isAsynchronousPush(), webSocketSettings.getAsynchronousPushTimeout());
	}

	/**
	 * Notifies the application that the connection was closed, and removes it from the registry.
	 * <p>
	 * Only the close of an accepted connection is announced. A connection that was refused was
	 * never registered and was never announced with a {@link ConnectedMessage}, so its close is not
	 * announced either. The connection is removed from the registry only while it is the one
	 * registered under its key, so a newer connection that has taken the key stays registered.
	 */
	@Override
	public void onClose(int closeCode, String message)
	{
		if (accepted == false)
		{
			return;
		}

		IKey key = getRegistryKey();
		if (webSocketSettings.shouldNotifyOnCloseEvent(closeCode)) {
			broadcastMessage(new ClosedMessage(getApplication(), getSessionId(), key, closeCode, message));
		}
		connectionRegistry.removeConnection(getApplication(), getSessionId(), key, connection);
	}

	@Override
	public void onError(Throwable t)
	{
		if (webSocketSettings.shouldNotifyOnErrorEvent(t)) {
			IKey key = getRegistryKey();
			broadcastMessage(new ErrorMessage(getApplication(), getSessionId(), key, t));
		}
	}

	/**
	 * Broadcasts a message over the connection of this processor, but only once that connection has
	 * been accepted. A message for a connection that was refused, or that has not been decided on
	 * yet, is dropped. A connection whose key another connection has taken since stays accepted,
	 * and its messages are still broadcast over it.
	 *
	 * @param message
	 *      the message to broadcast
	 */
	public final void broadcastMessage(final IWebSocketMessage message)
	{
		IWebSocketConnection connection = accepted ? this.connection : null;
		broadcastMessage(message, connection, webSocketSettings.isAsynchronousPush(), webSocketSettings.getAsynchronousPushTimeout());
	}

	/**
	 * Exports the Wicket thread locals and broadcasts the received message from the client to all
	 * interested components and behaviors in the page with id {@code #pageId}
	 * <p>
	 *     Note: ConnectedMessage and ClosedMessage messages are notification-only. I.e. whatever the
	 *     components/behaviors write in the WebSocketRequestHandler will be ignored because the protocol
	 *     doesn't expect response from the user.
	 * </p>
	 * <p>
	 *     A ConnectedMessage for a connection that named a shared resource that is not a
	 *     {@link WebSocketResource} - nothing is registered under the name, or another kind of
	 *     resource is - closes the connection with
	 *     {@value WebSocketConnectionOriginFilter#POLICY_VIOLATION_ERROR_CODE} and the reason
	 *     {@value #RESOURCE_NOT_FOUND}, before the {@link IAuthorizationStrategy} is asked, and
	 *     without registering or accepting it.
	 * </p>
	 * <p>
	 *     A ConnectedMessage for a connection that named a shared {@link WebSocketResource} is where
	 *     that resource is authorized. When the {@link IAuthorizationStrategy} refuses it, this
	 *     method closes the connection with
	 *     {@value WebSocketConnectionOriginFilter#POLICY_VIOLATION_ERROR_CODE} instead of
	 *     broadcasting, so none of the callbacks of the resource is reached - not
	 *     {@code onConnect()}, and not the {@code onClose()} that follows the close either, because
	 *     the connection was never accepted. The decision is taken once, per connection; it is not
	 *     repeated for the messages that follow on an accepted one.
	 * </p>
	 * <p>
	 *     A ConnectedMessage for a connection to a page is where every
	 *     {@link ResourceIsolationRequestCycleListener} of the request cycle is asked about the
	 *     handshake. When one of them refuses it, the connection is closed with
	 *     {@value WebSocketConnectionOriginFilter#POLICY_VIOLATION_ERROR_CODE} and the reason
	 *     {@value #BLOCKED_BY_RESOURCE_ISOLATION} in the same way, and no behavior of the page is
	 *     reached. This decision, too, is taken once per connection.
	 * </p>
	 * <p>
	 *     A ConnectedMessage that passes these checks, for a page that the page store still holds,
	 *     goes through a request cycle like any other message. When an
	 *     {@link IRequestCycleListener} throws before the message is delivered, the connection is
	 *     refused: a redirect the exception stands for is sent, and the connection is closed with
	 *     {@value WebSocketConnectionOriginFilter#POLICY_VIOLATION_ERROR_CODE} and the reason
	 *     {@value #CONNECTION_REFUSED}.
	 * </p>
	 * <p>
	 *     Otherwise the connection is put into the registry just before the ConnectedMessage is
	 *     delivered, so that a callback reached by it can already find the connection there.
	 * </p>
	 * <p>
	 *     The session is resolved again for every message, out of the HTTP session the connection
	 *     was opened on. When that session has ended - invalidated by the application, by a filter,
	 *     by a container-managed logout, or by an idle timeout - there is nothing left to resolve,
	 *     and the connection is removed from the registry and closed with
	 *     {@value WebSocketConnectionOriginFilter#POLICY_VIOLATION_ERROR_CODE} rather than carrying
	 *     the identity it was opened with any further. A ClosedMessage, ErrorMessage or
	 *     AbortedMessage is still dropped silently in that case, because closing a connection that
	 *     is already going away says nothing.
	 * </p>
	 * <p>
	 *     The page is looked up again for every message, too. When the session lives on but its
	 *     page store no longer holds the page - the page was evicted, or the session outlived a
	 *     restart that the store did not - the connection is removed from the registry and closed
	 *     with {@value WebSocketConnectionOriginFilter#POLICY_VIOLATION_ERROR_CODE} and the reason
	 *     "Page expired", which is distinct from the "Session ended" of an ended session so that a
	 *     client can tell that reloading the page is what helps. No behavior of the page is reached, not
	 *     even with the ConnectedMessage. A ClosedMessage, ErrorMessage or AbortedMessage is
	 *     dropped silently, as for an ended session.
	 * </p>
	 *
	 * @param message
	 *      the message to broadcast
     * @param connection
     * 	    the {@link org.apache.wicket.protocol.ws.api.IWebSocketConnection}
     * @param asynchronousPush
     * 	    whether asynchronous pus is used or not
     * @param timeout
     * 	    The time ut to use for operation (in milliseconds). A negative value means use default timeout
     * 	    (specified by container).
	 */
	public final void broadcastMessage(final IWebSocketMessage message, IWebSocketConnection connection, boolean asynchronousPush, long timeout)
	{
		if (connection != null && (connection.isOpen() || isSpecialMessage(message)))
		{
			Application oldApplication = ThreadContext.getApplication();
			Session oldSession = ThreadContext.getSession();
			RequestCycle oldRequestCycle = ThreadContext.getRequestCycle();

			WebResponse webResponse = webSocketSettings.newWebSocketResponse(connection, asynchronousPush, timeout);
			try
			{
				WebSocketRequestMapper requestMapper = new WebSocketRequestMapper(application.getRootRequestMapper());
				RequestCycle requestCycle = createRequestCycle(requestMapper, webResponse);
				ThreadContext.setRequestCycle(requestCycle);

				ThreadContext.setApplication(application);

				Session session;
				if (oldSession == null || message instanceof IWebSocketPushMessage)
				{
					ISessionStore sessionStore = application.getSessionStore();
					session = sessionStore.lookup(webRequest);
					ThreadContext.setSession(session);
				}
				else
				{
					session = oldSession;
				}

				if (session == null)
				{
					connectionRegistry.removeConnection(application, sessionId, connection.getKey(), connection);
					LOG.debug("No Session could be found for session id '{}' and key '{}'!", sessionId, connection.getKey());
					if (isSpecialMessage(message) == false)
					{
						connection.close(WebSocketConnectionOriginFilter.POLICY_VIOLATION_ERROR_CODE, SESSION_ENDED);
					}
					return;
				}

				if (message instanceof ConnectedMessage && isResourceFound() == false)
				{
					LOG.debug("No WebSocketResource is registered under the name '{}'. " +
							"Closing the connection with key '{}'.", resourceName, connection.getKey());
					connection.close(WebSocketConnectionOriginFilter.POLICY_VIOLATION_ERROR_CODE, RESOURCE_NOT_FOUND);
					return;
				}

				if (message instanceof ConnectedMessage && isResourceAuthorized(session) == false)
				{
					LOG.warn("The IAuthorizationStrategy refused the WebSocketResource named '{}'. " +
							"Closing the connection with key '{}'.", resourceName, connection.getKey());
					connection.close(WebSocketConnectionOriginFilter.POLICY_VIOLATION_ERROR_CODE, NOT_AUTHORIZED);
					return;
				}

				IPageManager pageManager = session.getPageManager();
				Page page = getPage(pageManager);

				if (message instanceof ConnectedMessage && isAllowedByResourceIsolation(requestCycle, page) == false)
				{
					LOG.warn("A ResourceIsolationRequestCycleListener refused the WebSocket connection " +
							"to the page with id '{}'. Closing the connection with key '{}'.", pageId, connection.getKey());
					pageManager.detach();
					connection.close(WebSocketConnectionOriginFilter.POLICY_VIOLATION_ERROR_CODE, BLOCKED_BY_RESOURCE_ISOLATION);
					return;
				}

				if (page != null)
				{
					if (message instanceof ConnectedMessage && connection == this.connection
						&& documentNonce == null)
					{
						documentNonce = page.getMetaData(ContentSecurityPolicySettings.NONCE_KEY);
					}

					requestCycle.setMetaData(ContentSecurityPolicySettings.DOCUMENT_NONCE_KEY,
						documentNonce);

					WebSocketRequestHandler requestHandler = webSocketSettings.newWebSocketRequestHandler(page, connection);

					WebSocketPayload<?> payload = createEventPayload(message, requestHandler);

					if (!(message instanceof ConnectedMessage || isSpecialMessage(message))) {
						requestCycle.scheduleRequestHandlerAfterCurrent(requestHandler);
					}

					IRequestHandler broadcastingHandler = new WebSocketMessageBroadcastHandler(pageId, resourceName, payload, () -> {
						if (message instanceof ConnectedMessage)
						{
							accept(connection);
						}
					});
					requestMapper.setHandler(broadcastingHandler);
					requestCycle.processRequestAndDetach();

					if (isUndecided(message, connection) && connection.isOpen())
					{
						LOG.warn("An IRequestCycleListener refused the WebSocket connection. " +
								"Closing the connection with key '{}'.", connection.getKey());
						// sends a redirect of the listener while the connection is open
						webResponse.close();
						connection.close(WebSocketConnectionOriginFilter.POLICY_VIOLATION_ERROR_CODE, CONNECTION_REFUSED);
					}
				}
				else
				{
					connectionRegistry.removeConnection(application, sessionId, connection.getKey(), connection);
					LOG.debug("Page with id '{}' has expired. Closing the connection with key '{}'.",
						pageId, connection.getKey());
					if (isSpecialMessage(message) == false)
					{
						connection.close(WebSocketConnectionOriginFilter.POLICY_VIOLATION_ERROR_CODE, PAGE_EXPIRED);
					}
				}
			}
			catch (Exception x)
			{
				LOG.error("An error occurred during processing of a WebSocket message", x);
				if (isUndecided(message, connection))
				{
					closeUndecided(connection);
				}
			}
			finally
			{
				try
				{
					webResponse.close();
				}
				finally
				{
					ThreadContext.setApplication(oldApplication);
					ThreadContext.setRequestCycle(oldRequestCycle);
					ThreadContext.setSession(oldSession);
				}
			}
		}
		else
		{
			LOG.debug("Either there is no connection({}) or it is closed.", connection);
		}
	}

	private static boolean isSpecialMessage(IWebSocketMessage message)
	{
		return message instanceof ClosedMessage || message instanceof ErrorMessage || message instanceof AbortedMessage;
	}

	private void accept(IWebSocketConnection connection)
	{
		try
		{
			connectionRegistry.setConnection(application, sessionId, getRegistryKey(), connection);
		}
		catch (RuntimeException x)
		{
			if (accepted == false && connection == this.connection)
			{
				closeUndecided(connection);
			}
			throw x;
		}
		if (connection == this.connection)
		{
			accepted = true;
		}
	}

	private boolean isUndecided(IWebSocketMessage message, IWebSocketConnection connection)
	{
		return message instanceof ConnectedMessage && accepted == false &&
			connection == this.connection;
	}

	private static void closeUndecided(IWebSocketConnection connection)
	{
		try
		{
			connection.close(INTERNAL_ERROR_CODE, INTERNAL_ERROR);
		}
		catch (Exception x)
		{
			LOG.debug("Could not close the WebSocket connection with key '{}'", connection.getKey(), x);
		}
	}

	private RequestCycle createRequestCycle(WebSocketRequestMapper requestMapper, WebResponse webResponse)
	{
		RequestCycleContext context = new RequestCycleContext(webRequest, webResponse,
				requestMapper, application.getExceptionMapperProvider().get());

		RequestCycle requestCycle = application.getRequestCycleProvider().apply(context);
		requestCycle.getListeners().add(application.getRequestCycleListeners());
		requestCycle.getListeners().add(new IRequestCycleListener()
		{
			@Override
			public void onDetach(final RequestCycle requestCycle)
			{
				if (Session.exists())
				{
					Session.get().getPageManager().detach();
				}
			}
		});
		requestCycle.getUrlRenderer().setBaseUrl(baseUrl);
		return requestCycle;
	}

	/**
	 * @return {@code false} only when a shared resource was named and what is registered under the
	 *         name is not a {@link WebSocketResource}
	 */
	private boolean isResourceFound()
	{
		return Strings.isEmpty(resourceName) ||
			new SharedResourceReference(resourceName).getResource() instanceof WebSocketResource;
	}

	/**
	 * Asks the {@link IAuthorizationStrategy} whether the client that opened this connection may
	 * use the shared {@link WebSocketResource} it named in the handshake.
	 * <p>
	 * A connection to a page is never asked about and always allowed here: a page was authorized
	 * when it was instantiated and rendered, and the message is delivered to a behavior of that
	 * very page, out of the page store of the caller's own session.
	 * <p>
	 * The question is the one the constructor of
	 * {@link org.apache.wicket.request.handler.resource.ResourceRequestHandler} puts for the HTTP
	 * routes to a resource, with the same empty parameters: the query of a WebSocket URL carries
	 * only Wicket's own connection parameters, which the client chooses, and they are not the
	 * parameters of a request to the resource. The refusal is not the same, because a status code
	 * cannot be delivered over this transport - see
	 * {@link #broadcastMessage(IWebSocketMessage, IWebSocketConnection, boolean, long)}.
	 *
	 * @param session
	 *      the session of the client that opened the connection
	 * @return {@code false} only when a shared resource was named and the strategy refused it
	 */
	private boolean isResourceAuthorized(Session session)
	{
		if (Strings.isEmpty(resourceName))
		{
			return true;
		}

		IAuthorizationStrategy authorizationStrategy = session != null
			? session.getAuthorizationStrategy()
			: application.getSecuritySettings().getAuthorizationStrategy();

		IResource resource = new SharedResourceReference(resourceName).getResource();

		return authorizationStrategy.isResourceAuthorized(resource, new PageParameters());
	}

	/**
	 * Asks every {@link ResourceIsolationRequestCycleListener} of the request cycle whether the
	 * handshake that opened this connection may invoke listeners on the page it named. A connection
	 * to a shared {@link WebSocketResource} is not asked about, and a listener that fails refuses.
	 * <p>
	 * Nor is a connection to a page the session does not have: there is no page to invoke a
	 * listener on, and the connection is closed as expired without being registered, so a page
	 * created later under the same id cannot inherit it. The client is told "Page expired" rather
	 * than that it was refused, so that it knows a reload helps.
	 *
	 * @param requestCycle
	 *      the request cycle that broadcasts the {@link ConnectedMessage}
	 * @param page
	 *      the page the connection was opened to, or {@code null} when the session has no such page
	 * @return {@code false} when a listener refused the connection
	 * @see ResourceIsolationRequestCycleListener#isListenerInvocationAllowed(HttpServletRequest, org.apache.wicket.request.component.IRequestablePage)
	 */
	private boolean isAllowedByResourceIsolation(RequestCycle requestCycle, Page page)
	{
		if (pageId == NO_PAGE_ID || page == null)
		{
			return true;
		}

		List<ResourceIsolationRequestCycleListener> listeners = new ArrayList<>();
		collectResourceIsolationListeners(requestCycle.getListeners(), listeners);

		HttpServletRequest handshake = new HttpSchemeRequest(servletRequest);
		for (ResourceIsolationRequestCycleListener listener : listeners)
		{
			try
			{
				if (listener.isListenerInvocationAllowed(handshake, page) == false)
				{
					return false;
				}
			}
			catch (RuntimeException x)
			{
				LOG.error("A ResourceIsolationRequestCycleListener failed to decide on a WebSocket connection", x);
				return false;
			}
		}
		return true;
	}

	private static void collectResourceIsolationListeners(Iterable<IRequestCycleListener> listeners,
		List<ResourceIsolationRequestCycleListener> found)
	{
		for (IRequestCycleListener listener : listeners)
		{
			if (listener instanceof ResourceIsolationRequestCycleListener)
			{
				found.add((ResourceIsolationRequestCycleListener)listener);
			}
			else if (listener instanceof RequestCycleListenerCollection)
			{
				collectResourceIsolationListeners((RequestCycleListenerCollection)listener, found);
			}
		}
	}

	/**
	 * The handshake as the HTTP request it is, with the {@code http} or {@code https} scheme that
	 * an {@code Origin} header is compared with, rather than the {@code ws} or {@code wss} of
	 * {@link ServletRequestCopy}, and marked with
	 * {@link WebSocketHandshakePolicy#CONFIRMED_HANDSHAKE_ATTRIBUTE}.
	 */
	private static final class HttpSchemeRequest extends HttpServletRequestWrapper
	{
		private HttpSchemeRequest(HttpServletRequest request)
		{
			super(request);
		}

		@Override
		public Object getAttribute(String name)
		{
			return WebSocketHandshakePolicy.CONFIRMED_HANDSHAKE_ATTRIBUTE.equals(name) ? Boolean.TRUE
				: super.getAttribute(name);
		}

		@Override
		public String getScheme()
		{
			String scheme = super.getScheme();
			if ("wss".equalsIgnoreCase(scheme))
			{
				return "https";
			}
			if ("ws".equalsIgnoreCase(scheme))
			{
				return "http";
			}
			return scheme;
		}
	}

	/**
	 * @param pageManager
	 *      the page manager to use when finding a page by id
	 * @return the page to use when creating WebSocketRequestHandler
	 */
	private Page getPage(IPageManager pageManager)
	{
		Page page;
		if (pageId != -1)
		{
			page = (Page) pageManager.getPage(pageId);
		}
		else
		{
			page = new WebSocketResourcePage();
		}
		return page;
	}

	protected final WebApplication getApplication()
	{
		return application;
	}

	protected final String getSessionId()
	{
		return sessionId;
	}

	private WebSocketPayload<?> createEventPayload(IWebSocketMessage message, WebSocketRequestHandler handler)
	{
		final WebSocketPayload<?> payload;
		if (message instanceof TextMessage)
		{
			payload = new WebSocketTextPayload((TextMessage) message, handler);
		}
		else if (message instanceof BinaryMessage)
		{
			payload = new WebSocketBinaryPayload((BinaryMessage) message, handler);
		}
		else if (message instanceof ConnectedMessage)
		{
			payload = new WebSocketConnectedPayload((ConnectedMessage) message, handler);
		}
		else if (message instanceof ClosedMessage)
		{
			payload = new WebSocketClosedPayload((ClosedMessage) message, handler);
		}
		else if (message instanceof ErrorMessage)
		{
			payload = new WebSocketErrorPayload((ErrorMessage) message, handler);
		}
		else if (message instanceof AbortedMessage)
		{
			payload = new WebSocketAbortedPayload((AbortedMessage) message, handler);
		}
		else if (message instanceof IWebSocketPushMessage)
		{
			payload = new WebSocketPushPayload((IWebSocketPushMessage) message, handler);
		}
		else
		{
			throw new IllegalArgumentException("Unsupported message type: " + message.getClass().getName());
		}
		return payload;
	}

	protected IKey getRegistryKey()
	{
		IKey key;
		if (Strings.isEmpty(resourceName))
		{
			key = new PageIdKey(pageId, context);
		}
		else
		{
			if (Strings.isEmpty(connectionToken))
			{
				key = new ResourceNameKey(resourceName, context);
			} else {
				key = new ResourceNameTokenKey(resourceName, connectionToken, context);
			}
		}
		return key;
	}

	/**
	 * A dummy page that is used to create a new WebSocketRequestHandler for
	 * web socket connections to WebSocketResource
	 */
	private static class WebSocketResourcePage extends WebPage implements IMarkupResourceStreamProvider
	{
		private WebSocketResourcePage()
		{
			setStatelessHint(true);
		}

		@Override
		public IResourceStream getMarkupResourceStream(MarkupContainer container, Class<?> containerClass)
		{
			return new StringResourceStream("");
		}
	}
}
