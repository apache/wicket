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
package org.apache.wicket.islands;

import org.apache.wicket.util.io.IClusterable;

/**
 * Handles an island call that returns a result.
 *
 * @param <Q>
 *            the request type
 * @param <R>
 *            the result type
 * @since 10.13.0
 */
@FunctionalInterface
public interface IslandCallHandler<Q, R> extends IClusterable
{
	/**
	 * @param request
	 *            the request, deserialized from untrusted client input
	 * @param call
	 *            the call's context
	 * @return the result for the client
	 */
	R handle(Q request, IslandCall call);
}
