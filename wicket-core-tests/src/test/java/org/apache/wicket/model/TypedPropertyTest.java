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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.Serializable;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import org.apache.wicket.WicketRuntimeException;
import org.apache.wicket.core.util.lang.WicketObjects;
import org.apache.wicket.markup.Markup;
import org.apache.wicket.markup.html.form.TextField;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.Test;

/**
 * Tests for {@link TypedProperty} and {@link TypedPropertyModel}
 */
class TypedPropertyTest extends WicketTestCase
{
	private static final TypedProperty<Employee, String> NAME = TypedProperty.of(Employee::getName,
		Employee::setName);

	private static final TypedProperty<Employee, Integer> AGE = TypedProperty.of(Employee::getAge,
		Employee::setAge);

	private static final TypedProperty<Employee, Boolean> ACTIVE = TypedProperty
		.of(Employee::isActive, Employee::setActive);

	private static final TypedProperty<Employee, Employee> BOSS = TypedProperty
		.of(Employee::getBoss, Employee::setBoss);

	private static final TypedProperty<Employee, List<String>> SKILLS = TypedProperty
		.of(Employee::getSkills, Employee::setSkills);

	@Test
	void nameAndTypeComeFromTheGetter()
	{
		assertEquals("name", NAME.getPath());
		assertEquals(String.class, NAME.getType());
		assertEquals("age", AGE.getPath());
		assertEquals(Integer.class, AGE.getType());
		assertEquals("active", ACTIVE.getPath());
		assertEquals(List.class, SKILLS.getType());
	}

	@Test
	void typeArgumentOfTheBeanIsResolved()
	{
		TypedProperty<Holder<String>, String> value = TypedProperty.of(Holder<String>::getValue);

		assertEquals(String.class, value.getType());
	}

	@Test
	void getterOfAnInterface()
	{
		TypedProperty<Named, String> name = TypedProperty.of(Named::getName);
		Employee employee = new Employee();
		employee.setName("Ann");

		assertEquals("name", name.getPath());
		assertEquals("Ann", name.get(employee));
	}

	@Test
	void accessorOfARecord() throws Exception
	{
		TypedProperty<Point, Integer> x = TypedProperty.of(Point::x);
		TypedPropertyModel<Integer> model = x.model(Model.of(new Point(3)));

		assertEquals("x", x.getPath());
		assertEquals(3, model.getObject());
		assertEquals(Point.class.getDeclaredField("x"), model.getPropertyField());
		assertNull(model.getPropertyGetter());
	}

	@Test
	void onlyReferencesToBeanMethodsAreAccepted()
	{
		assertThrows(IllegalArgumentException.class,
			() -> TypedProperty.of((Employee e) -> e.getName()));
		assertThrows(IllegalArgumentException.class,
			() -> TypedProperty.of(TypedPropertyTest::staticName));
		Employee other = new Employee();
		assertThrows(IllegalArgumentException.class, () -> TypedProperty.of(other::describe));
	}

	@Test
	void nestedProperty() throws Exception
	{
		TypedProperty<Employee, String> bossOfBossName = BOSS.then(BOSS).then(NAME);
		Employee employee = new Employee();
		employee.setBoss(new Employee());
		employee.getBoss().setBoss(new Employee());
		IModel<String> model = bossOfBossName.model(Model.of(employee));

		model.setObject("Zoe");

		assertEquals("Zoe", employee.getBoss().getBoss().getName());
		assertEquals("Zoe", model.getObject());
		assertEquals("boss.boss.name", bossOfBossName.getPath());
		assertEquals(String.class, bossOfBossName.getType());
	}

	@Test
	void nullOnThePath()
	{
		IModel<String> nested = BOSS.then(NAME).model(Model.of(new Employee()));
		IModel<String> direct = NAME.model(Model.of((Employee)null));

		assertNull(nested.getObject());
		assertNull(direct.getObject());
		assertThrows(WicketRuntimeException.class, () -> nested.setObject("Zoe"));
		assertThrows(WicketRuntimeException.class, () -> direct.setObject("Zoe"));
	}

	@Test
	void readOnly()
	{
		TypedProperty<Employee, String> readOnly = TypedProperty.of(Employee::getName);
		TypedProperty<Employee, String> nested = BOSS.then(readOnly);

		assertTrue(readOnly.isReadOnly());
		assertTrue(nested.isReadOnly());
		assertNull(readOnly.model(Model.of(new Employee())).getPropertySetter());
		assertThrows(UnsupportedOperationException.class,
			() -> readOnly.set(new Employee(), "Zoe"));
	}

	@Test
	void reflectionMatchesPropertyModel()
	{
		Employee employee = new Employee();
		employee.setBoss(new Employee());

		assertSameReflection(new PropertyModel<>(employee, "name"),
			NAME.model(Model.of(employee)));
		assertSameReflection(new PropertyModel<>(employee, "age"), AGE.model(Model.of(employee)));
		assertSameReflection(new PropertyModel<>(employee, "active"),
			ACTIVE.model(Model.of(employee)));
		assertSameReflection(new PropertyModel<>(employee, "boss.name"),
			BOSS.then(NAME).model(Model.of(employee)));
	}

	private static void assertSameReflection(PropertyModel<?> expected,
		TypedPropertyModel<?> actual)
	{
		assertEquals(expected.getPropertyField(), actual.getPropertyField());
		assertEquals(expected.getPropertyGetter(), actual.getPropertyGetter());
		assertEquals(expected.getPropertySetter(), actual.getPropertySetter());
	}

	@Test
	void serialization()
	{
		Employee employee = new Employee();
		employee.setBoss(new Employee());
		TypedPropertyModel<String> model = BOSS.then(NAME).model(Model.of(employee));

		TypedPropertyModel<String> copy = WicketObjects.cloneObject(model);
		copy.setObject("Zoe");

		assertEquals("Zoe", copy.getObject());
		assertEquals(String.class, copy.getObjectClass());
		assertEquals(model.getPropertyGetter(), copy.getPropertyGetter());
		assertNull(model.getObject());
	}

	@Test
	void detachesTheTarget()
	{
		AtomicBoolean detached = new AtomicBoolean();
		IModel<Employee> target = new IModel<>()
		{
			@Override
			public Employee getObject()
			{
				return null;
			}

			@Override
			public void detach()
			{
				detached.set(true);
			}
		};

		NAME.model(target).detach();

		assertTrue(detached.get());
	}

	@Test
	void textFieldConvertsToTheTypeOfTheProperty()
	{
		Employee employee = new Employee();
		TextField<Integer> field = new TextField<>("age", AGE.model(Model.of(employee)));

		tester.startComponentInPage(field, Markup.of("<input wicket:id='age'/>"));
		tester.getRequest().getPostParameters().setParameterValue("age", "42");
		field.inputChanged();
		field.validate();
		field.updateModel();

		assertEquals(42, employee.getAge());
	}

	private static String staticName(Employee employee)
	{
		return employee.getName();
	}

	interface Named
	{
		String getName();
	}

	record Point(int x) implements Serializable
	{
	}

	static class Holder<V>
	{
		public V getValue()
		{
			return null;
		}
	}

	static class Employee implements Named, Serializable
	{
		private static final long serialVersionUID = 1L;

		private String name;
		private int age;
		private boolean active;
		private Employee boss;
		private List<String> skills;

		@Override
		public String getName()
		{
			return name;
		}

		public void setName(String name)
		{
			this.name = name;
		}

		public int getAge()
		{
			return age;
		}

		public void setAge(int age)
		{
			this.age = age;
		}

		public boolean isActive()
		{
			return active;
		}

		public void setActive(boolean active)
		{
			this.active = active;
		}

		public Employee getBoss()
		{
			return boss;
		}

		public void setBoss(Employee boss)
		{
			this.boss = boss;
		}

		public List<String> getSkills()
		{
			return skills;
		}

		public void setSkills(List<String> skills)
		{
			this.skills = skills;
		}

		String describe(Employee other)
		{
			return name + other.name;
		}
	}
}
