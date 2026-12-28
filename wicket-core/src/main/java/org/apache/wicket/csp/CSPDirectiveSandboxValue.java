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
package org.apache.wicket.csp;

import org.apache.wicket.request.cycle.RequestCycle;

/**
 * An enum representing the only possible values for the sandbox directive: the tokens of the
 * {@code sandbox} attribute of an {@code iframe}, and {@link #EMPTY} for a sandbox that allows none
 * of them.
 *
 * @see CSPHeaderConfiguration#sandbox(CSPDirectiveSandboxValue...)
 */
public enum CSPDirectiveSandboxValue implements CSPRenderable
{
	/** @since 12.0.0 */
	ALLOW_DOWNLOADS("allow-downloads"),
	ALLOW_FORMS("allow-forms"),
	/** @since 12.0.0 */
	ALLOW_MODALS("allow-modals"),
	/** @since 12.0.0 */
	ALLOW_ORIENTATION_LOCK("allow-orientation-lock"),
	/** @since 12.0.0 */
	ALLOW_POINTER_LOCK("allow-pointer-lock"),
	/** @since 12.0.0 */
	ALLOW_POPUPS("allow-popups"),
	/** @since 12.0.0 */
	ALLOW_POPUPS_TO_ESCAPE_SANDBOX("allow-popups-to-escape-sandbox"),
	/** @since 12.0.0 */
	ALLOW_PRESENTATION("allow-presentation"),
	ALLOW_SAME_ORIGIN("allow-same-origin"),
	ALLOW_SCRIPTS("allow-scripts"),
	ALLOW_TOP_NAVIGATION("allow-top-navigation"),
	/** @since 12.0.0 */
	ALLOW_TOP_NAVIGATION_BY_USER_ACTIVATION("allow-top-navigation-by-user-activation"),
	/** @since 12.0.0 */
	ALLOW_TOP_NAVIGATION_TO_CUSTOM_PROTOCOLS("allow-top-navigation-to-custom-protocols"),
	EMPTY("");

	private final String value;

	CSPDirectiveSandboxValue(String value)
	{
		this.value = value;
	}

	public String getValue()
	{
		return value;
	}

	@Override
	public String render(ContentSecurityPolicySettings<?> settings, RequestCycle cycle)
	{
		return value;
	}
}
