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

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

import org.apache.wicket.Component;
import org.apache.wicket.feedback.FeedbackMessage;
import org.apache.wicket.markup.html.form.FormComponent;
import org.apache.wicket.markup.html.navigation.paging.IPageable;
import org.apache.wicket.markup.repeater.RepeatingView;

/**
 * What a component of a {@link StatePage} remembers between requests on its own, apart from the
 * state of the page: the browser refers to the ids, and the rest is what the user expects to find
 * again.
 */
final class ComponentMemory
{
	private static final int GENERATED_MARKUP_ID = 1;
	private static final int RAW_INPUT = 1 << 1;
	private static final int NULL_INPUT = 1 << 2;
	private static final int CHILD_IDS = 1 << 3;
	private static final int CURRENT_PAGE = 1 << 4;
	private static final int MESSAGES = 1 << 5;
	private static final int FIXED_MARKUP_ID = 1 << 6;

	private int kinds;
	private int generatedMarkupId;
	private String fixedMarkupId;
	private String rawInput;
	private long usedChildIds;
	private long itemIds;
	private long currentPage;
	private ArrayList<Message> messages;

	private record Message(Serializable text, int level) implements Serializable
	{
	}

	/**
	 * @return what the component remembers, <code>null</code> if that is nothing
	 */
	static ComponentMemory of(Component component)
	{
		ComponentMemory memory = new ComponentMemory();
		if (component.getOutputMarkupId())
		{
			Object markupId = component.getMarkupIdImpl();
			if (markupId instanceof Integer generated)
			{
				memory.kinds |= GENERATED_MARKUP_ID;
				memory.generatedMarkupId = generated;
			}
			else if (markupId instanceof String fixed)
			{
				// an Ajax update fixes a generated id as well
				memory.kinds |= FIXED_MARKUP_ID;
				memory.fixedMarkupId = fixed;
			}
		}
		if (component instanceof FormComponent<?> field && field.hasRawInput())
		{
			memory.rawInput = field.getRawInput();
			memory.kinds |= memory.rawInput == null ? NULL_INPUT : RAW_INPUT;
		}
		if (component instanceof RepeatingView repeater && repeater.size() > 0)
		{
			memory.usedChildIds = usedBefore(repeater.iterator().next().getId());
			if (memory.usedChildIds >= 0)
			{
				memory.kinds |= CHILD_IDS;
				for (Component item : repeater)
				{
					memory.itemIds = Math.max(memory.itemIds,
						usedBefore(item.getId()) + 1 - memory.usedChildIds);
				}
			}
		}
		if (component instanceof IPageable pageable)
		{
			memory.currentPage = pageable.getCurrentPage();
			memory.kinds |= memory.currentPage > 0 ? CURRENT_PAGE : 0;
		}
		if (component.hasFeedbackMessage())
		{
			List<Message> unrendered = component.getFeedbackMessages()
				.toList()
				.stream()
				.filter(message -> !message.isRendered())
				.map(message -> new Message(message.getMessage(), message.getLevel()))
				.toList();
			memory.messages = new ArrayList<>(unrendered);
			memory.kinds |= unrendered.isEmpty() ? 0 : MESSAGES;
		}
		return memory.kinds == 0 ? null : memory;
	}

	private static long usedBefore(String childId)
	{
		try
		{
			return Long.parseLong(childId) - 1;
		}
		catch (NumberFormatException e)
		{
			return -1;
		}
	}

	void restore(Component component)
	{
		if (has(GENERATED_MARKUP_ID))
		{
			component.setMarkupIdImpl(generatedMarkupId);
		}
		if (has(FIXED_MARKUP_ID))
		{
			component.setMarkupIdImpl(fixedMarkupId);
		}
		if (hasInput() && component instanceof FormComponent<?> field)
		{
			field.restoreRawInput(rawInput);
		}
		if (has(CHILD_IDS) && component instanceof RepeatingView repeater)
		{
			useChildIds(repeater, usedChildIds);
		}
		if (has(CURRENT_PAGE) && component instanceof IPageable pageable)
		{
			pageable.setCurrentPage(currentPage);
		}
		if (has(MESSAGES))
		{
			for (Message message : messages)
			{
				component.getFeedbackMessages()
					.add(new FeedbackMessage(component, message.text, message.level));
			}
		}
	}

	/**
	 * Lets a repeater that will render new items without having got the previous ones back give them
	 * other ids, so that a late request for a previous item doesn't reach a new one.
	 */
	void skipItemIds(Component component)
	{
		if (has(CHILD_IDS) && component instanceof RepeatingView repeater && repeater.size() == 0)
		{
			useChildIds(repeater, itemIds);
		}
	}

	/**
	 * @param previous
	 *            the memory of the same component from before a request that left it without items
	 */
	ComponentMemory withItemsOf(ComponentMemory previous)
	{
		if (!has(CHILD_IDS) && previous.has(CHILD_IDS))
		{
			kinds |= CHILD_IDS;
			usedChildIds = previous.usedChildIds;
			itemIds = previous.itemIds;
		}
		return this;
	}

	private static void useChildIds(RepeatingView repeater, long count)
	{
		for (long i = 0; i < count; i++)
		{
			repeater.newChildId();
		}
	}

	boolean hasInput()
	{
		return has(RAW_INPUT) || has(NULL_INPUT);
	}

	private boolean has(int kind)
	{
		return (kinds & kind) != 0;
	}

	void write(DataOutputStream out) throws IOException
	{
		out.writeByte(kinds);
		if (has(GENERATED_MARKUP_ID))
		{
			RecordStateCodec.writeLong(generatedMarkupId, out);
		}
		if (has(FIXED_MARKUP_ID))
		{
			RecordStateCodec.writeString(fixedMarkupId, out);
		}
		if (has(RAW_INPUT))
		{
			RecordStateCodec.writeString(rawInput, out);
		}
		if (has(CHILD_IDS))
		{
			RecordStateCodec.writeLong(usedChildIds, out);
			RecordStateCodec.writeLong(itemIds, out);
		}
		if (has(CURRENT_PAGE))
		{
			RecordStateCodec.writeLong(currentPage, out);
		}
		if (has(MESSAGES))
		{
			PageSnapshot.writeBytes(JavaStateCodec.toBytes(messages), out);
		}
	}

	@SuppressWarnings("unchecked")
	static ComponentMemory read(DataInputStream in) throws IOException
	{
		ComponentMemory memory = new ComponentMemory();
		memory.kinds = in.readByte();
		if (memory.has(GENERATED_MARKUP_ID))
		{
			memory.generatedMarkupId = (int)RecordStateCodec.readLong(in);
		}
		if (memory.has(FIXED_MARKUP_ID))
		{
			memory.fixedMarkupId = RecordStateCodec.readString(in);
		}
		if (memory.has(RAW_INPUT))
		{
			memory.rawInput = RecordStateCodec.readString(in);
		}
		if (memory.has(CHILD_IDS))
		{
			memory.usedChildIds = RecordStateCodec.readLong(in);
			memory.itemIds = RecordStateCodec.readLong(in);
		}
		if (memory.has(CURRENT_PAGE))
		{
			memory.currentPage = RecordStateCodec.readLong(in);
		}
		if (memory.has(MESSAGES))
		{
			memory.messages = (ArrayList<Message>)JavaStateCodec
				.fromBytes(PageSnapshot.readBytes(in));
		}
		return memory;
	}
}
