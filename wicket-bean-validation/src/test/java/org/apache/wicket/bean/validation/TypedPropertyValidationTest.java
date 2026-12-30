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
package org.apache.wicket.bean.validation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.Serializable;

import org.apache.wicket.markup.Markup;
import org.apache.wicket.markup.html.form.TextField;
import org.apache.wicket.mock.MockApplication;
import org.apache.wicket.model.Model;
import org.apache.wicket.model.TypedProperty;
import org.apache.wicket.util.tester.WicketTester;
import org.apache.wicket.util.tester.WicketTesterExtension;
import org.apache.wicket.validation.Validatable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Tests that {@link PropertyValidator} finds the constraints of a {@link TypedProperty} by itself
 */
class TypedPropertyValidationTest
{
	private static final TypedProperty<Order, Address> ADDRESS = TypedProperty
		.of(Order::getAddress, Order::setAddress);

	private static final TypedProperty<Address, String> CITY = TypedProperty.of(Address::getCity,
		Address::setCity);

	@RegisterExtension
	WicketTesterExtension scope = new WicketTesterExtension()
	{
		@Override
		protected WicketTester create()
		{
			return new WicketTester(new MockApplication()
			{
				@Override
				protected void init()
				{
					super.init();
					new BeanValidationConfiguration().configure(this);
				}
			});
		}
	};

	@Test
	void constraintsOfANestedProperty()
	{
		TextField<String> field = new TextField<>("city",
			ADDRESS.then(CITY).model(Model.of(new Order())));
		PropertyValidator<String> validator = new PropertyValidator<>();
		field.add(validator);

		scope.getTester().startComponentInPage(field, Markup.of("<input wicket:id='city'/>"));

		assertTrue(field.isRequired());
		assertFalse(isValid(validator, "too long"));
		assertTrue(isValid(validator, "Rome"));
	}

	@Test
	void constraintsOfARecordComponent()
	{
		TextField<String> field = new TextField<>("code",
			TypedProperty.of(Country::code).model(Model.of(new Country("NL"))));

		Property property = new DefaultPropertyResolver().resolveProperty(field);

		assertEquals("code", property.getName());
		assertEquals(Country.class, property.getOwner());
	}

	private static boolean isValid(PropertyValidator<String> validator, String value)
	{
		Validatable<String> validatable = new Validatable<>(value);
		validator.validate(validatable);
		return validatable.isValid();
	}

	record Country(@NotNull String code) implements Serializable
	{
	}

	public static class Order implements Serializable
	{
		private static final long serialVersionUID = 1L;

		private Address address;

		public Address getAddress()
		{
			return address;
		}

		public void setAddress(Address address)
		{
			this.address = address;
		}
	}

	public static class Address implements Serializable
	{
		private static final long serialVersionUID = 1L;

		@NotNull
		@Size(max = 5)
		private String city;

		public String getCity()
		{
			return city;
		}

		public void setCity(String city)
		{
			this.city = city;
		}
	}
}
