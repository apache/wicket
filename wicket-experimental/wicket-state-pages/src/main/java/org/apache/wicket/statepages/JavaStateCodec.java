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

import java.io.Serializable;

import org.apache.wicket.Application;
import org.apache.wicket.WicketRuntimeException;
import org.apache.wicket.serialize.java.JavaSerializer;

/**
 * Encodes any serializable state with Java serialization. Like the page store itself, it must only
 * be given data that a client can't change.
 *
 * @since 12.0.0
 */
public class JavaStateCodec implements IStateCodec
{
	@Override
	public <S> byte[] encode(S state, Class<S> type)
	{
		if (!(state instanceof Serializable))
		{
			throw new WicketRuntimeException(type.getName() +
				" is not serializable, use another IStateCodec for such a state");
		}
		return toBytes(state);
	}

	@Override
	public <S> S decode(byte[] data, Class<S> type)
	{
		return type.cast(fromBytes(data));
	}

	static byte[] toBytes(Object object)
	{
		byte[] data = serializer().serialize(object);
		if (data == null)
		{
			throw new WicketRuntimeException("Could not serialize " + object.getClass().getName());
		}
		return data;
	}

	static Object fromBytes(byte[] data)
	{
		return serializer().deserialize(data);
	}

	private static JavaSerializer serializer()
	{
		return new JavaSerializer(Application.get().getApplicationKey());
	}
}
