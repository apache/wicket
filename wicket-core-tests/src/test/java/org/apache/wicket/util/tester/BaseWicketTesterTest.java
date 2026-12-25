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
package org.apache.wicket.util.tester;

import org.apache.wicket.Component;
import org.apache.wicket.ajax.AbstractDefaultAjaxBehavior;
import org.apache.wicket.ajax.AjaxRequestTarget;
import org.apache.wicket.mock.MockApplication;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BaseWicketTesterTest
{

	private BaseWicketTester tester;

	@BeforeEach
	public void before()
	{
		tester = new BaseWicketTester(new MockApplication());
	}

	@Test
	void ggetFirstComponentFromLastRenderedPageByWicketId_whenCallPrematurely_returnEmptyOptional()
	{
		// Arrange
		var cut = new DemoPanel("id");

		// Act
		var label = tester.getFirstComponentByWicketId("label");

		// Assert
		SoftAssertions.assertSoftly(sa -> {
			sa.assertThat(label).isEmpty();
		});
	}

	@Test
	void getFirstComponentFromLastRenderedPageByWicketId_whenComponentPresent_returnComponent()
	{
		// Arrange
		var cut = new DemoPanel("id");
		tester.startComponentInPage(cut);

		// Act
		var label = tester.getFirstComponentByWicketId("label");

		// Assert
		SoftAssertions.assertSoftly(sa -> {
			sa.assertThat(label).isPresent();
			sa.assertThat(label.get().getPath()).isEqualTo("0:id:label");
		});
	}

	@Test
	void getFirstComponentFromLastRenderedPageByWicketId_whenComponentNotPresent_returnEmptyOptional()
	{
		// Arrange
		var cut = new DemoPanel("id");
		tester.startComponentInPage(cut);

		// Act
		var label = tester.getFirstComponentByWicketId("asdf");

		// Assert
		SoftAssertions.assertSoftly(sa -> {
			sa.assertThat(label).isEmpty();
		});
	}

	@Test
	void getFirstComponentFromLastRenderedPageByWicketId_whenWicketIdNull_returnEmptyOptional()
	{
		// Arrange
		var cut = new DemoPanel("id");
		tester.startComponentInPage(cut);

		// Act
		var label = tester.getFirstComponentByWicketId(null);

		// Assert
		SoftAssertions.assertSoftly(sa -> {
			sa.assertThat(label).isEmpty();
		});
	}

	@Test
	void getFirstComponentFromLastRenderedPageByWicketId_whenWicketIdBlank_returnEmptyOptional()
	{
		// Arrange
		var cut = new DemoPanel("id");
		tester.startComponentInPage(cut);

		// Act
		var label = tester.getFirstComponentByWicketId(" ");

		// Assert
		SoftAssertions.assertSoftly(sa -> {
			sa.assertThat(label).isEmpty();
		});
	}

	@Test
	void getAllComponentsFromLastRenderedPageByWicketId_whenCallPrematurely_returnEmptyList()
	{
		// Arrange
		var cut = new DemoPanel("id");

		// Act
		var components = tester.getAllComponentsByWicketId("label");

		// Assert
		SoftAssertions.assertSoftly(sa -> {
			sa.assertThat(components).isEmpty();
		});
	}

	@Test
	void getAllComponentsFromLastRenderedPageByWicketId_whenMultipleComponentPresent_returnComponentList()
	{
		// Arrange
		var cut = new DemoPanel("id");
		tester.startComponentInPage(cut);

		// Act
		var components = tester.getAllComponentsByWicketId("label");

		// Assert
		SoftAssertions.assertSoftly(sa -> {
			sa.assertThat(components).hasSize(2);
			sa.assertThat(components).extracting(Component::getPath)
				.containsExactly("0:id:label", "0:id:otherPanel:label");
		});
	}

	@Test
	void getAllComponentsFromLastRenderedPageByWicketId_whenMultipleComponentPresent2_returnComponentList()
	{
		// Arrange
		var cut = new DemoPanel("id");
		tester.startComponentInPage(cut);

		// Act
		var components = tester.getAllComponentsByWicketId("content");

		// Assert
		SoftAssertions.assertSoftly(sa -> {
			sa.assertThat(components).hasSize(4);
			sa.assertThat(components).extracting(Component::getPath).containsExactly(
				"0:id:repeater:0:content",
				"0:id:repeater:1:content",
				"0:id:repeater:2:content",
				"0:id:repeater:3:content");
		});
	}

	@Test
	void getAllComponentsFromLastRenderedPageByWicketId_whenNoComponentPresent2_returnEmptyList()
	{
		// Arrange
		var cut = new DemoPanel("id");
		tester.startComponentInPage(cut);

		// Act
		var components = tester.getAllComponentsByWicketId("asdf");

		// Assert
		SoftAssertions.assertSoftly(sa -> {
			sa.assertThat(components).isEmpty();
		});
	}

	@Test
	void getAllComponentsFromLastRenderedPageByWicketId_whenWicketIdNull_returnEmptyList()
	{
		// Arrange
		var cut = new DemoPanel("id");
		tester.startComponentInPage(cut);

		// Act
		var components = tester.getAllComponentsByWicketId(null);

		// Assert
		SoftAssertions.assertSoftly(sa -> {
			sa.assertThat(components).isEmpty();
		});
	}

	@Test
	void getAllComponentsFromLastRenderedPageByWicketId_whenWicketIdBlank_returnEmptyList()
	{
		// Arrange
		var cut = new DemoPanel("id");
		tester.startComponentInPage(cut);

		// Act
		var components = tester.getAllComponentsByWicketId("");

		// Assert
		SoftAssertions.assertSoftly(sa -> {
			sa.assertThat(components).isEmpty();
		});
	}

	@Test
	void executeBehavior_whenSingleMatchingBehavior_executesBehavior()
	{
		// Arrange
		var executed = new AtomicBoolean(false);
		var cut = new DemoPanel("id");
		cut.add(new AbstractDefaultAjaxBehavior()
		{
			@Override
			protected void respond(AjaxRequestTarget target)
			{
				executed.set(true);
			}
		});
		tester.startComponentInPage(cut);

		// Act
		tester.executeBehavior(cut, AbstractDefaultAjaxBehavior.class);

		// Assert
		assertThat(executed).isTrue();
	}

	@Test
	void executeBehavior_whenNoMatchingBehavior_failsWithClearMessage()
	{
		// Arrange
		var cut = new DemoPanel("id");
		tester.startComponentInPage(cut);

		// Act & Assert
		assertThatThrownBy(() -> tester.executeBehavior(cut, AbstractDefaultAjaxBehavior.class))
			.isInstanceOf(AssertionError.class)
			.hasMessageContaining(AbstractDefaultAjaxBehavior.class.getName())
			.hasMessageContaining(cut.getPageRelativePath());
	}

	@Test
	void executeBehavior_whenMultipleMatchingBehaviors_failsWithClearMessage()
	{
		// Arrange
		var cut = new DemoPanel("id");
		cut.add(new AbstractDefaultAjaxBehavior()
		{
			@Override
			protected void respond(AjaxRequestTarget target)
			{
			}
		});
		cut.add(new AbstractDefaultAjaxBehavior()
		{
			@Override
			protected void respond(AjaxRequestTarget target)
			{
			}
		});
		tester.startComponentInPage(cut);

		// Act & Assert
		assertThatThrownBy(() -> tester.executeBehavior(cut, AbstractDefaultAjaxBehavior.class))
			.isInstanceOf(AssertionError.class)
			.hasMessageContaining("Multiple behaviors (2)")
			.hasMessageContaining(AbstractDefaultAjaxBehavior.class.getName())
			.hasMessageContaining(cut.getPageRelativePath());
	}

	@Test
	void executeBehavior_whenNullArguments_throwsIllegalArgumentException()
	{
		// Arrange
		var cut = new DemoPanel("id");

		// Act & Assert
		assertThatThrownBy(() -> tester.executeBehavior(null, AbstractDefaultAjaxBehavior.class))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> tester.executeBehavior(cut, null))
			.isInstanceOf(IllegalArgumentException.class);
	}

}