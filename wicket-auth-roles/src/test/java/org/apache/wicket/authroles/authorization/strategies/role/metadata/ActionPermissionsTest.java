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
package org.apache.wicket.authroles.authorization.strategies.role.metadata;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;

import org.apache.wicket.Component;
import org.apache.wicket.authorization.Action;
import org.apache.wicket.authroles.authorization.strategies.role.Roles;
import org.apache.wicket.markup.html.WebMarkupContainer;
import org.apache.wicket.markup.html.basic.Label;
import org.apache.wicket.util.tester.WicketTester;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Test case for {@link ActionPermissions}.
 *
 * @author Eelco Hillenius
 */
class ActionPermissionsTest
{
	private WicketTester tester;

	private final ExecutorService executor = Executors.newSingleThreadExecutor();

	@BeforeEach
	void setUp() throws Exception
	{
		tester = new WicketTester();
	}

	@AfterEach
	void tearDown() throws Exception
	{
		executor.shutdownNow();
		tester.destroy();
	}

	/**
	 * Test adding roles.
	 *
	 * @throws Exception
	 */
	@Test
	void testAdd1() throws Exception
	{
		Component component = new Label("label");

		MetaDataRoleAuthorizationStrategy strategy = new MetaDataRoleAuthorizationStrategy(
			new Roles("ADMIN")::hasAnyRole);

		assertTrue(strategy.isActionAuthorized(component, Component.RENDER));

		MetaDataRoleAuthorizationStrategy.authorize(component, Component.RENDER, "USER");

		assertFalse(strategy.isActionAuthorized(component, Component.RENDER));

		MetaDataRoleAuthorizationStrategy.authorize(component, Component.RENDER, "ADMIN");

		assertTrue(strategy.isActionAuthorized(component, Component.RENDER));
	}

	@Test
	void unauthorizeWithoutEarlierPermissions()
	{
		ActionPermissions permissions = new ActionPermissions();
		assertNull(permissions.rolesFor(Action.ENABLE));

		permissions.unauthorize(Action.ENABLE, new Roles("ADMIN"));

		assertEquals(new Roles(MetaDataRoleAuthorizationStrategy.NO_ROLE),
			permissions.rolesFor(Action.ENABLE));
	}

	@Test
	void unauthorizeAllReplacesEarlierRoles()
	{
		ActionPermissions permissions = new ActionPermissions();
		permissions.authorize(Action.ENABLE, new Roles("ADMIN"));

		permissions.unauthorizeAll(Action.ENABLE);

		assertEquals(new Roles(MetaDataRoleAuthorizationStrategy.NO_ROLE),
			permissions.rolesFor(Action.ENABLE));
	}

	@Test
	void authorizeAllRemovesEarlierRoles()
	{
		ActionPermissions permissions = new ActionPermissions();
		permissions.authorize(Action.ENABLE, new Roles("ADMIN"));

		permissions.authorizeAll(Action.ENABLE);

		assertNull(permissions.rolesFor(Action.ENABLE));
	}

	/**
	 * A request may be checking the roles while they are changed.
	 */
	@Test
	void changesDoNotAffectRolesThatWereReturnedBefore()
	{
		ActionPermissions permissions = new ActionPermissions();
		permissions.authorize(Action.ENABLE, new Roles("ADMIN"));
		Roles admin = permissions.rolesFor(Action.ENABLE);

		permissions.authorize(Action.ENABLE, new Roles("USER"));
		Roles both = permissions.rolesFor(Action.ENABLE);
		permissions.unauthorize(Action.ENABLE, new Roles("ADMIN,USER"));

		assertEquals(new Roles("ADMIN"), admin);
		assertEquals(new Roles("ADMIN,USER"), both);
	}

	@Test
	void accessIsDeniedWhileAllRolesAreUnauthorized() throws Exception
	{
		MetaDataRoleAuthorizationStrategy strategy = new MetaDataRoleAuthorizationStrategy(
			new Roles("USER")::hasAnyRole);
		WebMarkupContainer component = new WebMarkupContainer("component");
		MetaDataRoleAuthorizationStrategy.authorize(component, Action.ENABLE, "ADMIN");

		CountDownLatch checking = new CountDownLatch(1);
		AtomicBoolean changing = new AtomicBoolean(true);
		Future<Boolean> allowed = inOtherThread(() -> {
			boolean authorized = false;
			while (changing.get() && !authorized)
			{
				authorized = strategy.isActionAuthorized(component, Action.ENABLE);
				checking.countDown();
			}
			return authorized;
		});
		checking.await();
		for (int i = 0; i < 200_000 && !allowed.isDone(); i++)
		{
			MetaDataRoleAuthorizationStrategy.unauthorizeAll(component, Action.ENABLE);
		}
		changing.set(false);

		assertFalse(allowed.get());
	}

	@Test
	void parallelChangesOfAnActionAreAllKept() throws Exception
	{
		for (int i = 0; i < 1000; i++)
		{
			ActionPermissions permissions = new ActionPermissions();
			CyclicBarrier start = new CyclicBarrier(2);
			Future<?> other = inOtherThread(() -> {
				start.await();
				permissions.authorize(Action.ENABLE, new Roles("ADMIN"));
				return null;
			});
			start.await();
			permissions.authorize(Action.ENABLE, new Roles("USER"));
			other.get();

			assertEquals(new Roles("ADMIN,USER"), permissions.rolesFor(Action.ENABLE));
		}
	}

	@Test
	void testAdd2() throws Exception
	{
		ActionPermissions permissions = new ActionPermissions();
		Action mambo = new Action("mambo");

		permissions.authorize(mambo, new Roles("jonathan"));
		permissions.authorize(mambo, new Roles("johan"));
		permissions.authorize(mambo, new Roles("maurice"));
		permissions.authorize(mambo, new Roles("eelco"));
		assertEquals(4, permissions.rolesFor(mambo).size());

		permissions.unauthorize(mambo, new Roles("maurice"));
		assertEquals(3, permissions.rolesFor(mambo).size());

		permissions.authorizeAll(mambo);
		assertNull(permissions.rolesFor(mambo));
	}

	@Test
	void testRemove1() throws Exception
	{
		ActionPermissions permissions = new ActionPermissions();
		Action mambo = new Action("mambo");

		assertNull(permissions.rolesFor(mambo));
		permissions.unauthorize(mambo, new Roles("maurice"));
		assertEquals(new Roles(MetaDataRoleAuthorizationStrategy.NO_ROLE),
			permissions.rolesFor(mambo));
	}

	@Test
	void unauthorizeComponentWithoutEarlierPermissions()
	{
		Label label = new Label("label", "text");
		MetaDataRoleAuthorizationStrategy strategy = new MetaDataRoleAuthorizationStrategy(
			new Roles("johan")::hasAnyRole);
		assertTrue(strategy.isActionAuthorized(label, Component.RENDER));

		MetaDataRoleAuthorizationStrategy.unauthorize(label, Component.RENDER, "johan");
		assertFalse(strategy.isActionAuthorized(label, Component.RENDER));

		MetaDataRoleAuthorizationStrategy.authorize(label, Component.RENDER, "johan");
		assertTrue(strategy.isActionAuthorized(label, Component.RENDER));
	}

	private <T> Future<T> inOtherThread(Callable<T> callable)
	{
		return executor.submit(callable);
	}
}
