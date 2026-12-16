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
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

import org.apache.wicket.Application;
import org.apache.wicket.Component;
import org.apache.wicket.csp.ContentSecurityPolicySettings;
import org.apache.wicket.islands.modules.IIslandModuleLoader;
import org.apache.wicket.islands.serializer.IIslandSerializer;
import org.apache.wicket.markup.ComponentTag;
import org.apache.wicket.markup.MarkupElement;
import org.apache.wicket.markup.MarkupException;
import org.apache.wicket.markup.MarkupStream;
import org.apache.wicket.markup.head.IHeaderResponse;
import org.apache.wicket.markup.head.MetaDataHeaderItem;
import org.apache.wicket.markup.parser.XmlTag.TagType;
import org.apache.wicket.model.IModel;
import org.apache.wicket.protocol.http.WebApplication;
import org.apache.wicket.request.Request;
import org.apache.wicket.request.cycle.RequestCycle;
import org.apache.wicket.request.mapper.parameter.PageParameters;
import org.apache.wicket.util.io.IClusterable;
import org.apache.wicket.util.lang.Args;

/**
 * What every island has, whatever component it is: its type and key, its calls and the behavior
 * receiving them, and the rendering of its host element.
 */
final class IslandSupport implements IClusterable
{
	private static final long serialVersionUID = 1L;

	private static final Pattern TYPE_PATTERN = Pattern.compile("[A-Za-z0-9_-]+");

	private static final int KEY_BYTES = 12;

	/**
	 * The name of the meta tag holding the page properties.
	 */
	static final String PAGE_PROPERTIES = "wicket-islands-page";

	private record Endpoint(Class<?> requestType, IslandCallHandler<Object, Object> handler)
		implements IClusterable
	{
	}

	/**
	 * A page-less endpoint the island calls, with the context of its handle and the handle last
	 * issued for it.
	 */
	private static final class Pageless implements IClusterable
	{
		private static final long serialVersionUID = 1L;

		private final String endpointId;

		private final IModel<? extends Serializable> context;

		private Serializable issuedFor;

		private String handle;

		private Pageless(String endpointId, IModel<? extends Serializable> context)
		{
			this.endpointId = endpointId;
			this.context = context;
		}

		private String handle()
		{
			if (context == null)
			{
				return null;
			}
			Serializable current = Args.notNull(context.getObject(), "context");
			IIslandHandleStore store = IslandSettings.get().getHandleStore();
			if (handle == null || !current.equals(issuedFor) ||
				store.resolve(endpointId, handle) == null)
			{
				handle = store.issue(endpointId, current);
				issuedFor = current;
			}
			return handle;
		}
	}

	private final String type;

	private final String key;

	private final Map<String, Endpoint> endpoints = new LinkedHashMap<>();

	private final Map<String, Pageless> pageless = new LinkedHashMap<>();

	private final IslandEndpointBehavior behavior = new IslandEndpointBehavior();

	private boolean globalStyles = true;

	IslandSupport(String type)
	{
		Args.notNull(type, "type");
		if (!TYPE_PATTERN.matcher(type).matches())
		{
			throw new IllegalArgumentException("Invalid island type '" + type +
				"': use letters, digits, '-' and '_'");
		}
		this.type = type;
		key = Application.get()
			.getSecuritySettings()
			.getRandomSupplier()
			.getRandomBase64(KEY_BYTES);
	}

	String getType()
	{
		return type;
	}

	String getKey()
	{
		return key;
	}

	IslandEndpointBehavior getBehavior()
	{
		return behavior;
	}

	boolean isGlobalStyles()
	{
		return globalStyles;
	}

	void setGlobalStyles(boolean globalStyles)
	{
		this.globalStyles = globalStyles;
	}

	@SuppressWarnings("unchecked")
	<Q, R> void addEndpoint(String name, Class<Q> requestType, Class<R> resultType,
		IslandCallHandler<Q, R> handler)
	{
		Args.notEmpty(name, "name");
		Args.notNull(requestType, "requestType");
		Args.notNull(resultType, "resultType");
		Args.notNull(handler, "handler");
		endpoints.put(name, new Endpoint(requestType, (IslandCallHandler<Object, Object>)handler));
	}

	void addPageless(String name, String endpointId, IModel<? extends Serializable> context)
	{
		Args.notEmpty(name, "name");
		Args.notEmpty(endpointId, "endpointId");
		if (IslandSettings.get().getPagelessEndpoints().get(endpointId) == null)
		{
			throw new IllegalArgumentException("No page-less endpoint is registered as '" +
				endpointId + "'");
		}
		pageless.put(name, new Pageless(endpointId, context));
	}

	boolean hasEndpoints()
	{
		return !endpoints.isEmpty();
	}

	static <Q> IslandCallHandler<Q, Void> withoutResult(IslandCallConsumer<Q> consumer)
	{
		Args.notNull(consumer, "handler");
		return (request, call) -> {
			consumer.handle(request, call);
			return null;
		};
	}

	Object invoke(String name, String payload, IslandCall call)
	{
		Endpoint endpoint = endpoints.get(name);
		if (endpoint == null)
		{
			throw new IslandCallRejectedException("Unknown call '" + name + "'.");
		}

		Object request = null;
		if (endpoint.requestType() != Void.class)
		{
			if (payload != null)
			{
				request = serializer().fromJson(payload, endpoint.requestType());
			}
			if (request == null)
			{
				throw new IslandCallRejectedException("The call has no payload.");
			}
		}
		return endpoint.handler().handle(request, call);
	}

	void onComponentTag(ComponentTag tag)
	{
		if (tag.isOpenClose())
		{
			tag.setType(TagType.OPEN);
		}
		tag.put(Island.ATTR_TYPE, type);
		tag.put(Island.ATTR_KEY, key);
		tag.put(Island.ATTR_PROTOCOL, Island.PROTOCOL);
		IIslandModuleLoader loader = IslandSettings.get().getModuleLoader(type);
		CharSequence build = loader.getBuildUrl(type);
		if (build != null)
		{
			tag.put(Island.ATTR_BUILD, build);
		}
		if (globalStyles && loader.hasGlobalStyles(type))
		{
			tag.put(Island.ATTR_GLOBAL_STYLES, "");
		}
	}

	/**
	 * Reads the body of the island's tag in the markup, which the root shows until the peer is
	 * mounted. It is plain HTML: an island has no children, so a tag Wicket would process is
	 * refused rather than dropped. The stream is left where it was.
	 */
	static CharSequence readPlaceholder(MarkupStream markupStream)
	{
		ComponentTag openTag = markupStream.getPreviousTag();
		if (!openTag.isOpen())
		{
			return "";
		}
		StringBuilder body = new StringBuilder();
		int start = markupStream.getCurrentIndex();
		try
		{
			for (MarkupElement element = markupStream.get(); element != null &&
				!element.closes(openTag); element = markupStream.next())
			{
				if (element instanceof ComponentTag tag)
				{
					throw new MarkupException(markupStream, "The body of island '" +
						openTag.getId() + "' is a placeholder of plain HTML, which Wicket does " +
						"not process: remove " + tag + " from it, or use an absolute URL in it.");
				}
				body.append(element.toCharSequence());
			}
		}
		finally
		{
			markupStream.setCurrentIndex(start);
		}
		return body;
	}

	/**
	 * @param props
	 *            the props
	 * @param form
	 *            the JSON of the form state, {@code null} for an island that is no form component
	 * @param placeholder
	 *            the markup the root shows until the peer is mounted, written as is
	 * @return the body of the host element after any markup of its own: the state and the root
	 */
	String renderState(Object props, String form, CharSequence placeholder)
	{
		IIslandSerializer serializer = serializer();
		String state = "{\"props\":" + serializer.toJson(props) + ",\"calls\":" +
			serializer.toJson(endpoints.keySet()) +
			(hasEndpoints() ? ",\"ajax\":" + serializer.toJson(behavior.renderAttributes()) : "") +
			",\"pageless\":" + serializer.toJson(renderPageless()) +
			(form != null ? ",\"form\":" + form : "") + "}";
		return "<script type=\"application/json\" " + Island.ATTR_STATE + ">" +
			IslandJson.escapeForScript(state) + "</script><div " + Island.ATTR_ROOT + ">" +
			placeholder + "</div>";
	}

	private Map<String, Map<String, String>> renderPageless()
	{
		Map<String, Map<String, String>> rendered = new LinkedHashMap<>();
		pageless.forEach((name, use) -> {
			PageParameters parameters = new PageParameters();
			parameters.set(0, use.endpointId);
			Map<String, String> call = new LinkedHashMap<>();
			call.put("url", RequestCycle.get()
				.urlFor(IslandSettings.get().getEndpointReference(), parameters)
				.toString());
			String handle = use.handle();
			if (handle != null)
			{
				call.put("handle", handle);
			}
			rendered.put(name, call);
		});
		return rendered;
	}

	void renderHead(Component component, IHeaderResponse response)
	{
		response.render(MetaDataHeaderItem.forMetaTag(PAGE_PROPERTIES,
			serializer().toJson(pageProperties(component))));
		ContentSecurityPolicySettings csp = WebApplication.get().getCspSettings();
		if (csp.isNonceEnabled())
		{
			response.render(new MetaDataHeaderItem(MetaDataHeaderItem.META_TAG)
				.addTagAttribute("property", "csp-nonce")
				.addTagAttribute("nonce", csp.getNonce(RequestCycle.get())));
		}
		IIslandModuleLoader loader = IslandSettings.get().getModuleLoader(type);
		if (globalStyles)
		{
			loader.renderGlobalStyles(type, response);
		}
		loader.renderHead(type, response);
	}

	/**
	 * The properties of the page, the same for every island on it, unless an island has a locale
	 * of its own.
	 */
	private static Map<String, Object> pageProperties(Component component)
	{
		Request request = RequestCycle.get().getRequest();
		Map<String, Object> properties = new LinkedHashMap<>();
		properties.put("contextPath", request.getContextPath());
		properties.put("filterPath", request.getFilterPath());
		properties.put("locale", component.getLocale().toLanguageTag());
		properties.put("development", Application.get().usesDevelopmentConfig());
		properties.putAll(IslandSettings.get().getPageProperties());
		return properties;
	}

	void detach()
	{
		pageless.values().forEach(use -> {
			if (use.context != null)
			{
				use.context.detach();
			}
		});
	}

	static IIslandSerializer serializer()
	{
		return IslandSettings.get().getSerializer();
	}
}
