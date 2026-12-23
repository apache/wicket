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
package org.apache.wicket.examples.islands.angular;

import org.apache.wicket.Page;
import org.apache.wicket.csp.CSPDirective;
import org.apache.wicket.examples.WicketExampleApplication;
import org.apache.wicket.islands.IPagelessAuthorization;
import org.apache.wicket.islands.IslandBuild;
import org.apache.wicket.islands.IslandSettings;

/**
 * The Angular Rooms example: two screens of an Angular CLI application as Wicket pages, and an
 * Angular Material date range picker as a form island in a Wicket dialog.
 * <p>
 * The Angular application is built by the Angular CLI with the Wicket Islands builder, next to
 * the Vite build of the other island examples, and added as a build of its own. To work on it
 * with live reload, run <code>npm start</code> in <code>src/main/angular</code> and run the
 * examples in development mode with
 * <code>-Dwicket.islands.angularDevServer=http://localhost:4200</code>.
 */
public class AngularRoomsApplication extends WicketExampleApplication
{
	/**
	 * The system property naming the URL of a running Angular dev server.
	 */
	public static final String DEV_SERVER_PROPERTY = "wicket.islands.angularDevServer";

	@Override
	public Class<? extends Page> getHomePage()
	{
		return RoomsPage.class;
	}

	@Override
	protected void init()
	{
		super.init();

		mountPage("rooms", RoomEditPage.class);
		mountPage("bookings", BookingsPage.class);

		IslandSettings islands = IslandSettings.install(this);
		islands.getPagelessEndpoints()
			.register("rooms", Void.class, new RoomsEndpoint(), IPagelessAuthorization.PERMIT_ALL);
		IslandBuild angular = islands.addBuild("angular",
			"META-INF/wicket-islands-angular/browser");
		getPageCspSettings().blocking()
			.add(CSPDirective.TRUSTED_TYPES, "angular", "angular#bundler");

		String devServer = System.getProperty(DEV_SERVER_PROPERTY);
		if (devServer != null && usesDevelopmentConfig())
		{
			angular.setDevServerUrl(devServer);
			getPageCspSettings().blocking()
				.add(CSPDirective.CONNECT_SRC, devServer, devServer.replaceFirst("^http", "ws"));
		}
	}
}
