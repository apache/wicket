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

import org.apache.wicket.Application;
import org.apache.wicket.IApplicationListener;

import com.codahale.metrics.MetricRegistry;
import com.codahale.metrics.jmx.JmxReporter;

/**
 * Settings to configure wicket metrics
 * 
 * @author Tobias Soloschenko
 *
 */
public class WicketMetricsSettings
{

	private boolean enabled = true;

	private String prefix = "application/";

	private JmxReporter reporter = null;
	private final IApplicationListener jmxReporterCleaner = new IApplicationListener()
	{
		@Override
		public void onBeforeDestroyed(Application application)
		{
			stopJmxReporter();
		}
	};

	/**
	 * If the metrics should be enabled
	 * 
	 * @param enabled
	 *            if the metrics should be enabled
	 */
	public void setEnabled(boolean enabled)
	{
		this.enabled = enabled;
	}

	/**
	 * If the wicket metrics are enabled
	 * 
	 * @return if the wicket metrics are enabled
	 */
	public boolean isEnabled()
	{
		return enabled;
	}

	/**
	 * Gets the prefix.
	 * 
	 * @return the prefix
	 */
	public String getPrefix()
	{
		return prefix;
	}

	/**
	 * Sets the prefix to be used for the statistics
	 * 
	 * @param prefix
	 *            the prefix to be used
	 */
	public void setPrefix(String prefix)
	{
		if (!prefix.endsWith("/"))
		{
			prefix = prefix + "/";
		}
		this.prefix = prefix;
	}

	/**
	 * Starts the jmx reporter.
	 * The reporter is stopped automatically when the application is destroyed
	 */
	public synchronized void startJmxReporter()
	{
		if (reporter == null)
		{
			MetricRegistry metricRegistry = WicketMetrics.getMetricRegistry();
			reporter = JmxReporter.forRegistry(metricRegistry).build();
			reporter.start();
			Application.get(WicketMetrics.getFilterName()).getApplicationListeners()
				.add(jmxReporterCleaner);
		}
	}

	/**
	 * Stops the jmx reporter
	 */
	public synchronized void stopJmxReporter()
	{
		if (reporter != null)
		{
			reporter.stop();
			reporter = null;
			Application application = Application.get(WicketMetrics.getFilterName());
			if (application != null)
			{
				application.getApplicationListeners().remove(jmxReporterCleaner);
			}
		}
	}
}
