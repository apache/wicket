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

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.Serializable;
import java.util.LinkedHashMap;
import java.util.Map;

import org.apache.wicket.Application;
import org.apache.wicket.WicketRuntimeException;
import org.apache.wicket.core.util.lang.WicketObjects;
import org.apache.wicket.request.mapper.parameter.PageParameters;

/**
 * What is stored of a {@link StatePage} in its place.
 */
record PageSnapshot(byte[] data) implements Serializable
{
	static <S> PageSnapshot of(StatePage<S> page, Map<String, ComponentMemory> memories)
	{
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (DataOutputStream out = new DataOutputStream(bytes))
		{
			out.writeUTF(page.getClass().getName());
			out.writeInt(page.getPageId());
			out.writeInt(page.getRenderCount());
			out.writeBoolean(page.wasCreatedBookmarkable());

			PageParameters parameters = page.getPageParameters();
			writeBytes(parameters.isEmpty() ? null : JavaStateCodec.toBytes(parameters), out);

			S state = page.getState();
			writeBytes(state == null
				? null
				: StatePages.getStateCodec().encode(state, page.getStateType()), out);

			out.writeInt(memories.size());
			for (Map.Entry<String, ComponentMemory> memory : memories.entrySet())
			{
				out.writeUTF(memory.getKey());
				memory.getValue().write(out);
			}
		}
		catch (IOException e)
		{
			throw new WicketRuntimeException(e);
		}
		return new PageSnapshot(bytes.toByteArray());
	}

	private Object readResolve()
	{
		return restore(false);
	}

	/**
	 * @param complete
	 *            whether the page is needed as it would be rendered, whatever the request is for
	 * @return the page, or <code>null</code> if its state is gone
	 */
	StatePage<?> restore(boolean complete)
	{
		try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(data)))
		{
			Class<?> pageClass = WicketObjects.resolveClass(in.readUTF());
			if (pageClass == null)
			{
				throw new WicketRuntimeException("The class of a stored page is missing");
			}
			return restore(pageClass.asSubclass(StatePage.class), in, complete);
		}
		catch (IOException e)
		{
			throw new WicketRuntimeException("Could not read a stored page", e);
		}
	}

	private static <S> StatePage<S> restore(
		@SuppressWarnings("rawtypes") Class<? extends StatePage> pageClass, DataInputStream in,
		boolean complete) throws IOException
	{
		int pageId = in.readInt();
		int renderCount = in.readInt();
		boolean bookmarkable = in.readBoolean();
		byte[] parameters = readBytes(in);
		byte[] state = readBytes(in);
		Map<String, ComponentMemory> memories = new LinkedHashMap<>();
		for (int i = in.readInt(); i > 0; i--)
		{
			memories.put(in.readUTF(), ComponentMemory.read(in));
		}

		@SuppressWarnings("unchecked")
		StatePage<S> page = Application.get()
			.getPageFactory()
			.newPage(pageClass, parameters == null
				? null
				: (PageParameters)JavaStateCodec.fromBytes(parameters));
		S decoded = null;
		if (state != null)
		{
			decoded = StatePages.getStateCodec().decode(state, page.getStateType());
			if (decoded == null)
			{
				return null;
			}
		}
		page.setWasCreatedBookmarkable(bookmarkable);
		page.restore(pageId, renderCount, decoded, memories, complete);
		return page;
	}

	static void writeBytes(byte[] bytes, DataOutputStream out) throws IOException
	{
		out.writeInt(bytes == null ? -1 : bytes.length);
		if (bytes != null)
		{
			out.write(bytes);
		}
	}

	static byte[] readBytes(DataInputStream in) throws IOException
	{
		int length = in.readInt();
		return length < 0 ? null : in.readNBytes(length);
	}
}
