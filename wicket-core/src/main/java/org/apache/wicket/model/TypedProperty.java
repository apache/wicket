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
package org.apache.wicket.model;

import java.io.IOException;
import java.io.ObjectOutputStream;
import java.io.OutputStream;
import java.io.Serializable;
import java.lang.invoke.MethodHandleInfo;
import java.lang.invoke.MethodType;
import java.lang.invoke.SerializedLambda;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Locale;

import org.apache.wicket.WicketRuntimeException;
import org.apache.wicket.util.lang.Args;
import org.danekja.java.util.function.serializable.SerializableBiConsumer;
import org.danekja.java.util.function.serializable.SerializableFunction;

/**
 * A property of a bean as a value: it reads and writes the property on any instance of the bean,
 * and knows the name and the type of the property. The compiler checks the access, unlike the
 * expression of a {@link PropertyModel}.
 * <p>
 * Properties are immutable and best kept in constants. They are combined with
 * {@link #then(TypedProperty)} and bound to a bean with {@link #model(IModel)}:
 *
 * <pre>
 * {@code
 * static final TypedProperty<Person, Address> ADDRESS =
 * 	TypedProperty.of(Person::getAddress, Person::setAddress);
 * static final TypedProperty<Address, String> CITY =
 * 	TypedProperty.of(Address::getCity, Address::setCity);
 *
 * new TextField<>("city", ADDRESS.then(CITY).model(personModel));
 * }
 * </pre>
 *
 * @param <T>
 *            the type of the bean
 * @param <R>
 *            the type of the property
 * @see TypedPropertyModel
 * @since 12.0.0
 */
public final class TypedProperty<T, R> implements Serializable
{
	private static final long serialVersionUID = 1L;

	private final SerializableFunction<T, R> getter;

	private final SerializableBiConsumer<T, R> setter;

	private final String path;

	/** the bean declaring the last property of the path */
	private final Class<?> owner;

	private final String getterName;

	private final Class<R> type;

	private TypedProperty(SerializableFunction<T, R> getter, SerializableBiConsumer<T, R> setter,
		String path, Class<?> owner, String getterName, Class<R> type)
	{
		this.getter = getter;
		this.setter = setter;
		this.path = path;
		this.owner = owner;
		this.getterName = getterName;
		this.type = type;
	}

	/**
	 * Creates a read-only property.
	 *
	 * @param getter
	 *            a reference to the getter, such as {@code Person::getName}, or to the accessor of a
	 *            record. A lambda is rejected, as the name of the property can't be read from it.
	 * @param <T>
	 *            the type of the bean
	 * @param <R>
	 *            the type of the property
	 * @return the property
	 * @throws IllegalArgumentException
	 *             if the getter is not a reference to an instance method of the bean
	 */
	public static <T, R> TypedProperty<T, R> of(SerializableFunction<T, R> getter)
	{
		return create(getter, null);
	}

	/**
	 * Creates a property that can be read and written.
	 *
	 * @param getter
	 *            a reference to the getter, such as {@code Person::getName}. A lambda is rejected, as
	 *            the name of the property can't be read from it.
	 * @param setter
	 *            used to set the value, a method reference or a lambda
	 * @param <T>
	 *            the type of the bean
	 * @param <R>
	 *            the type of the property
	 * @return the property
	 * @throws IllegalArgumentException
	 *             if the getter is not a reference to an instance method of the bean
	 */
	public static <T, R> TypedProperty<T, R> of(SerializableFunction<T, R> getter,
		SerializableBiConsumer<T, R> setter)
	{
		Args.notNull(setter, "setter");

		return create(getter, setter);
	}

	@SuppressWarnings("unchecked")
	private static <T, R> TypedProperty<T, R> create(SerializableFunction<T, R> getter,
		SerializableBiConsumer<T, R> setter)
	{
		Args.notNull(getter, "getter");

		SerializedLambda reference = MethodReferenceReader.read(getter);
		int kind = reference == null ? -1 : reference.getImplMethodKind();
		if (reference == null || reference.getCapturedArgCount() > 0 ||
			(kind != MethodHandleInfo.REF_invokeVirtual &&
				kind != MethodHandleInfo.REF_invokeInterface))
		{
			throw new IllegalArgumentException(
				"The getter must be a reference to an instance method of the bean, such as Person::getName");
		}

		MethodType signature = MethodType.fromMethodDescriptorString(
			reference.getInstantiatedMethodType(), getter.getClass().getClassLoader());
		String getterName = reference.getImplMethodName();

		return new TypedProperty<>(getter, setter, propertyName(getterName),
			signature.parameterType(0), getterName, (Class<R>)signature.returnType());
	}

	private static String propertyName(String getterName)
	{
		String capitalized = capitalizedName(getterName);
		return capitalized == null
			? getterName
			: capitalized.substring(0, 1).toLowerCase(Locale.ROOT) + capitalized.substring(1);
	}

	/**
	 * @return the name of the property as it follows the prefix of the getter, <code>null</code> if
	 *         the method is not named as a getter
	 */
	private static String capitalizedName(String getterName)
	{
		for (String prefix : new String[] { "get", "is" })
		{
			if (getterName.length() > prefix.length() && getterName.startsWith(prefix) &&
				!Character.isLowerCase(getterName.charAt(prefix.length())))
			{
				return getterName.substring(prefix.length());
			}
		}
		return null;
	}

	/**
	 * Combines this property with a property of its value.
	 *
	 * @param next
	 *            the property of the value of this property
	 * @param <S>
	 *            the type of the next property
	 * @return a property that goes from the bean of this property to the value of the next one,
	 *         read-only if the next one is
	 */
	public <S> TypedProperty<T, S> then(TypedProperty<R, S> next)
	{
		Args.notNull(next, "next");

		SerializableBiConsumer<T, S> nestedSetter = next.isReadOnly()
			? null
			: (bean, value) -> next.set(get(bean), value);

		return new TypedProperty<>(bean -> next.get(get(bean)), nestedSetter,
			path + '.' + next.path, next.owner, next.getterName, next.type);
	}

	/**
	 * Binds this property to a bean.
	 *
	 * @param target
	 *            the model of the bean, detached along with the returned model
	 * @return a model of the property
	 */
	public TypedPropertyModel<R> model(IModel<T> target)
	{
		return new TypedPropertyModel<>(target, this);
	}

	/**
	 * Reads the property.
	 *
	 * @param bean
	 *            the bean to read from
	 * @return the value, <code>null</code> if the bean or any bean on the path is <code>null</code>
	 */
	public R get(T bean)
	{
		return bean == null ? null : getter.apply(bean);
	}

	/**
	 * Writes the property. The value is passed to the setter as it is, without any conversion.
	 *
	 * @param bean
	 *            the bean to write to
	 * @param value
	 *            the value to set
	 * @throws UnsupportedOperationException
	 *             if this property is read-only
	 * @throws WicketRuntimeException
	 *             if the bean or any bean on the path is <code>null</code>
	 */
	public void set(T bean, R value)
	{
		if (isReadOnly())
		{
			throw new UnsupportedOperationException("Property '" + path + "' is read-only");
		}
		if (bean == null)
		{
			throw new WicketRuntimeException(
				"Attempted to set property '" + path + "' on a null object");
		}
		setter.accept(bean, value);
	}

	/**
	 * @return whether this property has no setter
	 */
	public boolean isReadOnly()
	{
		return setter == null;
	}

	/**
	 * @return the name of the property, preceded by the ones leading to it, separated by dots
	 */
	public String getPath()
	{
		return path;
	}

	/**
	 * @return the type of the property, the wrapper class if it is a primitive
	 */
	public Class<R> getType()
	{
		return type;
	}

	/**
	 * @return the field with the name of the last property of the path, or <code>null</code>
	 */
	Field getField()
	{
		String name = propertyName(getterName);
		for (Class<?> c = owner; c != null; c = c.getSuperclass())
		{
			try
			{
				return c.getDeclaredField(name);
			}
			catch (NoSuchFieldException e)
			{
				continue;
			}
		}
		return null;
	}

	/**
	 * @return the public getter of the last property of the path, <code>null</code> if there is none
	 *         or it is not named as a getter
	 */
	Method getGetter()
	{
		return capitalizedName(getterName) == null ? null : findMethod(getterName);
	}

	/**
	 * @return the public setter of the last property of the path, or <code>null</code>
	 */
	Method getSetter()
	{
		Method publicGetter = getGetter();
		return publicGetter == null || isReadOnly()
			? null
			: findMethod("set" + capitalizedName(getterName), publicGetter.getReturnType());
	}

	private Method findMethod(String name, Class<?>... parameterTypes)
	{
		try
		{
			return owner.getMethod(name, parameterTypes);
		}
		catch (NoSuchMethodException e)
		{
			return null;
		}
	}

	@Override
	public String toString()
	{
		return "TypedProperty:path=[" + path + "]:type=[" + type.getName() + ']';
	}

	/**
	 * Reads what a method reference refers to from its serialized form, which needs no reflective
	 * access to the class of the reference.
	 */
	private static final class MethodReferenceReader extends ObjectOutputStream
	{
		private SerializedLambda reference;

		private MethodReferenceReader() throws IOException
		{
			super(OutputStream.nullOutputStream());
			enableReplaceObject(true);
		}

		static SerializedLambda read(Serializable function)
		{
			try (MethodReferenceReader reader = new MethodReferenceReader())
			{
				reader.writeObject(function);
				return reader.reference;
			}
			catch (IOException e)
			{
				throw new IllegalArgumentException("The getter can't be serialized", e);
			}
		}

		@Override
		protected Object replaceObject(Object object)
		{
			if (reference == null && object instanceof SerializedLambda lambda)
			{
				reference = lambda;
			}
			return null;
		}
	}
}
