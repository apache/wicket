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

import java.util.Set;

import jakarta.servlet.ServletContainerInitializer;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;
import jakarta.servlet.annotation.HandlesTypes;
import jakarta.websocket.DeploymentException;
import jakarta.websocket.Endpoint;
import jakarta.websocket.server.ServerContainer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Deploys {@link WicketEndpoint} in a web application whose servlet container scans the jar of
 * this class, as a container scans the jars in {@code WEB-INF/lib} of a web application archive:
 * once the application is initialized, a {@link WicketServerEndpointConfig} is added to the
 * application's {@link ServerContainer}.
 * <p>
 * The endpoint is added programmatically rather than through a
 * {@link jakarta.websocket.server.ServerApplicationConfig}, so the container deploys the
 * endpoints of the application itself as it finds them, and respects a
 * {@link jakarta.websocket.server.ServerApplicationConfig} of the application.
 * <p>
 * A container that does not scan this jar leaves the deployment to the application: it adds a
 * {@link WicketServerEndpointConfig} to the {@link ServerContainer} itself. That goes for the
 * embedded container of Spring Boot and for an embedded Jetty without annotation scanning, but not
 * for an embedded Tomcat with a web application added by {@code Tomcat#addWebapp}, which scans its
 * class path. Only one endpoint can be deployed at a path, so an application whose container scans
 * this jar must not add one too: it fails to start.
 *
 * @since 12.0.0
 */
@HandlesTypes(Endpoint.class)
public class WicketEndpointInitializer implements ServletContainerInitializer
{
	private static final Logger LOG = LoggerFactory.getLogger(WicketEndpointInitializer.class);

	@Override
	public void onStartup(Set<Class<?>> classes, ServletContext servletContext)
	{
		if (classes != null && classes.contains(WicketEndpoint.class))
		{
			// the container's own WebSocket initializer may run after this one
			servletContext.addListener(new EndpointDeployer());
		}
	}

	private static class EndpointDeployer implements ServletContextListener
	{
		@Override
		public void contextInitialized(ServletContextEvent event)
		{
			ServerContainer container = (ServerContainer)event.getServletContext()
				.getAttribute(ServerContainer.class.getName());
			if (container == null)
			{
				LOG.debug("The servlet container offers no WebSocket ServerContainer, " +
					"{} is not deployed", WicketEndpoint.class.getName());
				return;
			}

			try
			{
				container.addEndpoint(new WicketServerEndpointConfig());
			}
			catch (DeploymentException e)
			{
				// the container may have dropped all WebSocket endpoints of the application
				throw new IllegalStateException(WicketEndpoint.class.getName() +
					" could not be deployed at " +
					WicketServerEndpointConfig.WICKET_WEB_SOCKET_PATH +
					". If the application adds a WicketServerEndpointConfig itself, remove that: " +
					"this container scans the jar of Wicket, so " +
					WicketEndpointInitializer.class.getName() + " adds it.", e);
			}
		}
	}
}
