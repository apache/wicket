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

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import org.apache.wicket.util.io.IClusterable;
import org.apache.wicket.util.lang.Args;

/**
 * A model of a {@link TypedProperty} of the bean in another model.
 * <p>
 * It is as type safe as a {@link LambdaModel}, and like a {@link PropertyModel} it tells the type
 * of the property to form components and the property itself to bean validation. Neither depends on
 * the bean being present.
 * <p>
 * Setting the object fails if the bean, or any bean on the path to the property, is
 * <code>null</code>.
 *
 * @param <R>
 *            the type of the property
 * @see TypedProperty#model(IModel)
 * @since 12.0.0
 */
public class TypedPropertyModel<R>
	implements
		IObjectClassAwareModel<R>,
		IPropertyReflectionAwareModel<R>
{
	private static final long serialVersionUID = 1L;

	private final Binding<?, R> binding;

	/**
	 * Construct.
	 *
	 * @param target
	 *            the model of the bean, detached along with this model
	 * @param property
	 *            the property of the bean
	 * @param <T>
	 *            the type of the bean
	 */
	public <T> TypedPropertyModel(IModel<T> target, TypedProperty<T, R> property)
	{
		Args.notNull(target, "target");
		Args.notNull(property, "property");

		binding = new Binding<>(target, property);
	}

	@Override
	public R getObject()
	{
		return binding.get();
	}

	@Override
	public void setObject(R object)
	{
		binding.set(object);
	}

	@Override
	public void detach()
	{
		binding.target.detach();
	}

	@Override
	public Class<R> getObjectClass()
	{
		return binding.property.getType();
	}

	@Override
	public Field getPropertyField()
	{
		return binding.property.getField();
	}

	@Override
	public Method getPropertyGetter()
	{
		return binding.property.getGetter();
	}

	@Override
	public Method getPropertySetter()
	{
		return binding.property.getSetter();
	}

	@Override
	public String toString()
	{
		return "Model:classname=[" + getClass().getName() + "]:nestedModel=[" + binding.target +
			"]:property=[" + binding.property + ']';
	}

	private record Binding<T, R>(IModel<T> target, TypedProperty<T, R> property)
		implements
			IClusterable
	{
		R get()
		{
			return property.get(target.getObject());
		}

		void set(R value)
		{
			property.set(target.getObject(), value);
		}
	}
}
