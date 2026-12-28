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
package org.apache.wicket.protocol.ws.javax;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import jakarta.servlet.AsyncContext;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletConnection;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpUpgradeHandler;
import jakarta.servlet.http.Part;
import jakarta.websocket.EndpointConfig;
import jakarta.websocket.Session;

import org.apache.wicket.util.string.StringValue;
import org.apache.wicket.util.string.Strings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * An artificial HttpServletRequest with data collected from the
 * available WebSocket Session and from the HandshakeRequest
 * <p>
 * The method and the protocol are those of the opening handshake of RFC 6455, a {@code GET} over
 * {@code HTTP/1.1}; the HandshakeRequest does not carry them. The remote address is known only
 * when the container puts it into the user properties of the WebSocket session, as Jetty does.
 */
public class JavaxUpgradeHttpRequest implements HttpServletRequest
{
	public static final String SESSION = "session";
	public static final String HEADERS = "headers";
	public static final String CONTEXT_PATH = "contextPath";
	private static final String REMOTE_ADDRESS = "jakarta.websocket.endpoint.remoteAddress";
	static final String SESSION_ACCESSOR = "sessionAccessor";
	private static final Logger log = LoggerFactory.getLogger(JavaxUpgradeHttpRequest.class);

	private final HttpSession httpSession;
	private final HttpSession.Accessor sessionAccessor;
	private final String queryString;
	private final Principal userPrincipal;
	private final String requestUri;
	private final String requestUrl;
	private final String scheme;
	private final String serverName;
	private final int serverPort;
	private final Map<String, String[]> parametersMap;
	private final Map<String, List<String>> headers;
    private final String contextPath;
	private final InetSocketAddress remoteAddress;
	private final String requestId;

	public JavaxUpgradeHttpRequest(final Session session, EndpointConfig endpointConfig)
	{
		Map<String, Object> userProperties = session.getUserProperties();

		if (userProperties == null || userProperties.isEmpty())
		{
			// workaround for JBoss Wildfly 8.0.Final
			userProperties = endpointConfig.getUserProperties();
		}

		this.httpSession = (HttpSession) userProperties.get(SESSION);
		this.sessionAccessor = (HttpSession.Accessor) userProperties.get(SESSION_ACCESSOR);
		this.headers = copyHeaders((Map<String, List<String>>) userProperties.get(HEADERS));
		this.userPrincipal = session.getUserPrincipal();
		URI requestURI = session.getRequestURI();
		this.requestUri = requestURI != null && requestURI.getRawPath() != null
			? requestURI.getRawPath() : "";
		this.queryString = requestURI != null && requestURI.getRawQuery() != null
			? requestURI.getRawQuery() : session.getQueryString();
		this.scheme = requestURI != null && requestURI.getScheme() != null
			? toHttpScheme(requestURI.getScheme()) : session.isSecure() ? "https" : "http";
		URI authority = requestURI != null && requestURI.getHost() != null ? requestURI
			: parseHostHeader(getHeader("Host"));
		this.serverName = authority != null ? authority.getHost() : null;
		this.serverPort = authority != null ? toServerPort(authority.getPort(), scheme) : 0;
		this.requestUrl = toRequestUrl(scheme, serverName, serverPort, requestUri);
		this.contextPath = (String)userProperties.get(CONTEXT_PATH);
		Object remote = userProperties.get(REMOTE_ADDRESS);
		this.remoteAddress = remote instanceof InetSocketAddress ? (InetSocketAddress)remote : null;
		this.parametersMap = new HashMap<>();

		Map<String, List<String>> parameters = session.getRequestParameterMap();
		if (parameters != null)
		{
			for (Map.Entry<String, List<String>> entry : parameters.entrySet())
			{
				String name = entry.getKey();
				List<String> value = entry.getValue();
				parametersMap.put(name, value.toArray(new String[0]));
			}
		}
		requestId = UUID.randomUUID().toString();
	}

	/**
	 * @return the accessor of the HTTP session of the handshake, obtained while the handshake
	 *         request was processed, or {@code null} when the container offers none
	 */
	HttpSession.Accessor getSessionAccessor()
	{
		return sessionAccessor;
	}

	private static Map<String, List<String>> copyHeaders(Map<String, List<String>> headers)
	{
		Map<String, List<String>> copy = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
		if (headers != null)
		{
			for (Map.Entry<String, List<String>> header : headers.entrySet())
			{
				copy.computeIfAbsent(header.getKey(), name -> new ArrayList<>())
					.addAll(header.getValue());
			}
		}
		return copy;
	}

	private List<String> getHeaderValues(String name)
	{
		return name != null ? headers.getOrDefault(name, Collections.emptyList())
			: Collections.emptyList();
	}

	@Override
	public String getAuthType()
	{
		return null;
	}

	/**
	 * The cookies of the {@code Cookie} headers. A value that is not ASCII is read as UTF-8. The
	 * quotes around a value are part of it, as RFC 6265 has it; some containers leave them out for
	 * an HTTP request.
	 *
	 * @return the cookies, never {@code null}
	 */
	@Override
	public Cookie[] getCookies()
	{
		List<Cookie> cookies = new ArrayList<>();
		for (String header : getHeaderValues("Cookie"))
		{
			for (String pair : Strings.split(header, ';'))
			{
				int equals = pair.indexOf('=');
				if (equals == -1)
				{
					continue;
				}
				try
				{
					cookies.add(new Cookie(pair.substring(0, equals).trim(),
						decode(pair.substring(equals + 1).trim())));
				}
				catch (IllegalArgumentException invalidName)
				{
					log.debug("Ignoring a cookie with an invalid name");
				}
			}
		}
		return cookies.toArray(new Cookie[0]);
	}

	/**
	 * Containers read the bytes of a header as ISO-8859-1, while browsers send cookies as UTF-8.
	 */
	private static String decode(String value)
	{
		byte[] bytes = value.getBytes(StandardCharsets.ISO_8859_1);
		if (!value.equals(new String(bytes, StandardCharsets.ISO_8859_1)))
		{
			return value;
		}
		try
		{
			return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
		}
		catch (CharacterCodingException notUtf8)
		{
			return value;
		}
	}

	@Override
	public long getDateHeader(String name)
	{
		String headerValue = getHeader(name);
		return StringValue.valueOf(headerValue).toLong();
	}

	@Override
	public String getHeader(String name)
	{
		List<String> values = getHeaderValues(name);
		return values.isEmpty() ? null : values.get(0);
	}

	@Override
	public Enumeration<String> getHeaders(String name)
	{
		return Collections.enumeration(getHeaderValues(name));
	}

	@Override
	public Enumeration<String> getHeaderNames()
	{
		return Collections.enumeration(headers.keySet());
	}

	@Override
	public int getIntHeader(String name)
	{
		String headerValue = getHeader(name);
		return StringValue.valueOf(headerValue).toInt();
	}

	@Override
	public String getMethod()
	{
		return "GET";
	}

	@Override
	public String getPathInfo()
	{
		return null;
	}

	@Override
	public String getPathTranslated()
	{
		return null;
	}

	@Override
	public String getContextPath()
	{
		return contextPath;
	}

	@Override
	public String getQueryString()
	{
		return queryString;
	}

	@Override
	public String getRemoteUser()
	{
		return userPrincipal != null ? userPrincipal.getName() : null;
	}

	/**
	 * Always {@code false}: the container answers for the roles of the user only while it handles
	 * the handshake, and this request outlives it. Use {@link #getUserPrincipal()} or the
	 * authorization of the application instead.
	 *
	 * @param role
	 *            ignored
	 * @return {@code false}
	 */
	@Override
	public boolean isUserInRole(String role)
	{
		return false;
	}

	@Override
	public Principal getUserPrincipal()
	{
		return userPrincipal;
	}

	@Override
	public String getRequestedSessionId()
	{
		return null;
	}

	@Override
	public String getRequestURI()
	{
		return requestUri;
	}

	@Override
	public StringBuffer getRequestURL()
	{
		return new StringBuffer(requestUrl);
	}

	@Override
	public String getServletPath()
	{
		return null;
	}

	@Override
	public HttpSession getSession(boolean create)
	{
		return httpSession;
	}

	@Override
	public HttpSession getSession()
	{
		return httpSession;
	}

	@Override
	public String changeSessionId()
	{
		return null;
	}

	@Override
	public boolean isRequestedSessionIdValid()
	{
		return true;
	}

	@Override
	public boolean isRequestedSessionIdFromCookie()
	{
		return true;
	}

	@Override
	public boolean isRequestedSessionIdFromURL()
	{
		return false;
	}

	@Override
	public boolean authenticate(HttpServletResponse response) throws IOException, ServletException
	{
		return false;
	}

	@Override
	public void login(String username, String password) throws ServletException
	{
	}

	@Override
	public void logout() throws ServletException
	{
	}

	@Override
	public Collection<Part> getParts() throws IOException, ServletException
	{
		return null;
	}

	@Override
	public Part getPart(String name) throws IOException, ServletException
	{
		return null;
	}

	@Override
	public <T extends HttpUpgradeHandler> T upgrade(Class<T> tClass) throws IOException, ServletException
	{
		return null;
	}

	@Override
	public Object getAttribute(String name)
	{
		return null;
	}

	@Override
	public Enumeration<String> getAttributeNames()
	{
		return new Enumeration<String>()
		{
			@Override
			public boolean hasMoreElements()
			{
				return false;
			}

			@Override
			public String nextElement()
			{
				return null;
			}
		};
	}

	@Override
	public String getCharacterEncoding()
	{
		return null;
	}

	@Override
	public void setCharacterEncoding(String env) throws UnsupportedEncodingException
	{
	}

	@Override
	public int getContentLength()
	{
		return 0;
	}

	@Override
	public long getContentLengthLong()
	{
		return 0;
	}

	@Override
	public String getContentType()
	{
		return null;
	}

	@Override
	public ServletInputStream getInputStream() throws IOException
	{
		return null;
	}

	@Override
	public String getParameter(String name)
	{
		String[] values = parametersMap.get(name);
		return values != null ? values[0] : null;
	}

	@Override
	public Enumeration<String> getParameterNames()
	{
		final Iterator<String> iterator = parametersMap.keySet().iterator();
		return new Enumeration<>()
		{
			@Override
			public boolean hasMoreElements()
			{
				return iterator.hasNext();
			}

			@Override
			public String nextElement()
			{
				return iterator.next();
			}
		};
	}

	@Override
	public String[] getParameterValues(String name)
	{
		return parametersMap.get(name);
	}

	@Override
	public Map<String, String[]> getParameterMap()
	{
		return parametersMap;
	}

	@Override
	public String getProtocol()
	{
		return "HTTP/1.1";
	}

	@Override
	public String getScheme()
	{
		return scheme;
	}

	@Override
	public String getServerName()
	{
		return serverName;
	}

	@Override
	public int getServerPort()
	{
		return serverPort;
	}

	/**
	 * @return the HTTP scheme of the handshake for the given WebSocket scheme
	 */
	private static String toHttpScheme(String scheme)
	{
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

	private static String toRequestUrl(String scheme, String serverName, int serverPort,
		String path)
	{
		if (serverName == null)
		{
			return path;
		}
		StringBuilder url = new StringBuilder(scheme).append("://").append(serverName);
		if (serverPort > 0 && serverPort != toServerPort(-1, scheme))
		{
			url.append(':').append(serverPort);
		}
		return url.append(path).toString();
	}

	private static URI parseHostHeader(String host)
	{
		if (Strings.isEmpty(host))
		{
			return null;
		}
		try
		{
			URI uri = new URI(null, host, null, null, null).parseServerAuthority();
			return uri.getHost() != null ? uri : null;
		}
		catch (URISyntaxException x)
		{
			return null;
		}
	}

	private static int toServerPort(int port, String scheme)
	{
		if (port != -1)
		{
			return port;
		}
		if ("https".equalsIgnoreCase(scheme))
		{
			return 443;
		}
		if ("http".equalsIgnoreCase(scheme))
		{
			return 80;
		}
		return 0;
	}

	@Override
	public BufferedReader getReader() throws IOException
	{
		return null;
	}

	@Override
	public String getRemoteAddr()
	{
		if (remoteAddress == null)
		{
			return null;
		}
		return remoteAddress.getAddress() != null ? remoteAddress.getAddress().getHostAddress()
			: remoteAddress.getHostString();
	}

	@Override
	public String getRemoteHost()
	{
		return remoteAddress != null ? remoteAddress.getHostString() : null;
	}

	@Override
	public void setAttribute(String name, Object o)
	{
	}

	@Override
	public void removeAttribute(String name)
	{
	}

	@Override
	public Locale getLocale()
	{
		return null;
	}

	@Override
	public Enumeration<Locale> getLocales()
	{
		return null;
	}

	@Override
	public boolean isSecure()
	{
		return "https".equals(scheme);
	}

	@Override
	public RequestDispatcher getRequestDispatcher(String path)
	{
		return null;
	}

	@Override
	public int getRemotePort()
	{
		return remoteAddress != null ? remoteAddress.getPort() : 0;
	}

	@Override
	public String getLocalName()
	{
		return null;
	}

	@Override
	public String getLocalAddr()
	{
		return null;
	}

	@Override
	public int getLocalPort()
	{
		return 0;
	}

	@Override
	public ServletContext getServletContext()
	{
		return null;
	}

	@Override
	public AsyncContext startAsync() throws IllegalStateException
	{
		return null;
	}

	@Override
	public AsyncContext startAsync(ServletRequest servletRequest, ServletResponse servletResponse) throws IllegalStateException
	{
		return null;
	}

	@Override
	public boolean isAsyncStarted()
	{
		return false;
	}

	@Override
	public boolean isAsyncSupported()
	{
		return false;
	}

	@Override
	public AsyncContext getAsyncContext()
	{
		return null;
	}

	@Override
	public DispatcherType getDispatcherType()
	{
		return null;
	}

	@Override
	public String getRequestId() {
		return requestId;
	}

	@Override
	public String getProtocolRequestId() {
		return null;
	}

	@Override
	public ServletConnection getServletConnection() {
		return null;
	}
}
