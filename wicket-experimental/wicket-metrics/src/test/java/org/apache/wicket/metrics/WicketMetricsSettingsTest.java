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
package org.apache.wicket.metrics;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.management.ManagementFactory;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import javax.management.MalformedObjectNameException;
import javax.management.ObjectName;

import org.apache.wicket.util.tester.WicketTester;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Starting and stopping the JMX reporter of {@link WicketMetricsSettings}.
 */
class WicketMetricsSettingsTest
{
	private WicketTester tester;

	private String counterName;

	@BeforeEach
	void before()
	{
		tester = new WicketTester();
		WicketMetrics.setFilterName(tester.getApplication().getApplicationKey());
		counterName = "counter-" + UUID.randomUUID();
	}

	@AfterEach
	void after()
	{
		if (tester != null)
		{
			tester.destroy();
		}
		WicketMetrics.setFilterName(null);
	}

	@Test
	void stopUnregistersTheMBeansOfTheStartedReporter() throws Exception
	{
		WicketMetrics.getSettings().startJmxReporter();
		WicketMetrics.getMetricRegistry().counter(counterName);
		assertTrue(isRegistered(counterName));

		WicketMetrics.getSettings().stopJmxReporter();

		assertFalse(isRegistered(counterName));
	}

	@Test
	void startingTwiceIsStoppedByOneStop() throws Exception
	{
		WicketMetrics.getSettings().startJmxReporter();
		WicketMetrics.getSettings().startJmxReporter();
		WicketMetrics.getMetricRegistry().counter(counterName);

		WicketMetrics.getSettings().stopJmxReporter();

		assertFalse(isRegistered(counterName));
	}

	@Test
	void destroyingTheApplicationStopsTheReporter() throws Exception
	{
		WicketMetrics.getSettings().startJmxReporter();
		WicketMetrics.getMetricRegistry().counter(counterName);
		assertTrue(isRegistered(counterName));

		destroyApplication();

		assertFalse(isRegistered(counterName));
	}

	@Test
	void destroyingTheApplicationStopsAReporterStartedWithoutABoundApplication()
		throws Exception
	{
		WicketMetricsSettings settings = WicketMetrics.getSettings();
		AtomicReference<Throwable> failure = new AtomicReference<>();
		Thread thread = new Thread(() -> {
			try
			{
				settings.startJmxReporter();
			}
			catch (Throwable t)
			{
				failure.set(t);
			}
		});
		thread.start();
		thread.join();
		if (failure.get() != null)
		{
			throw new AssertionError(failure.get());
		}
		WicketMetrics.getMetricRegistry().counter(counterName);
		assertTrue(isRegistered(counterName));

		destroyApplication();

		assertFalse(isRegistered(counterName));
	}

	@Test
	void reporterCanBeStartedAgainAfterStop() throws Exception
	{
		WicketMetrics.getSettings().startJmxReporter();
		WicketMetrics.getSettings().stopJmxReporter();
		WicketMetrics.getSettings().startJmxReporter();
		WicketMetrics.getMetricRegistry().counter(counterName);
		assertTrue(isRegistered(counterName));

		destroyApplication();

		assertFalse(isRegistered(counterName));
	}

	private void destroyApplication()
	{
		tester.destroy();
		tester = null;
	}

	private static boolean isRegistered(String metricName) throws MalformedObjectNameException
	{
		return !ManagementFactory.getPlatformMBeanServer()
			.queryNames(new ObjectName("metrics:name=" + metricName + ",*"), null)
			.isEmpty();
	}
}
