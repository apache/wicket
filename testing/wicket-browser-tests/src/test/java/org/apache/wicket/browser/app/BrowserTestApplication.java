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
package org.apache.wicket.browser.app;

import java.util.Base64;
import java.util.Set;

import org.apache.wicket.Page;
import org.apache.wicket.RestartResponseAtInterceptPageException;
import org.apache.wicket.RuntimeConfigurationType;
import org.apache.wicket.Session;
import org.apache.wicket.ajax.WicketAjaxResourceReference;
import org.apache.wicket.authorization.IAuthorizationStrategy;
import org.apache.wicket.protocol.http.WebApplication;
import org.apache.wicket.request.Request;
import org.apache.wicket.request.Response;
import org.apache.wicket.request.component.IRequestableComponent;
import org.apache.wicket.request.resource.ByteArrayResource;
import org.apache.wicket.request.resource.IResource;
import org.apache.wicket.request.resource.SharedResourceReference;

/**
 * The application the tests run against, with the resource isolation Wicket configures by default.
 * <p>
 * {@link SecurePage} and {@link SecureSocketPage} need the visitor to sign in on the
 * {@link LoginPage} first, which sends them on to where they were going, the way
 * {@code AuthenticatedWebApplication} does.
 */
public class BrowserTestApplication extends WebApplication
{
	private static final Set<Class<?>> PROTECTED = Set.of(SecurePage.class,
		SecureSocketPage.class);

	private static final byte[] GIF = Base64.getDecoder()
		.decode("R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7");

	private final boolean vanilla;

	private final boolean isolation;

	/**
	 * @param vanilla
	 *            whether to use the Ajax engine without jQuery
	 * @param isolation
	 *            whether resource isolation is enabled
	 */
	public BrowserTestApplication(boolean vanilla, boolean isolation)
	{
		this.vanilla = vanilla;
		this.isolation = isolation;
	}

	@Override
	public Class<? extends Page> getHomePage()
	{
		return SocketPage.class;
	}

	@Override
	public RuntimeConfigurationType getConfigurationType()
	{
		return RuntimeConfigurationType.DEPLOYMENT;
	}

	@Override
	public Session newSession(Request request, Response response)
	{
		return new SignInSession(request);
	}

	@Override
	protected void init()
	{
		super.init();

		if (vanilla)
		{
			getJavaScriptLibrarySettings().setWicketAjaxReference(
				WicketAjaxResourceReference.get());
		}
		getSecuritySettings().getResourceIsolationConfiguration().setEnabled(isolation);
		getSecuritySettings().setAuthorizationStrategy(
			new IAuthorizationStrategy.AllowAllAuthorizationStrategy()
			{
				@Override
				public <T extends IRequestableComponent> boolean isInstantiationAuthorized(
					Class<T> componentClass)
				{
					if (PROTECTED.contains(componentClass) &&
						!((SignInSession)Session.get()).isSignedIn())
					{
						throw new RestartResponseAtInterceptPageException(LoginPage.class);
					}
					return true;
				}
			});

		mountPage("socket", SocketPage.class);
		mountPage("listener", ListenerPage.class);
		mountPage("stateless-ajax", StatelessAjaxPage.class);
		mountPage("secure", SecurePage.class);
		mountPage("secure-socket", SecureSocketPage.class);
		mountPage("login", LoginPage.class);
		mountPage("update", UpdatePage.class);
		mountPage("resource-socket", ResourceSocketPage.class);
		getSharedResources().add(ResourceSocketPage.RESOURCE,
			new ResourceSocketPage.ScriptResource());
		mountImage("image", new ByteArrayResource("image/gif", GIF));
		mountImage("shared-image", new ByteArrayResource("image/gif", GIF)
		{
			@Override
			protected ResourceResponse newResourceResponse(Attributes attributes)
			{
				ResourceResponse response = super.newResourceResponse(attributes);
				response.getHeaders().setHeader("Cross-Origin-Resource-Policy", "cross-origin");
				return response;
			}
		});
	}

	private void mountImage(String name, IResource image)
	{
		getSharedResources().add(name, image);
		mountResource(name, new SharedResourceReference(name));
	}
}
