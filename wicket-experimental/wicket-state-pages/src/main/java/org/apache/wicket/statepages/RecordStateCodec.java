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
import java.lang.reflect.AccessibleObject;
import java.lang.reflect.Constructor;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Stream;

import org.apache.wicket.WicketRuntimeException;

/**
 * Encodes a state that is a record compactly, without the names of its classes and components. Only
 * the types the record declares are ever created from the data.
 * <p>
 * The components can be primitives and their wrappers, strings, enums, the common types of
 * <code>java.time</code>, big numbers, UUIDs, other records, and lists, sets and maps of these.
 * Data of a record whose components changed since is refused.
 *
 * @since 12.0.0
 */
public class RecordStateCodec implements IStateCodec
{
	private static final Map<Class<?>, Function<String, ?>> PARSERS = Map.of( //
		String.class, Function.identity(), //
		BigDecimal.class, BigDecimal::new, //
		BigInteger.class, BigInteger::new, //
		UUID.class, UUID::fromString, //
		Instant.class, Instant::parse, //
		LocalDate.class, LocalDate::parse, //
		LocalTime.class, LocalTime::parse, //
		LocalDateTime.class, LocalDateTime::parse);

	private static final ClassValue<Shape> SHAPES = new ClassValue<>()
	{
		@Override
		protected Shape computeValue(Class<?> type)
		{
			return Shape.of(type);
		}
	};

	@Override
	public <S> byte[] encode(S state, Class<S> type)
	{
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (DataOutputStream out = new DataOutputStream(bytes))
		{
			out.writeInt(fingerprint(type));
			write(state, type, out);
		}
		catch (IOException e)
		{
			throw new WicketRuntimeException(e);
		}
		return bytes.toByteArray();
	}

	@Override
	public <S> S decode(byte[] data, Class<S> type)
	{
		try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(data)))
		{
			if (in.readInt() != fingerprint(type))
			{
				throw new WicketRuntimeException(
					"The components of " + type.getName() + " changed since the state was stored");
			}
			return type.cast(read(type, in));
		}
		catch (IOException e)
		{
			throw new WicketRuntimeException("Could not decode a " + type.getName(), e);
		}
	}

	private static int fingerprint(Class<?> type)
	{
		if (!type.isRecord())
		{
			throw new IllegalArgumentException(type.getName() + " is not a record");
		}
		return SHAPES.get(type).fingerprint;
	}

	private static void write(Object value, Type type, DataOutputStream out) throws IOException
	{
		Class<?> raw = rawType(type);
		if (!raw.isPrimitive())
		{
			out.writeBoolean(value != null);
			if (value == null)
			{
				return;
			}
		}

		if (raw.isRecord())
		{
			for (RecordComponent component : SHAPES.get(raw).components)
			{
				write(valueOf(component, value), component.getGenericType(), out);
			}
		}
		else if (Collection.class.isAssignableFrom(raw))
		{
			Collection<?> collection = (Collection<?>)value;
			writeLong(collection.size(), out);
			for (Object element : collection)
			{
				write(element, argument(type, 0), out);
			}
		}
		else if (Map.class.isAssignableFrom(raw))
		{
			Map<?, ?> map = (Map<?, ?>)value;
			writeLong(map.size(), out);
			for (Map.Entry<?, ?> entry : map.entrySet())
			{
				write(entry.getKey(), argument(type, 0), out);
				write(entry.getValue(), argument(type, 1), out);
			}
		}
		else if (raw.isEnum())
		{
			writeString(((Enum<?>)value).name(), out);
		}
		else if (PARSERS.containsKey(raw))
		{
			writeString(value.toString(), out);
		}
		else if (value instanceof Boolean bool)
		{
			out.writeBoolean(bool);
		}
		else if (value instanceof Character character)
		{
			out.writeChar(character);
		}
		else if (value instanceof Double number)
		{
			out.writeDouble(number);
		}
		else if (value instanceof Float number)
		{
			out.writeFloat(number);
		}
		else
		{
			writeLong(((Number)value).longValue(), out);
		}
	}

	@SuppressWarnings({ "unchecked", "rawtypes" })
	private static Object read(Type type, DataInputStream in) throws IOException
	{
		Class<?> raw = rawType(type);
		if (!raw.isPrimitive() && !in.readBoolean())
		{
			return null;
		}

		if (raw.isRecord())
		{
			Shape shape = SHAPES.get(raw);
			Object[] values = new Object[shape.components.length];
			for (int i = 0; i < values.length; i++)
			{
				values[i] = read(shape.components[i].getGenericType(), in);
			}
			return newRecord(shape.constructor, values);
		}
		if (Collection.class.isAssignableFrom(raw))
		{
			Collection<Object> collection = raw == Set.class ? new LinkedHashSet<>()
				: new ArrayList<>();
			for (long i = readLong(in); i > 0; i--)
			{
				collection.add(read(argument(type, 0), in));
			}
			return collection;
		}
		if (raw == Map.class)
		{
			Map<Object, Object> map = new LinkedHashMap<>();
			for (long i = readLong(in); i > 0; i--)
			{
				map.put(read(argument(type, 0), in), read(argument(type, 1), in));
			}
			return map;
		}
		if (raw.isEnum())
		{
			return Enum.valueOf((Class<? extends Enum>)raw, readString(in));
		}
		if (PARSERS.containsKey(raw))
		{
			return PARSERS.get(raw).apply(readString(in));
		}
		return switch (raw.getSimpleName())
		{
			case "boolean", "Boolean" -> in.readBoolean();
			case "char", "Character" -> in.readChar();
			case "double", "Double" -> in.readDouble();
			case "float", "Float" -> in.readFloat();
			case "long", "Long" -> readLong(in);
			case "int", "Integer" -> (int)readLong(in);
			case "short", "Short" -> (short)readLong(in);
			default -> (byte)readLong(in);
		};
	}

	static void writeString(String string, DataOutputStream out) throws IOException
	{
		byte[] bytes = string.getBytes(StandardCharsets.UTF_8);
		writeLong(bytes.length, out);
		out.write(bytes);
	}

	static String readString(DataInputStream in) throws IOException
	{
		return new String(in.readNBytes((int)readLong(in)), StandardCharsets.UTF_8);
	}

	/** Small numbers of either sign take a single byte. */
	static void writeLong(long number, DataOutputStream out) throws IOException
	{
		long rest = (number << 1) ^ (number >> 63);
		while ((rest & ~0x7FL) != 0)
		{
			out.writeByte((int)(rest & 0x7F | 0x80));
			rest >>>= 7;
		}
		out.writeByte((int)rest);
	}

	static long readLong(DataInputStream in) throws IOException
	{
		long number = 0;
		int shift = 0;
		byte next;
		do
		{
			next = in.readByte();
			number |= (next & 0x7FL) << shift;
			shift += 7;
		}
		while (next < 0);
		return (number >>> 1) ^ -(number & 1);
	}

	private static Class<?> rawType(Type type)
	{
		if (type instanceof Class<?> raw)
		{
			return raw;
		}
		if (type instanceof ParameterizedType parameterized)
		{
			return (Class<?>)parameterized.getRawType();
		}
		throw new IllegalArgumentException("Can't encode a value of type " + type);
	}

	private static Type argument(Type type, int index)
	{
		if (type instanceof ParameterizedType parameterized)
		{
			return parameterized.getActualTypeArguments()[index];
		}
		throw new IllegalArgumentException("The type of the elements of " + type + " is missing");
	}

	private static Object valueOf(RecordComponent component, Object value)
	{
		try
		{
			return component.getAccessor().invoke(value);
		}
		catch (ReflectiveOperationException e)
		{
			throw new WicketRuntimeException("Could not read " + component, e);
		}
	}

	private static Object newRecord(Constructor<?> constructor, Object[] values)
	{
		try
		{
			return constructor.newInstance(values);
		}
		catch (ReflectiveOperationException e)
		{
			throw new WicketRuntimeException("Could not create a record with " + constructor, e);
		}
	}

	private record Shape(RecordComponent[] components, Constructor<?> constructor, int fingerprint)
	{
		static Shape of(Class<?> type)
		{
			RecordComponent[] components = type.getRecordComponents();
			Class<?>[] types = Stream.of(components)
				.map(RecordComponent::getType)
				.toArray(Class<?>[]::new);
			try
			{
				Constructor<?> constructor = type.getDeclaredConstructor(types);
				constructor.setAccessible(true);
				Stream.of(components)
					.map(RecordComponent::getAccessor)
					.forEach((AccessibleObject accessor) -> accessor.setAccessible(true));

				StringBuilder description = new StringBuilder();
				describe(type, description, new HashSet<>());
				return new Shape(components, constructor, description.toString().hashCode());
			}
			catch (NoSuchMethodException e)
			{
				throw new WicketRuntimeException(e);
			}
		}

		private static void describe(Type type, StringBuilder description, Set<Class<?>> seen)
		{
			Class<?> raw = rawType(type);
			description.append(raw.getName());
			if (raw.isRecord())
			{
				if (seen.add(raw))
				{
					for (RecordComponent component : raw.getRecordComponents())
					{
						description.append(' ').append(component.getName()).append(':');
						describe(component.getGenericType(), description, seen);
					}
				}
			}
			else if (List.of(Collection.class, List.class, Set.class).contains(raw))
			{
				describe(argument(type, 0), description.append(" of "), seen);
			}
			else if (raw == Map.class)
			{
				describe(argument(type, 0), description.append(" of "), seen);
				describe(argument(type, 1), description.append(" to "), seen);
			}
			else if (!raw.isPrimitive() && !raw.isEnum() && !PARSERS.containsKey(raw) &&
				!Set.of(Boolean.class, Character.class, Double.class, Float.class, Long.class,
					Integer.class, Short.class, Byte.class).contains(raw))
			{
				throw new IllegalArgumentException("Can't encode a value of type " + type);
			}
		}
	}
}
