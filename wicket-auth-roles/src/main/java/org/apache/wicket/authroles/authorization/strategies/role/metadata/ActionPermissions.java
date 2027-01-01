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

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.apache.wicket.authorization.Action;
import org.apache.wicket.authroles.authorization.strategies.role.Roles;
import org.apache.wicket.util.io.IClusterable;

/**
 * For each Action, holds a set of roles that can perform that action. Roles can be granted access
 * to a given action via authorize(Action, String role) and denied access via unauthorize(Action,
 * String role). All permissions can be removed for a given action via authorizeAll(Action), and
 * all roles can be denied a given action via unauthorizeAll(Action).
 *
 * @author Eelco Hillenius
 * @author Jonathan Locke
 */
public final class ActionPermissions implements IClusterable
{
	private static final long serialVersionUID = 1L;

	/** Map from an action to a set of role strings */
	private final Map<Action, Roles> rolesForAction = new ConcurrentHashMap<>();

	/**
	 * Gives permission for the given roles to perform the given action
	 *
	 * @param action
	 *            The action
	 * @param rolesToAdd
	 *            The roles
	 */
	public final void authorize(final Action action, final Roles rolesToAdd)
	{
		if (action == null)
		{
			throw new IllegalArgumentException("Argument action cannot be null");
		}

		if (rolesToAdd == null)
		{
			throw new IllegalArgumentException("Argument rolesToAdd cannot be null");
		}

		rolesForAction.compute(action, (key, roles) -> {
			Roles newRoles = roles == null ? new Roles() : new Roles(roles);
			newRoles.addAll(rolesToAdd);
			return newRoles;
		});
	}

	/**
	 * Allows all users to perform the given action, regardless of roles
	 *
	 * @param action
	 *            The action
	 */
	public final void authorizeAll(final Action action)
	{
		if (action == null)
		{
			throw new IllegalArgumentException("Argument action cannot be null");
		}

		rolesForAction.remove(action);
	}

	/**
	 * Gets the roles that are allowed to perform the given action. If no roles are returned, this
	 * means that all users may perform the action.
	 *
	 * @param action
	 *            The action
	 * @return The roles that are allowed to perform the given action
	 */
	public final Roles rolesFor(final Action action)
	{
		return rolesForAction.get(action);
	}

	/**
	 * Denies permission for the given roles to perform the given action
	 *
	 * @param action
	 *            The action
	 * @param rolesToRemove
	 *            The roles
	 */
	public final void unauthorize(final Action action, final Roles rolesToRemove)
	{
		if (action == null)
		{
			throw new IllegalArgumentException("Argument action cannot be null");
		}

		if (rolesToRemove == null)
		{
			throw new IllegalArgumentException("Argument rolesToRemove cannot be null");
		}

		rolesForAction.compute(action, (key, roles) -> {
			Roles newRoles = roles == null ? new Roles() : new Roles(roles);
			newRoles.removeAll(rolesToRemove);
			if (newRoles.size() == 0)
			{
				newRoles.add(MetaDataRoleAuthorizationStrategy.NO_ROLE);
			}
			return newRoles;
		});
	}

	/**
	 * Denies all roles permission to perform the given action
	 *
	 * @param action
	 *            The action
	 */
	public final void unauthorizeAll(final Action action)
	{
		if (action == null)
		{
			throw new IllegalArgumentException("Argument action cannot be null");
		}

		rolesForAction.put(action, new Roles(MetaDataRoleAuthorizationStrategy.NO_ROLE));
	}
}
