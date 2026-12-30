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
package org.apache.wicket.islands.serializer;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;

import org.apache.wicket.util.lang.Args;

import com.fasterxml.jackson.annotation.JsonFormat;

import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.BeanDescription;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.SerializationConfig;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.cfg.DateTimeFeature;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.module.SimpleModule;
import tools.jackson.databind.ser.ValueSerializerModifier;
import tools.jackson.databind.ser.bean.BeanSerializerBase;
import tools.jackson.databind.ser.jdk.JDKKeySerializers;
import tools.jackson.databind.ser.std.StdSerializer;

/**
 * An {@link IIslandSerializer} based on Jackson.
 * <p>
 * The default mapper writes only records, collections, maps, arrays, enums and values Jackson
 * writes as a single value, such as strings, numbers, dates and types with a {@code @JsonValue}.
 * Any other class is refused, because Jackson would write every getter it has: handing an entity
 * to an island would publish all its fields to the browser and could load its lazy relations. Map
 * such objects to records made for the client. The keys of a map have to be enums, values of the
 * JDK such as strings, numbers and dates, or types with a {@code @JsonKey}, a {@code @JsonValue} or
 * a key serializer: Jackson would write any other key, such as an entity, with its
 * {@code toString()}.
 * <p>
 * The default mapper also rejects JSON properties the target type does not declare, so a client
 * cannot smuggle values past a request type, and leaves polymorphic type handling off. A custom
 * mapper passed to {@link #JacksonIslandSerializer(ObjectMapper)} must not enable default typing;
 * start from {@link #defaultMapperBuilder()} to keep the rules above.
 * <p>
 * Dates are ISO-8601 strings in the shape of their Java type, such as {@code "2026-12-16"} for a
 * {@link LocalDate}. The default mapper reads a {@code LocalDate} and a {@code LocalDateTime}
 * strictly: a string with a time or an offset is rejected, instead of being cut to its local part.
 * That is what a client sends that turned a date into a JavaScript {@code Date}, whose JSON is an
 * instant in UTC: a date picked at 00:30 in Amsterdam would otherwise arrive as the day before. It
 * also writes a {@code ZonedDateTime} with its zone id, such as
 * {@code "2026-12-16T00:30:00+01:00[Europe/Amsterdam]"}, and reads zoned and offset values
 * without moving them to UTC, so they keep their zone or offset in both directions.
 *
 * @since 12.0.0
 */
public class JacksonIslandSerializer implements IIslandSerializer
{
	private final ObjectMapper mapper;

	/**
	 * Creates a serializer with the default mapper.
	 */
	public JacksonIslandSerializer()
	{
		this(defaultMapperBuilder().build());
	}

	/**
	 * @return a builder of the default mapper, to add modules or configuration to
	 */
	public static JsonMapper.Builder defaultMapperBuilder()
	{
		return JsonMapper.builder()
			.enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
			.withConfigOverride(LocalDate.class,
				override -> override.setFormat(JsonFormat.Value.forLeniency(false)))
			.withConfigOverride(LocalDateTime.class,
				override -> override.setFormat(JsonFormat.Value.forLeniency(false)))
			.enable(DateTimeFeature.WRITE_DATES_WITH_ZONE_ID)
			.disable(DateTimeFeature.ADJUST_DATES_TO_CONTEXT_TIME_ZONE)
			.addModule(new SimpleModule("wicket-islands-records-only")
				.setSerializerModifier(new RecordsOnly()));
	}

	/**
	 * Creates a serializer with the given mapper.
	 *
	 * @param mapper
	 *            the mapper
	 */
	public JacksonIslandSerializer(ObjectMapper mapper)
	{
		this.mapper = Args.notNull(mapper, "mapper");
	}

	@Override
	public String toJson(Object value)
	{
		try
		{
			return mapper.writeValueAsString(value);
		}
		catch (JacksonException e)
		{
			throw new IslandSerializationException("Cannot convert a " +
				(value == null ? "null" : value.getClass().getName()) + " to JSON", e);
		}
	}

	/**
	 * Refuses classes Jackson would write through their getters, unless they are records, and map
	 * keys it would write with their toString().
	 */
	private static final class RecordsOnly extends ValueSerializerModifier
	{
		private static final long serialVersionUID = 1L;

		@Override
		public ValueSerializer<?> modifySerializer(SerializationConfig config,
			BeanDescription.Supplier beanDesc, ValueSerializer<?> serializer)
		{
			if (serializer instanceof BeanSerializerBase bean && !bean.handledType().isRecord())
			{
				return new Refused(bean.handledType(), "Islands only write records, collections, " +
					"maps, arrays, enums and single values, not a " + bean.handledType().getName() +
					": map it to a record, or configure the island serializer with a mapper of " +
					"your own");
			}
			return serializer;
		}

		@Override
		public ValueSerializer<?> modifyKeySerializer(SerializationConfig config, JavaType type,
			BeanDescription.Supplier beanDesc, ValueSerializer<?> serializer)
		{
			if (!(serializer instanceof JDKKeySerializers.Default))
			{
				return serializer;
			}
			if (!type.isConcrete())
			{
				// The class of a key can have an annotation that the declared type does not have.
				return new JDKKeySerializers.Dynamic();
			}
			return isValueOfTheJdk(type)
				? serializer
				: new Refused(type.getRawClass(), "Islands only write enums and values of the " +
					"JDK as the keys of a map, not a " + type.getRawClass().getName() +
					": use a value such as its id, or give its type a @JsonKey or a key " +
					"serializer");
		}

		private static boolean isValueOfTheJdk(JavaType type)
		{
			String module = type.getRawClass().getModule().getName();
			// The toString() of a collection, an Optional or a Map.Entry has that of its contents.
			return module != null && module.startsWith("java.") && !type.isContainerType() &&
				!type.isReferenceType() && !type.isTypeOrSubTypeOf(Map.Entry.class);
		}
	}

	private static final class Refused extends StdSerializer<Object>
	{
		private final String message;

		private Refused(Class<?> type, String message)
		{
			super(type);
			this.message = message;
		}

		@Override
		public void serialize(Object value, JsonGenerator generator, SerializationContext context)
		{
			context.reportBadDefinition(handledType(), message);
		}
	}

	@Override
	public <T> T fromJson(String json, Class<T> type)
	{
		Args.notNull(json, "json");
		Args.notNull(type, "type");

		try
		{
			return mapper.readValue(json, type);
		}
		catch (JacksonException e)
		{
			throw new IslandSerializationException("Cannot read a " + type.getName() + " from JSON",
				e);
		}
	}
}
