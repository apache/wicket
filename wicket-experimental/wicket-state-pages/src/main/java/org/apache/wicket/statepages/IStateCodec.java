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
package org.apache.wicket.statepages;

/**
 * Turns the state of a {@link StatePage} into bytes and back.
 *
 * @see StatePages#setStateCodec(org.apache.wicket.Application, IStateCodec)
 * @since 12.0.0
 */
public interface IStateCodec
{
	/**
	 * @param state
	 *            the state to encode, never <code>null</code>
	 * @param type
	 *            the type the page declares for its state
	 * @param <S>
	 *            the type of the state
	 * @return the encoded state
	 */
	<S> byte[] encode(S state, Class<S> type);

	/**
	 * @param data
	 *            what {@link #encode(Object, Class)} returned
	 * @param type
	 *            the type the page declares for its state
	 * @param <S>
	 *            the type of the state
	 * @return the state
	 */
	<S> S decode(byte[] data, Class<S> type);
}
