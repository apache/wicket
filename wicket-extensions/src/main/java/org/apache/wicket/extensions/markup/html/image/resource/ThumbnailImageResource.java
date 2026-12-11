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
import java.util.Enumeration;
import java.util.List;

import javax.imageio.ImageIO;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;

import org.apache.wicket.WicketRuntimeException;
import org.apache.wicket.authorization.IAuthorizationStrategy;
import org.apache.wicket.protocol.http.servlet.ServletWebRequest;
import org.apache.wicket.request.IRequestParameters;
import org.apache.wicket.request.Request;
import org.apache.wicket.request.Url;
import org.apache.wicket.request.cycle.RequestCycle;
import org.apache.wicket.request.handler.resource.ResourceRequestHandler;
import org.apache.wicket.request.resource.ContentDisposition;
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
		byte[] originalBytes = readOriginal(attributes);
		byte[] digest = sha256(originalBytes);

		CachedThumbnail entry = cachedThumbnail;
		if (entry == null || !MessageDigest.isEqual(entry.digest, digest))
		{
			final BufferedImage image;
			byte[] previousOriginal = CURRENT_ORIGINAL_BYTES.get();
			CURRENT_ORIGINAL_BYTES.set(originalBytes);
			try
			{
				image = getScaledImageInstance(attributes);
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
		ResourceResponse response = new ResourceResponse();
		response.setLastModified(entry.createdAt);
		if (response.dataNeedsToBeWritten(attributes))
		{
			response.setContentDisposition(ContentDisposition.INLINE);
			response.setContentType("image/" + getFormat());
			byte[] thumbnail = entry.thumbnail;
			response.setWriteCallback(new WriteCallback()
			{
				@Override
				public void writeData(Attributes attributes)
				{
					attributes.getResponse().write(thumbnail);
				}
			});
			configureResponse(response, attributes);
		}
		return response;
	}

	private byte[] readOriginal(Attributes attributes)
	{
		ResourceRequestHandler handler = new ResourceRequestHandler(unscaledImageResource,
			attributes.getParameters());
		RequestCycle cycle = RequestCycle.get();
		cycle.setMetaData(CONTENT_RANGE_STARTBYTE, null);
		cycle.setMetaData(CONTENT_RANGE_ENDBYTE, null);
		ByteArrayResponse original = new ByteArrayResponse();
		unscaledImageResource.respond(new Attributes(originalReadRequest(attributes.getRequest()),
			original, handler.getPageParameters()));
		return original.getBytes();
	}

	private static Request originalReadRequest(Request request)
	{
		if (!(request instanceof ServletWebRequest servletRequest))
		{
			return request;
		}
		HttpServletRequest unconditional = new HttpServletRequestWrapper(
			servletRequest.getContainerRequest())
		{
			@Override
			public String getHeader(String name)
			{
				return isOriginalReadHeader(name) ? null : super.getHeader(name);
			}

			@Override
			public Enumeration<String> getHeaders(String name)
			{
				return isOriginalReadHeader(name) ? Collections.emptyEnumeration()
					: super.getHeaders(name);
			}

			@Override
			public long getDateHeader(String name)
			{
				return isOriginalReadHeader(name) ? -1 : super.getDateHeader(name);
			}

			@Override
			public Enumeration<String> getHeaderNames()
			{
				List<String> names = Collections.list(super.getHeaderNames());
				names.removeIf(ThumbnailImageResource::isOriginalReadHeader);
				return Collections.enumeration(names);
			}
		};
		return new ServletWebRequest(unconditional, servletRequest.getFilterPrefix(),
			servletRequest.getUrl())
		{
			@Override
			public Url getOriginalUrl()
			{
				return servletRequest.getOriginalUrl();
			}

			@Override
			public IRequestParameters getPostParameters()
			{
				return servletRequest.getPostParameters();
			}
		};
	}

	private static boolean isOriginalReadHeader(String name)
	{
		return "If-Modified-Since".equalsIgnoreCase(name) ||
			"If-None-Match".equalsIgnoreCase(name) || "Range".equalsIgnoreCase(name) ||
			"If-Range".equalsIgnoreCase(name);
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
		return toImageData(getScaledImageInstance(attributes));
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
			originalBytes = readOriginal(attributes);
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
