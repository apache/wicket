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
package org.apache.wicket.cdi;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicInteger;

import jakarta.enterprise.inject.spi.BeanManager;
import jakarta.inject.Inject;
import org.apache.wicket.cdi.testapp.ModelWithInjectedDependency;
import org.apache.wicket.cdi.testapp.TestConversationPage;
import org.apache.wicket.cdi.testapp.TestPage;
import org.apache.wicket.mock.MockApplication;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * @author jsarman
 */
class CdiConfigurationTest extends WicketCdiTestCase
{
	@Inject
	BeanManager beanManager;

	@Test
	void testApplicationScope()
	{
		configure(new CdiConfiguration());
		tester.startPage(TestPage.class);
		tester.assertLabel("appscope", "Test ok");
	}

	@Test
	void testUsesCdiJUnitConfiguration()
	{
		configure(new CdiConfiguration(beanManager));
		tester.startPage(TestPage.class);
		tester.assertLabel("appscope", "Test ok");
	}

	@Test
	void testUsesBeanManagerPassedToConstructor()
	{
		AtomicInteger calls = new AtomicInteger();
		configure(new CdiConfiguration(countingBeanManager("createCreationalContext", calls)));
		tester.startPage(TestPage.class);
		tester.assertLabel("appscope", "Test ok");
		assertTrue(calls.get() > 0);
	}

	@Test
	void testBeanManagerIsKeptPerApplication()
	{
		configure(new CdiConfiguration());
		tester.startPage(TestPage.class);

		AtomicInteger calls = new AtomicInteger();
		CdiWicketTester otherTester = newWicketTester(new MockApplication());
		try
		{
			new CdiConfiguration(countingBeanManager("createCreationalContext", calls)).configure(
				otherTester.getApplication());
			otherTester.startPage(TestPage.class);
			otherTester.assertLabel("appscope", "Test ok");
			assertTrue(calls.get() > 0);
		}
		finally
		{
			otherTester.destroy();
		}
	}

	@Test
	void testInjectionTargetsAreKeptPerApplication()
	{
		configure(new CdiConfiguration(beanManager));
		tester.startPage(TestPage.class);

		AtomicInteger calls = new AtomicInteger();
		BeanManager equalBeanManager = countingBeanManager("getInjectionTargetFactory", calls);
		assertEquals(equalBeanManager, beanManager);
		CdiWicketTester otherTester = newWicketTester(new MockApplication());
		try
		{
			new CdiConfiguration(equalBeanManager).configure(otherTester.getApplication());
			otherTester.startPage(TestPage.class);
			otherTester.assertLabel("appscope", "Test ok");
			assertTrue(calls.get() > 0);
		}
		finally
		{
			otherTester.destroy();
		}
	}

	@Test
	void testNullBeanManagerRejected()
	{
		assertThrows(IllegalArgumentException.class, () -> new CdiConfiguration(null));
	}

	@Test
	void testBeanManagerNotAvailableBeforeConfigure()
	{
		assertThrows(IllegalStateException.class, () -> new CdiConfiguration().getBeanManager());
	}

	@Test
	void testGetWithoutConfiguration()
	{
		assertThrows(IllegalStateException.class,
			() -> CdiConfiguration.get(tester.getApplication()));
	}

	@Test
	void testConversationScope()
	{
		configure(new CdiConfiguration());
		tester.startPage(TestConversationPage.class);
		for (int i = 0; i < 20; i++)
		{
			tester.assertCount(i);
			tester.clickLink("increment");
		}
	}

	@Test
	void testNotConfigured()
	{
		assertThrows(IllegalStateException.class, () -> {
			new ModelWithInjectedDependency();
		});

	}

	@Test
	void testConfigureTwice()
	{
		configure(new CdiConfiguration());

		assertThrows(Exception.class, () -> {
			new CdiConfiguration().configure(tester.getApplication());
		});

	}

	@Test
	void testApplicationLevelConfiguration()
	{
		CdiConfiguration config = new CdiConfiguration();
		for (ConversationPropagation cp : ConversationPropagation.values())
		{
			config.setPropagation(cp);
			assertEquals(cp, config.getPropagation());
		}
		configure(config);
	}

	private BeanManager countingBeanManager(String methodName, AtomicInteger calls)
	{
		return (BeanManager)Proxy.newProxyInstance(getClass().getClassLoader(),
			new Class<?>[] { BeanManager.class }, (proxy, method, args) -> {
				if (method.getName().equals(methodName))
				{
					calls.incrementAndGet();
				}
				try
				{
					return method.invoke(beanManager, args);
				}
				catch (InvocationTargetException e)
				{
					throw e.getCause();
				}
			});
	}
}
