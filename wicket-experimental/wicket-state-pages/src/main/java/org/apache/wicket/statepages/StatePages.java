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

import org.apache.wicket.Application;
import org.apache.wicket.MetaDataKey;
import org.apache.wicket.util.lang.Args;

/**
 * The settings of the {@link StatePage}s of an application.
 *
 * @since 12.0.0
 */
public final class StatePages
{
	private static final MetaDataKey<IStateCodec> CODEC = new MetaDataKey<>()
	{
		private static final long serialVersionUID = 1L;
	};

	private static final IStateCodec DEFAULT_CODEC = new JavaStateCodec();

	private StatePages()
	{
	}

	/**
	 * Sets how the states are encoded. Pages stored with another codec can't be read anymore.
	 *
	 * @param application
	 *            the application
	 * @param codec
	 *            the codec, a {@link JavaStateCodec} by default
	 */
	public static void setStateCodec(Application application, IStateCodec codec)
	{
		application.setMetaData(CODEC, Args.notNull(codec, "codec"));
	}

	static IStateCodec getStateCodec()
	{
		IStateCodec codec = Application.get().getMetaData(CODEC);
		return codec == null ? DEFAULT_CODEC : codec;
	}
}
