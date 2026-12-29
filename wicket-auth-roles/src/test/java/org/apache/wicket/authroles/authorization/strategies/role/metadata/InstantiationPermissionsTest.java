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

import org.apache.wicket.Page;
import org.apache.wicket.ThreadContext;
import org.apache.wicket.authroles.authorization.strategies.role.IRoleCheckingStrategy;
import org.apache.wicket.authroles.authorization.strategies.role.Roles;
import org.apache.wicket.markup.html.WebPage;
import org.apache.wicket.util.tester.WicketTester;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Test case for {@link InstantiationPermissions}.
 * 
 * @author Eelco Hillenius
 */
class InstantiationPermissionsTest
{
	private final ExecutorService executor = Executors.newSingleThreadExecutor();

	private WicketTester tester;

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
		InstantiationPermissions permissions = new InstantiationPermissions();
		permissions.authorize(Page.class, new Roles("jonathan"));
		permissions.authorize(Page.class, new Roles("johan"));
		permissions.authorize(Page.class, new Roles("maurice"));
		permissions.authorize(Page.class, new Roles("eelco"));
		assertEquals(4, permissions.getRolesForComponentClass().get(Page.class).size());
		permissions.unauthorize(Page.class, new Roles("maurice"));
		assertEquals(3, permissions.getRolesForComponentClass().get(Page.class).size());
		permissions.authorizeAll(Page.class);
		assertNull(permissions.getRolesForComponentClass().get(Page.class));
	}

	/**
	 * Test removing roles.
	 * 
	 * @throws Exception
	 */
	@Test
	void testRemove1() throws Exception
	{
		InstantiationPermissions permissions = new InstantiationPermissions();
		assertNull(permissions.getRolesForComponentClass().get(Page.class));
		permissions.unauthorize(Page.class, new Roles("eelco"));
		assertEquals(new Roles(MetaDataRoleAuthorizationStrategy.NO_ROLE),
			permissions.getRolesForComponentClass().get(Page.class));
	}

	/**
	 * Test for issue <a href="http://issues.apache.org/jira/browse/WICKET-1152">WICKET-1152</a>.
	 * 
	 */
	@Test
	void testRemove2()
	{
		MetaDataRoleAuthorizationStrategy strategy = new MetaDataRoleAuthorizationStrategy(
			new IRoleCheckingStrategy()
			{
				@Override
				public boolean hasAnyRole(Roles roles)
				{
					return false;
				}
			});
		tester.getApplication().setMetaData(
			MetaDataRoleAuthorizationStrategy.INSTANTIATION_PERMISSIONS,
			new InstantiationPermissions());
		MetaDataRoleAuthorizationStrategy.unauthorize(Page.class, "martijn");
		assertFalse(strategy.isInstantiationAuthorized(Page.class));
	}

	/**
	 * Test consistency in behavior between authorizing a role for a class and then unauthorizing it
	 * with {@link #testRemove2()}.
	 */
	@Test
	void testRemove3()
	{
		MetaDataRoleAuthorizationStrategy strategy = new MetaDataRoleAuthorizationStrategy(
			new IRoleCheckingStrategy()
			{
				@Override
				public boolean hasAnyRole(Roles roles)
				{
					return false;
				}
			});
		tester.getApplication().setMetaData(
			MetaDataRoleAuthorizationStrategy.INSTANTIATION_PERMISSIONS,
			new InstantiationPermissions());
		MetaDataRoleAuthorizationStrategy.authorize(Page.class, "martijn");
		MetaDataRoleAuthorizationStrategy.unauthorize(Page.class, "martijn");
		assertFalse(strategy.isInstantiationAuthorized(Page.class));
	}

	/**
	 * Unauthorizing a role denies access also when nothing was authorized in the application before.
	 */
	@Test
	void unauthorizeWithoutEarlierPermissions()
	{
		MetaDataRoleAuthorizationStrategy strategy = new MetaDataRoleAuthorizationStrategy(
			new Roles("martijn")::hasAnyRole);
		assertTrue(strategy.isInstantiationAuthorized(Page.class));
		MetaDataRoleAuthorizationStrategy.unauthorize(Page.class, "martijn");
		assertFalse(strategy.isInstantiationAuthorized(Page.class));
	}

	@Test
	void unauthorizeAllReplacesEarlierRoles()
	{
		MetaDataRoleAuthorizationStrategy.authorize(Page.class, "ADMIN");
		MetaDataRoleAuthorizationStrategy.unauthorizeAll(Page.class);

		assertEquals(new Roles(MetaDataRoleAuthorizationStrategy.NO_ROLE),
			tester.getApplication()
				.getMetaData(MetaDataRoleAuthorizationStrategy.INSTANTIATION_PERMISSIONS)
				.authorizedRoles(Page.class));
	}

	/**
	 * A request may be checking the roles while they are changed.
	 */
	@Test
	void changesDoNotAffectRolesThatWereReturnedBefore()
	{
		InstantiationPermissions permissions = new InstantiationPermissions();
		permissions.authorize(Page.class, new Roles("ADMIN"));
		Roles admin = permissions.authorizedRoles(Page.class);

		permissions.authorize(Page.class, new Roles("USER"));
		Roles both = permissions.authorizedRoles(Page.class);
		permissions.unauthorize(Page.class, new Roles("ADMIN,USER"));

		assertEquals(new Roles("ADMIN"), admin);
		assertEquals(new Roles("ADMIN,USER"), both);
	}

	@Test
	void accessIsDeniedWhileTheLastRoleIsUnauthorized() throws Exception
	{
		assertDeniedDuring(() -> {
			MetaDataRoleAuthorizationStrategy.authorize(Page.class, "ADMIN");
			MetaDataRoleAuthorizationStrategy.unauthorize(Page.class,
				"ADMIN," + MetaDataRoleAuthorizationStrategy.NO_ROLE);
		});
	}

	@Test
	void accessIsDeniedWhileAllRolesAreUnauthorized() throws Exception
	{
		assertDeniedDuring(() -> MetaDataRoleAuthorizationStrategy.unauthorizeAll(Page.class));
	}

	private void assertDeniedDuring(Runnable change) throws Exception
	{
		MetaDataRoleAuthorizationStrategy strategy = new MetaDataRoleAuthorizationStrategy(
			new Roles("USER")::hasAnyRole);
		MetaDataRoleAuthorizationStrategy.authorize(Page.class, "ADMIN");

		CountDownLatch checking = new CountDownLatch(1);
		AtomicBoolean changing = new AtomicBoolean(true);
		Future<Boolean> allowed = inOtherThread(() -> {
			boolean authorized = false;
			while (changing.get() && !authorized)
			{
				authorized = strategy.isInstantiationAuthorized(Page.class);
				checking.countDown();
			}
			return authorized;
		});
		checking.await();
		for (int i = 0; i < 200_000 && !allowed.isDone(); i++)
		{
			change.run();
		}
		changing.set(false);

		assertFalse(allowed.get());
	}

	@Test
	void parallelChangesOfAClassAreAllKept() throws Exception
	{
		for (int i = 0; i < 1000; i++)
		{
			InstantiationPermissions permissions = new InstantiationPermissions();
			CyclicBarrier start = new CyclicBarrier(2);
			Future<?> other = inOtherThread(() -> {
				start.await();
				permissions.authorize(Page.class, new Roles("ADMIN"));
				return null;
			});
			start.await();
			permissions.authorize(Page.class, new Roles("USER"));
			other.get();

			assertEquals(new Roles("ADMIN,USER"), permissions.authorizedRoles(Page.class));
		}
	}

	/**
	 * The first change of an application creates the permissions.
	 */
	@Test
	void parallelFirstChangesAreAllKept() throws Exception
	{
		MetaDataRoleAuthorizationStrategy strategy = new MetaDataRoleAuthorizationStrategy(
			new Roles("USER")::hasAnyRole);
		for (int i = 0; i < 1000; i++)
		{
			tester.getApplication()
				.setMetaData(MetaDataRoleAuthorizationStrategy.INSTANTIATION_PERMISSIONS, null);

			CyclicBarrier start = new CyclicBarrier(2);
			Future<?> other = inOtherThread(() -> {
				start.await();
				MetaDataRoleAuthorizationStrategy.authorize(WebPage.class, "ADMIN");
				return null;
			});
			start.await();
			MetaDataRoleAuthorizationStrategy.authorize(Page.class, "ADMIN");
			other.get();

			assertFalse(strategy.isInstantiationAuthorized(WebPage.class));
			assertFalse(strategy.isInstantiationAuthorized(Page.class));
		}
	}

	private <T> Future<T> inOtherThread(Callable<T> callable)
	{
		return executor.submit(() -> {
			ThreadContext.setApplication(tester.getApplication());
			return callable.call();
		});
	}
}
