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
package org.apache.wicket.extensions.markup.html.image.resource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import javax.imageio.ImageIO;

import org.apache.wicket.Session;
import org.apache.wicket.authorization.IAuthorizationStrategy;
import org.apache.wicket.markup.Markup;
import org.apache.wicket.markup.html.image.Image;
import org.apache.wicket.markup.html.image.resource.DefaultButtonImageResource;
import org.apache.wicket.protocol.http.mock.MockHttpServletRequest;
import org.apache.wicket.protocol.http.servlet.ServletWebRequest;
import org.apache.wicket.request.mapper.parameter.PageParameters;
import org.apache.wicket.request.resource.ByteArrayResource;
import org.apache.wicket.request.resource.DynamicImageResource;
import org.apache.wicket.request.resource.IResource;
import org.apache.wicket.request.resource.ResourceReference;
import org.apache.wicket.resource.FileSystemResource;
import org.apache.wicket.util.tester.TagTester;
import org.apache.wicket.util.tester.WicketTestCase;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * @author Pedro Santos
 */
public class ThumbnailImageResourceTest extends WicketTestCase
{
	private static byte[] solidPng(Color color) throws IOException
	{
		BufferedImage img = new BufferedImage(20, 20, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = img.createGraphics();
		try
		{
			g.setColor(color);
			g.fillRect(0, 0, 20, 20);
		}
		finally
		{
			g.dispose();
		}
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		ImageIO.write(img, "png", out);
		return out.toByteArray();
	}

	private static int centerRgb(byte[] pngBytes) throws IOException
	{
		BufferedImage img = ImageIO.read(new ByteArrayInputStream(pngBytes));
		return img.getRGB(img.getWidth() / 2, img.getHeight() / 2);
	}

	/**
	 * <a href="https://issues.apache.org/jira/browse/WICKET-3649">WICKET-3649</a>
	 * 
	 * @throws IOException
	 */
	@Test
	public void testThumbnailImageResource() throws IOException
	{
		DefaultButtonImageResource unscaled = new DefaultButtonImageResource(60, 60, "");
		unscaled.setFormat("jpg");
		ThumbnailImageResource scaledImageResource = new ThumbnailImageResource(unscaled, 30);

		tester.startResource(scaledImageResource);

		byte[] response = tester.getLastResponse().getBinaryContent();
		InputStream in = new ByteArrayInputStream(response);
		BufferedImage scaledImage = ImageIO.read(in);

		assertEquals(30, scaledImage.getWidth());
		assertEquals(30, scaledImage.getHeight());
	}

	@Test
	public void checksAuthorizationOnWrappedResource() throws IOException
	{
		byte[] png = solidPng(Color.RED);
		AtomicBoolean responded = new AtomicBoolean(false);
		IResource wrapped = attributes -> {
			responded.set(true);
			new ByteArrayResource("image/png", png).respond(attributes);
		};
		AtomicBoolean allowed = new AtomicBoolean(false);
		AtomicReference<String> seenParam = new AtomicReference<>();

		tester.getApplication().getSecuritySettings().setAuthorizationStrategy(
			new IAuthorizationStrategy.AllowAllAuthorizationStrategy()
			{
				@Override
				public boolean isResourceAuthorized(IResource resource, PageParameters parameters)
				{
					if (resource == wrapped)
					{
						seenParam.set(parameters.get("id").toOptionalString());
						return allowed.get();
					}
					return true;
				}
			});

		ThumbnailImageResource thumb = new ThumbnailImageResource(wrapped, 10);
		tester.getApplication().mountResource("/thumb", new ResourceReference("thumb")
		{
			private static final long serialVersionUID = 1L;

			@Override
			public IResource getResource()
			{
				return thumb;
			}
		});

		tester.executeUrl("thumb?id=42");
		assertEquals(403, tester.getLastResponse().getStatus());
		assertEquals("42", seenParam.get());
		assertFalse(responded.get());
	}

	@Test
	public void checksAuthorizationOnConditionalRequest() throws IOException
	{
		IResource wrapped = new ByteArrayResource("image/png", solidPng(Color.RED));
		tester.getApplication().getSecuritySettings().setAuthorizationStrategy(
			new IAuthorizationStrategy.AllowAllAuthorizationStrategy()
			{
				@Override
				public boolean isResourceAuthorized(IResource resource, PageParameters parameters)
				{
					return resource != wrapped;
				}
			});

		ThumbnailImageResource thumb = new ThumbnailImageResource(wrapped, 10);
		tester.getRequest().addDateHeader("If-Modified-Since",
			Instant.now().plus(1, ChronoUnit.DAYS).toEpochMilli());
		tester.startResource(thumb);

		assertEquals(403, tester.getLastResponse().getStatus());
	}

	@Test
	public void directScalingAuthorizesOriginalBeforeReading() throws IOException
	{
		byte[] png = solidPng(Color.RED);
		AtomicBoolean responded = new AtomicBoolean(false);
		IResource wrapped = attributes -> {
			responded.set(true);
			new ByteArrayResource("image/png", png).respond(attributes);
		};
		tester.getApplication().getSecuritySettings().setAuthorizationStrategy(
			new IAuthorizationStrategy.AllowAllAuthorizationStrategy()
			{
				@Override
				public boolean isResourceAuthorized(IResource resource, PageParameters parameters)
				{
					return resource != wrapped;
				}
			});
		ThumbnailImageResource thumb = new ThumbnailImageResource(wrapped, 10)
		{
			private static final long serialVersionUID = 1L;

			@Override
			protected ResourceResponse newResourceResponse(Attributes attributes)
			{
				getScaledImageInstance(attributes);
				return super.newResourceResponse(attributes);
			}
		};

		tester.startResource(thumb);

		assertEquals(403, tester.getLastResponse().getStatus());
		assertFalse(responded.get());
	}

	@Test
	public void reevaluatesAuthorizationOnSubsequentRequests() throws IOException
	{
		IResource wrapped = new ByteArrayResource("image/png", solidPng(Color.RED));
		AtomicBoolean allowed = new AtomicBoolean(true);

		tester.getApplication().getSecuritySettings().setAuthorizationStrategy(
			new IAuthorizationStrategy.AllowAllAuthorizationStrategy()
			{
				@Override
				public boolean isResourceAuthorized(IResource resource, PageParameters parameters)
				{
					return resource != wrapped || allowed.get();
				}
			});

		ThumbnailImageResource thumb = new ThumbnailImageResource(wrapped, 10);
		tester.startResource(thumb);
		assertEquals(200, tester.getLastResponse().getStatus());

		allowed.set(false);
		tester.startResource(thumb);
		assertEquals(403, tester.getLastResponse().getStatus());
	}

	@Test
	public void doesNotShareThumbnailAcrossParameters() throws IOException
	{
		byte[] redPng = solidPng(Color.RED);
		byte[] bluePng = solidPng(Color.BLUE);
		IResource parameterized = new DynamicImageResource("png")
		{
			private static final long serialVersionUID = 1L;

			@Override
			protected byte[] getImageData(Attributes attributes)
			{
				String color = attributes.getParameters().get("color").toString("red");
				return "blue".equals(color) ? bluePng : redPng;
			}
		};

		ThumbnailImageResource thumb = new ThumbnailImageResource(parameterized, 10);
		tester.getApplication().mountResource("/param-thumb", new ResourceReference("param-thumb")
		{
			private static final long serialVersionUID = 1L;

			@Override
			public IResource getResource()
			{
				return thumb;
			}
		});

		tester.executeUrl("param-thumb?color=red");
		assertEquals(200, tester.getLastResponse().getStatus());
		assertEquals(Color.RED.getRGB(), centerRgb(tester.getLastResponse().getBinaryContent()));

		tester.executeUrl("param-thumb?color=blue");
		assertEquals(200, tester.getLastResponse().getStatus());
		assertEquals(Color.BLUE.getRGB(), centerRgb(tester.getLastResponse().getBinaryContent()));
	}

	@Test
	public void doesNotShareThumbnailAcrossSessions() throws IOException
	{
		byte[] redPng = solidPng(Color.RED);
		byte[] greenPng = solidPng(Color.GREEN);
		IResource perSession = new DynamicImageResource("png")
		{
			private static final long serialVersionUID = 1L;

			@Override
			protected byte[] getImageData(Attributes attributes)
			{
				Object color = Session.get().getAttribute("avatarColor");
				return "green".equals(color) ? greenPng : redPng;
			}
		};

		ThumbnailImageResource thumb = new ThumbnailImageResource(perSession, 10);
		tester.getApplication().mountResource("/user-thumb", new ResourceReference("user-thumb")
		{
			private static final long serialVersionUID = 1L;

			@Override
			public IResource getResource()
			{
				return thumb;
			}
		});

		tester.getSession().bind();
		tester.getSession().setAttribute("avatarColor", "red");
		tester.executeUrl("user-thumb");
		assertEquals(200, tester.getLastResponse().getStatus());
		assertEquals(Color.RED.getRGB(), centerRgb(tester.getLastResponse().getBinaryContent()));

		tester.getSession().invalidateNow();
		tester.getSession().bind();
		tester.getSession().setAttribute("avatarColor", "green");
		tester.executeUrl("user-thumb");
		assertEquals(200, tester.getLastResponse().getStatus());
		assertEquals(Color.GREEN.getRGB(), centerRgb(tester.getLastResponse().getBinaryContent()));
	}

	@Test
	public void returnsNotModifiedWithoutRescalingWhenOriginalIsUnchanged() throws IOException
	{
		AtomicReference<byte[]> currentOriginal = new AtomicReference<>(solidPng(Color.RED));
		AtomicInteger readCount = new AtomicInteger();
		AtomicInteger scaleCount = new AtomicInteger();

		IResource wrapped = attributes -> {
			readCount.incrementAndGet();
			new ByteArrayResource("image/png", currentOriginal.get()).respond(attributes);
		};

		ThumbnailImageResource thumb = new ThumbnailImageResource(wrapped, 10)
		{
			private static final long serialVersionUID = 1L;

			@Override
			protected BufferedImage getScaledImageInstance(Attributes attributes)
			{
				scaleCount.incrementAndGet();
				return super.getScaledImageInstance(attributes);
			}
		};

		tester.getApplication().mountResource("/cached-thumb", new ResourceReference("cached-thumb")
		{
			private static final long serialVersionUID = 1L;

			@Override
			public IResource getResource()
			{
				return thumb;
			}
		});

		tester.executeUrl("cached-thumb");
		assertEquals(200, tester.getLastResponse().getStatus());
		String lastModified = tester.getLastResponse().getHeader("Last-Modified");
		assertNotNull(lastModified);
		assertEquals(1, readCount.get());
		assertEquals(1, scaleCount.get());

		MockHttpServletRequest conditionalRequest = new MockHttpServletRequest(
			tester.getApplication(), tester.getHttpSession(), tester.getServletContext())
		{
			@Override
			public long getDateHeader(String name)
			{
				String value = getHeader(name);
				if (value == null)
				{
					return -1;
				}
				return ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME)
					.toInstant().toEpochMilli();
			}
		};
		conditionalRequest.addHeader("If-Modified-Since", lastModified);
		tester.setRequest(conditionalRequest);
		tester.executeUrl("cached-thumb");

		assertEquals(304, tester.getLastResponse().getStatus());
		assertEquals(2, readCount.get());
		assertEquals(1, scaleCount.get());

		currentOriginal.set(solidPng(Color.BLUE));
		tester.setRequest(new MockHttpServletRequest(tester.getApplication(),
			tester.getHttpSession(), tester.getServletContext()));
		tester.executeUrl("cached-thumb");
		assertEquals(200, tester.getLastResponse().getStatus());
		assertEquals(3, readCount.get());
		assertEquals(2, scaleCount.get());
		assertEquals(Color.BLUE.getRGB(), centerRgb(tester.getLastResponse().getBinaryContent()));
	}

	@Test
	public void conditionalRequestUsesItsOwnThumbnailTimestamp() throws IOException
	{
		byte[] png = solidPng(Color.RED);
		ThumbnailImageResource thumb = new ThumbnailImageResource(
			new ByteArrayResource("image/png", png), 10)
		{
			private static final long serialVersionUID = 1L;

			@Override
			protected void setLastModifiedTime(Instant time)
			{
				super.setLastModifiedTime(time.minus(2, ChronoUnit.DAYS));
			}
		};
		tester.getRequest().addDateHeader("If-Modified-Since",
			Instant.now().minus(1, ChronoUnit.DAYS).toEpochMilli());

		tester.startResource(thumb);

		assertEquals(200, tester.getLastResponse().getStatus());
		assertEquals(Color.RED.getRGB(), centerRgb(tester.getLastResponse().getBinaryContent()));
	}

	@Test
	public void internalReadPreservesServletRequestAndHidesOriginalReadHeaders() throws IOException
	{
		byte[] png = solidPng(Color.RED);
		AtomicReference<ServletWebRequest> original = new AtomicReference<>();
		IResource wrapped = attributes -> {
			ServletWebRequest internal = (ServletWebRequest)attributes.getRequest();
			ServletWebRequest incoming = original.get();
			assertEquals(incoming.getContextPath(), internal.getContextPath());
			assertEquals(incoming.getFilterPath(), internal.getFilterPath());
			assertEquals(incoming.getPrefixToContextPath(), internal.getPrefixToContextPath());
			assertEquals(incoming.getFilterPrefix(), internal.getFilterPrefix());
			assertEquals(incoming.getOriginalUrl(), internal.getOriginalUrl());
			assertSame(incoming.getPostParameters(), internal.getPostParameters());
			assertEquals("visible", internal.getContainerRequest().getHeader("X-Test"));
			assertNull(internal.getContainerRequest().getHeader("If-None-Match"));
			assertNull(internal.getHeader("If-Modified-Since"));
			assertEquals(-1, internal.getContainerRequest().getDateHeader("If-Modified-Since"));
			assertFalse(internal.getContainerRequest().getHeaders("If-None-Match")
				.hasMoreElements());
			assertNull(internal.getContainerRequest().getHeader("Range"));
			assertNull(internal.getContainerRequest().getHeader("If-Range"));
			assertFalse(Collections.list(internal.getContainerRequest().getHeaderNames()).stream()
				.anyMatch(name -> "If-None-Match".equalsIgnoreCase(name) ||
					"If-Modified-Since".equalsIgnoreCase(name) ||
					"Range".equalsIgnoreCase(name) || "If-Range".equalsIgnoreCase(name)));
			new ByteArrayResource("image/png", png).respond(attributes);
		};
		ThumbnailImageResource thumb = new ThumbnailImageResource(wrapped, 10)
		{
			private static final long serialVersionUID = 1L;

			@Override
			protected ResourceResponse newResourceResponse(Attributes attributes)
			{
				original.set((ServletWebRequest)attributes.getRequest());
				return super.newResourceResponse(attributes);
			}
		};
		tester.getRequest().addHeader("X-Test", "visible");
		tester.getRequest().addHeader("If-None-Match", "old-image");
		tester.getRequest().addDateHeader("If-Modified-Since",
			Instant.now().minus(1, ChronoUnit.DAYS).toEpochMilli());
		tester.getRequest().addHeader("Range", "bytes=0-49");
		tester.getRequest().addHeader("If-Range", "old-image");

		tester.startResource(thumb);

		assertEquals(200, tester.getLastResponse().getStatus());
		assertEquals(Color.RED.getRGB(), centerRgb(tester.getLastResponse().getBinaryContent()));
	}

	@Test
	public void rangeRequestReadsWholeOriginal(@TempDir Path tempDir) throws IOException
	{
		Path original = tempDir.resolve("original.png");
		Files.write(original, solidPng(Color.RED));
		ThumbnailImageResource thumb = new ThumbnailImageResource(new FileSystemResource(original),
			10);
		tester.getRequest().addHeader("range", "bytes=0-49");

		tester.startResource(thumb);

		assertEquals(200, tester.getLastResponse().getStatus());
		byte[] thumbnail = tester.getLastResponse().getBinaryContent();
		assertEquals(Color.RED.getRGB(), centerRgb(thumbnail));
		assertEquals(10, ImageIO.read(new ByteArrayInputStream(thumbnail)).getWidth());
	}

	@Test
	public void imageComponentListenerRefusesWhenWrappedResourceIsUnauthorized() throws IOException
	{
		byte[] png = solidPng(Color.RED);
		AtomicBoolean responded = new AtomicBoolean(false);
		AtomicBoolean allowed = new AtomicBoolean(true);

		IResource wrapped = attributes -> {
			responded.set(true);
			new ByteArrayResource("image/png", png).respond(attributes);
		};

		tester.getApplication().getSecuritySettings().setAuthorizationStrategy(
			new IAuthorizationStrategy.AllowAllAuthorizationStrategy()
			{
				@Override
				public boolean isResourceAuthorized(IResource resource, PageParameters parameters)
				{
					return resource != wrapped || allowed.get();
				}
			});

		ThumbnailImageResource thumb = new ThumbnailImageResource(wrapped, 10);
		tester.startComponentInPage(new Image("img", thumb),
			Markup.of("<img wicket:id=\"img\" />"));

		TagTester imgTag = tester.getTagByWicketId("img");
		assertNotNull(imgTag);
		String listenerUrl = imgTag.getAttribute("src");
		assertNotNull(listenerUrl);

		tester.executeUrl(listenerUrl);
		assertEquals(200, tester.getLastResponse().getStatus());
		assertTrue(responded.get());

		responded.set(false);
		allowed.set(false);
		tester.executeUrl(listenerUrl);
		assertEquals(403, tester.getLastResponse().getStatus());
		assertFalse(responded.get());
	}
}
