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
package org.apache.wicket.dbsc;

import org.apache.wicket.MetaDataKey;
import org.apache.wicket.core.request.handler.RenderPageRequestHandler;
import org.apache.wicket.request.IRequestHandler;
import org.apache.wicket.request.IRequestHandlerDelegate;
import org.apache.wicket.request.cycle.IRequestCycleListener;
import org.apache.wicket.request.cycle.RequestCycle;
import org.apache.wicket.request.handler.resource.ResourceReferenceRequestHandler;

/**
 * Checks the bound cookie once per request, before the first request handler runs. The two
 * endpoints are left out: a registration comes before there is any bound cookie, and the browser
 * calls the refresh endpoint precisely because the cookie has expired.
 */
final class BoundCredentialCheck implements IRequestCycleListener
{
	// Null when mapping the URL failed.
	private static final MetaDataKey<IRequestHandler> MAPPED_HANDLER = new MetaDataKey<>()
	{
		private static final long serialVersionUID = 1L;
	};

	// Null before the first handler is checked; true if that is the mapped one and renders a page.
	private static final MetaDataKey<Boolean> PAGE_RENDER = new MetaDataKey<>()
	{
		private static final long serialVersionUID = 1L;
	};

	private final DeviceBoundSessions deviceBoundSessions;

	BoundCredentialCheck(DeviceBoundSessions deviceBoundSessions)
	{
		this.deviceBoundSessions = deviceBoundSessions;
	}

	@Override
	public void onBeginRequest(RequestCycle cycle)
	{
		// the resource isolation listener runs before this one and may replace the handler
		cycle.getListeners().addFirst(new IRequestCycleListener()
		{
			@Override
			public void onRequestHandlerResolved(RequestCycle cycle, IRequestHandler handler)
			{
				cycle.setMetaData(MAPPED_HANDLER, handler);
				cycle.getListeners().remove(this);
				// check before the isolation listener creates the page of a listener URL
				if (!(unwrap(handler) instanceof RenderPageRequestHandler))
				{
					BoundCredentialCheck.this.onRequestHandlerResolved(cycle, handler);
				}
			}

			@Override
			public void onExceptionRequestHandlerResolved(RequestCycle cycle,
				IRequestHandler handler, Exception exception)
			{
				cycle.getListeners().remove(this);
			}
		});
	}

	@Override
	public void onRequestHandlerResolved(RequestCycle cycle, IRequestHandler handler)
	{
		if (cycle.getMetaData(PAGE_RENDER) != null)
		{
			return;
		}
		boolean mapped = handler == cycle.getMetaData(MAPPED_HANDLER);
		handler = unwrap(handler);
		cycle.setMetaData(PAGE_RENDER, mapped && handler instanceof RenderPageRequestHandler);
		if (handler instanceof ResourceReferenceRequestHandler resource &&
			resource.getResourceReference() instanceof EndpointReference)
		{
			return;
		}
		deviceBoundSessions.checkCredential(cycle);
	}

	static boolean isPageRender(RequestCycle cycle)
	{
		return Boolean.TRUE.equals(cycle.getMetaData(PAGE_RENDER));
	}

	private static IRequestHandler unwrap(IRequestHandler handler)
	{
		while (handler instanceof IRequestHandlerDelegate delegate)
		{
			handler = delegate.getDelegateHandler();
		}
		return handler;
	}
}
