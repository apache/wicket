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
package org.apache.wicket.browser.harness;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ArgumentsSource;

/**
 * Runs a test with every combination of the {@link Browser#selected() selected browsers}, the
 * given protocols and the given engines, passed as the arguments {@code (Browser, Protocol,
 * Engine)}.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@ParameterizedTest(name = "{0}, {1}, {2}")
@ArgumentsSource(MatrixProvider.class)
public @interface BrowserMatrix {
	/**
	 * @return the protocols to run the test with
	 */
	Protocol[] protocols() default { Protocol.HTTP, Protocol.H1, Protocol.H2 };

	/**
	 * @return the engines to run the test with
	 */
	Engine[] engines() default { Engine.JQUERY, Engine.VANILLA };
}
