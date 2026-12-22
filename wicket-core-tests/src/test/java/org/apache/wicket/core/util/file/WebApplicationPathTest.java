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
package org.apache.wicket.core.util.file;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.net.URI;
import java.net.URL;
import jakarta.servlet.ServletContext;

import org.apache.wicket.util.resource.IResourceStream;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;

/**
 * @since 1.5.5
 */
class WebApplicationPathTest
{
	@Test
	void doNotServeResourcesFromWebInf() throws Exception
	{
		URL webUrl = URI.create("file://dummyFile").toURL();

		ServletContext context = Mockito.mock(ServletContext.class);
		Mockito.when(context.getResource(ArgumentMatchers.any(String.class))).thenReturn(webUrl);

		WebApplicationPath path = new WebApplicationPath(context, "");
		IResourceStream resourceStream = path.find(String.class, "WEB-INF/web.xml");
		assertNull(resourceStream);
		assertNull(path.find(String.class, "web-inf/web.xml"));
		assertNull(path.find(String.class, "Web-Inf/classes/app.properties"));
		assertNull(path.find(String.class, "/WEB-INF/web.xml"));
		assertNull(path.find(String.class, "//WEB-INF/web.xml"));
		assertNull(path.find(String.class, "./WEB-INF/web.xml"));
		assertNull(path.find(String.class, "foo/../WEB-INF/web.xml"));
		assertNull(path.find(String.class, "WEB-INF\\web.xml"));
		assertNull(path.find(String.class, "WEB-INF"));
		assertNull(path.find(String.class, "../WEB-INF/web.xml"));
		assertNull(path.find(String.class, "any/other\0/resource"));
		assertNull(path.find(String.class, ""));
		assertNull(path.find(String.class, null));

		IResourceStream otherResourceStream = path.find(String.class, "any/other/resource");
		assertNotNull(otherResourceStream);

		WebApplicationPath subPath = new WebApplicationPath(context, "markupFolder");
		assertNull(subPath.find(String.class, "../WEB-INF/web.xml"));
		assertNull(subPath.find(String.class, "../outside.html"));
		assertNotNull(subPath.find(String.class, "sub/../page.html"));
	}
}
