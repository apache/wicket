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
package org.apache.wicket.markup.html.form.validation;

import java.util.Map;

import org.apache.wicket.markup.html.form.FormComponent;

/**
 * Validates that the input of two form components is identical. Errors are reported on the second
 * form component with key 'EqualPasswordInputValidator' and the variables:
 * <ul>
 * <li>${name}: the name of the component</li>
 * <li>${label(n)}: the label of the component - either comes from FormComponent.labelModel or
 * resource key [form-id].[form-component-id] in that order</li>
 * </ul>
 * ${input(n)} is not available, because the variables are stored with the page.
 * 
 * @author Igor Vaynberg (ivaynberg)
 */
public class EqualPasswordInputValidator extends EqualInputValidator
{
	/**
	 * 
	 */
	private static final long serialVersionUID = 1L;


	/**
	 * Construct.
	 * 
	 * @param formComponent1
	 * @param formComponent2
	 */
	public EqualPasswordInputValidator(FormComponent<?> formComponent1,
		FormComponent<?> formComponent2)
	{
		super(formComponent1, formComponent2);
	}

	/**
	 * Leaves out the entered passwords, because the error that holds the variables is serialized
	 * with the page.
	 */
	@Override
	protected Map<String, Object> variablesMap()
	{
		Map<String, Object> variables = super.variablesMap();
		variables.remove("input0");
		variables.remove("input1");
		return variables;
	}
}