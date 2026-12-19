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
package org.apache.wicket.protocol.http;

import java.io.File;

import org.apache.wicket.ajax.AjaxRequestTarget;
import org.apache.wicket.ajax.markup.html.AjaxLink;
import org.apache.wicket.markup.html.WebPage;
import org.apache.wicket.markup.html.image.Image;
import org.apache.wicket.markup.html.link.DownloadLink;
import org.apache.wicket.markup.html.link.Link;
import org.apache.wicket.markup.html.link.ResourceLink;
import org.apache.wicket.request.flow.ResetResponseException;
import org.apache.wicket.request.handler.EmptyRequestHandler;
import org.apache.wicket.request.handler.TextRequestHandler;
import org.apache.wicket.request.http.flow.AbortWithHttpErrorCodeException;
import org.apache.wicket.request.resource.ByteArrayResource;
import org.apache.wicket.request.resource.IResource;

/**
 * A page with a link for every kind of response {@link ContentTypeOptionsTest} looks at.
 */
public class ContentTypeOptionsPage extends WebPage
{
	private static final long serialVersionUID = 1L;

	static final IResource TEXT = new ByteArrayResource("text/plain", new byte[] { 'a' });

	static final IResource WITHOUT_TYPE = new ByteArrayResource("text/plain", new byte[] { 'a' })
	{
		private static final long serialVersionUID = 1L;

		@Override
		protected ResourceResponse newResourceResponse(Attributes attributes)
		{
			return super.newResourceResponse(attributes).setContentType(null);
		}
	};

	static final IResource WITH_ERROR = new ByteArrayResource("text/plain", new byte[] { 'a' })
	{
		private static final long serialVersionUID = 1L;

		@Override
		protected ResourceResponse newResourceResponse(Attributes attributes)
		{
			return super.newResourceResponse(attributes).setError(404);
		}
	};

	public ContentTypeOptionsPage(File file)
	{
		add(new AjaxLink<Void>("ajax")
		{
			private static final long serialVersionUID = 1L;

			@Override
			public void onClick(AjaxRequestTarget target)
			{
				target.add(this);
			}
		}.setOutputMarkupId(true));
		add(new ResourceLink<Void>("resource", TEXT));
		add(new ResourceLink<Void>("withoutType", WITHOUT_TYPE));
		add(new Image("image", new ByteArrayResource("image/png", new byte[] { 1 })));
		add(new DownloadLink("download", file));
		add(new Link<Void>("redirect")
		{
			private static final long serialVersionUID = 1L;

			@Override
			public void onClick()
			{
				setResponsePage(new ContentTypeOptionsPage(file));
			}
		});
		add(new Link<Void>("text")
		{
			private static final long serialVersionUID = 1L;

			@Override
			public void onClick()
			{
				getRequestCycle().scheduleRequestHandlerAfterCurrent(
					new TextRequestHandler("text/plain", "UTF-8", "a"));
			}
		});
		add(new Link<Void>("empty")
		{
			private static final long serialVersionUID = 1L;

			@Override
			public void onClick()
			{
				getRequestCycle().scheduleRequestHandlerAfterCurrent(new EmptyRequestHandler());
			}
		});
		add(new Link<Void>("reset")
		{
			private static final long serialVersionUID = 1L;

			@Override
			public void onClick()
			{
				throw new ResetResponseException(new EmptyRequestHandler())
				{
					private static final long serialVersionUID = 1L;
				};
			}
		});
		add(new Link<Void>("notFound")
		{
			private static final long serialVersionUID = 1L;

			@Override
			public void onClick()
			{
				throw new AbortWithHttpErrorCodeException(404);
			}
		});
		add(new Link<Void>("failure")
		{
			private static final long serialVersionUID = 1L;

			@Override
			public void onClick()
			{
				throw new IllegalStateException("on purpose");
			}
		});
	}
}
