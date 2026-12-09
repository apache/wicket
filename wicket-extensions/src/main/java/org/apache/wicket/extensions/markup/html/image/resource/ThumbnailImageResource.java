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

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.nio.charset.Charset;
import jakarta.servlet.http.Cookie;
import javax.imageio.ImageIO;
import org.apache.wicket.WicketRuntimeException;
import org.apache.wicket.authorization.IAuthorizationStrategy;
import org.apache.wicket.request.IRequestParameters;
import org.apache.wicket.request.Request;
import org.apache.wicket.request.Url;
import org.apache.wicket.request.handler.resource.ResourceRequestHandler;
import org.apache.wicket.request.http.WebRequest;
import org.apache.wicket.request.resource.DynamicImageResource;
import org.apache.wicket.request.resource.IResource;
import org.apache.wicket.response.ByteArrayResponse;
import org.apache.wicket.util.io.IOUtils;
import org.apache.wicket.util.lang.Args;

/**
 * Image resource that dynamically scales the given original resource to a thumbnail. It is scaled
 * either using the given maxSize as width or height, depending on its shape. If both the width and
 * height are less than maxSize, no scaling is performed.
 * <p>
 * The {@link IAuthorizationStrategy} is asked about the original resource on every request, with
 * the parameters of the thumbnail request, and a refusal refuses the thumbnail. The original is
 * read on every request too, and is scaled again only when its content has changed.
 * 
 * @author Eelco Hillenius
 * @author Eugene Kamenev
 */

public class ThumbnailImageResource extends DynamicImageResource
{
	private static final long serialVersionUID = 1L;

	private static final ThreadLocal<byte[]> CURRENT_ORIGINAL_BYTES = new ThreadLocal<>();

	private static final ThreadLocal<byte[]> CURRENT_THUMBNAIL = new ThreadLocal<>();

	/** the unscaled, original image resource. */
	private final IResource unscaledImageResource;

	/** maximum size (width or height) for resize operation. */
	private final int maxSize;

	/** content-keyed cache entry for the scaled thumbnail. */
	private transient volatile CachedThumbnail cachedThumbnail;

	private static final class CachedThumbnail
	{
		private final byte[] digest;
		private final byte[] thumbnail;
		private final Instant createdAt;

		private CachedThumbnail(byte[] digest, byte[] thumbnail, Instant createdAt)
		{
			this.digest = digest;
			this.thumbnail = thumbnail;
			this.createdAt = createdAt;
		}
	}

	/**
	 * Construct.
	 * 
	 * @param unscaledImageResource
	 *            the unscaled, original image resource. Must be not null
	 * @param maxSize
	 *            maximum size (width or height) for resize operation
	 */
	public ThumbnailImageResource(final IResource unscaledImageResource, final int maxSize)
	{
		Args.notNull(unscaledImageResource, "unscaledImageResource");
		
		this.unscaledImageResource = unscaledImageResource;
		this.maxSize = maxSize;
	}

	@Override
	protected ResourceResponse newResourceResponse(final Attributes attributes)
	{
		ResourceRequestHandler handler = new ResourceRequestHandler(unscaledImageResource,
			attributes.getParameters());
		Attributes dispatchAttributes = new Attributes(unconditionalRequest(attributes.getRequest()),
			new ByteArrayResponse(), handler.getPageParameters());
		unscaledImageResource.respond(dispatchAttributes);
		byte[] originalBytes = ((ByteArrayResponse)dispatchAttributes.getResponse()).getBytes();
		byte[] digest = sha256(originalBytes);

		CachedThumbnail entry = cachedThumbnail;
		if (entry == null || !MessageDigest.isEqual(entry.digest, digest))
		{
			final BufferedImage image;
			byte[] previousOriginal = CURRENT_ORIGINAL_BYTES.get();
			CURRENT_ORIGINAL_BYTES.set(originalBytes);
			try
			{
				image = getScaledImageInstance(dispatchAttributes);
			}
			finally
			{
				if (previousOriginal == null)
				{
					CURRENT_ORIGINAL_BYTES.remove();
				}
				else
				{
					CURRENT_ORIGINAL_BYTES.set(previousOriginal);
				}
			}
			entry = new CachedThumbnail(digest, toImageData(image), Instant.now());
			cachedThumbnail = entry;
		}
		setLastModifiedTime(entry.createdAt);

		byte[] previousThumbnail = CURRENT_THUMBNAIL.get();
		CURRENT_THUMBNAIL.set(entry.thumbnail);
		try
		{
			ResourceResponse response = super.newResourceResponse(attributes);
			response.setLastModified(entry.createdAt);
			return response;
		}
		finally
		{
			if (previousThumbnail == null)
			{
				CURRENT_THUMBNAIL.remove();
			}
			else
			{
				CURRENT_THUMBNAIL.set(previousThumbnail);
			}
		}
	}

	private static Request unconditionalRequest(Request request)
	{
		if (!(request instanceof WebRequest webRequest))
		{
			return request;
		}
		return new WebRequest()
		{
			@Override
			public Url getUrl()
			{
				return webRequest.getUrl();
			}

			@Override
			public Url getOriginalUrl()
			{
				return webRequest.getOriginalUrl();
			}

			@Override
			public IRequestParameters getPostParameters()
			{
				return webRequest.getPostParameters();
			}

			@Override
			public List<Cookie> getCookies()
			{
				return webRequest.getCookies();
			}

			@Override
			public Instant getDateHeader(String name)
			{
				return isConditionalHeader(name) ? null : webRequest.getDateHeader(name);
			}

			@Override
			public Locale getLocale()
			{
				return webRequest.getLocale();
			}

			@Override
			public String getHeader(String name)
			{
				return isConditionalHeader(name) ? null : webRequest.getHeader(name);
			}

			@Override
			public List<String> getHeaders(String name)
			{
				return isConditionalHeader(name) ? Collections.emptyList()
					: webRequest.getHeaders(name);
			}

			@Override
			public Charset getCharset()
			{
				return webRequest.getCharset();
			}

			@Override
			public Url getClientUrl()
			{
				return webRequest.getClientUrl();
			}

			@Override
			public Object getContainerRequest()
			{
				return webRequest.getContainerRequest();
			}

			@Override
			public boolean shouldPreserveClientUrl()
			{
				return webRequest.shouldPreserveClientUrl();
			}

			@Override
			public WebRequest cloneWithUrl(Url url)
			{
				return unconditionalRequest(webRequest.cloneWithUrl(url)) instanceof WebRequest wrapped
					? wrapped
					: super.cloneWithUrl(url);
			}

			private boolean isConditionalHeader(String name)
			{
				return "If-Modified-Since".equalsIgnoreCase(name) ||
					"If-None-Match".equalsIgnoreCase(name);
			}
		};
	}

	private static byte[] sha256(byte[] data)
	{
		try
		{
			return MessageDigest.getInstance("SHA-256").digest(data);
		}
		catch (NoSuchAlgorithmException e)
		{
			throw new IllegalStateException("SHA-256 unavailable", e);
		}
	}

	/**
	 * @return The image data for this dynamic image
	 */
	@Override
	protected byte[] getImageData(final Attributes attributes)
	{
		byte[] cached = CURRENT_THUMBNAIL.get();
		if (cached != null)
		{
			return cached;
		}
		final BufferedImage image = getScaledImageInstance(attributes);
		return toImageData(image);
	}

	/**
	 * get resized image instance.
	 * 
	 * @param attributes
	 * 
	 * @return BufferedImage
	 */
	protected BufferedImage getScaledImageInstance(final Attributes attributes)
	{
		byte[] originalBytes = CURRENT_ORIGINAL_BYTES.get();
		if (originalBytes == null)
		{
			ByteArrayResponse byteResponse = new ByteArrayResponse();
			Attributes dispatchAttributes = new Attributes(attributes.getRequest(), byteResponse,
				attributes.getParameters());
			unscaledImageResource.respond(dispatchAttributes);
			originalBytes = byteResponse.getBytes();
		}
		InputStream is = null;
		BufferedImage originalImage = null;
		try
		{
			// read original image
			is = new ByteArrayInputStream(originalBytes);
			originalImage = ImageIO.read(is);
			if (originalImage == null)
			{
				throw new IOException("Unable to read unscaled image");
			}
		}
		catch (IOException e)
		{
			throw new WicketRuntimeException(e);
		}
		finally
		{
			IOUtils.closeQuietly(is);
		}

		int originalWidth = originalImage.getWidth();
		int originalHeight = originalImage.getHeight();

		if ((originalWidth > maxSize) || (originalHeight > maxSize))
		{
			final int newWidth;
			final int newHeight;

			if (originalWidth > originalHeight)
			{
				newWidth = maxSize;
				newHeight = (maxSize * originalHeight) / originalWidth;
			}
			else
			{
				newWidth = (maxSize * originalWidth) / originalHeight;
				newHeight = maxSize;
			}

			// http://today.java.net/pub/a/today/2007/04/03/perils-of-image-getscaledinstance.html
			BufferedImage dimg = new BufferedImage(newWidth, newHeight, originalImage.getType());
			Graphics2D g = dimg.createGraphics();
			try
			{
				g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
					RenderingHints.VALUE_INTERPOLATION_BILINEAR);
				g.drawImage(originalImage, 0, 0, newWidth, newHeight, 0, 0, originalWidth,
					originalHeight, null);
			}
			finally
			{
				g.dispose();
			}

			return dimg;
		}

		// no need for resizing
		return originalImage;
	}

}
