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
package org.apache.wicket.request.resource;

import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletResponse;

import org.apache.wicket.Application;
import org.apache.wicket.MetaDataKey;
import org.apache.wicket.WicketRuntimeException;
import org.apache.wicket.protocol.http.CrossOriginResourcePolicyConfiguration;
import org.apache.wicket.protocol.http.WebApplication;
import org.apache.wicket.request.HttpHeaderCollection;
import org.apache.wicket.request.Request;
import org.apache.wicket.request.Response;
import org.apache.wicket.request.cycle.RequestCycle;
import org.apache.wicket.request.http.WebRequest;
import org.apache.wicket.request.http.WebResponse;
import org.apache.wicket.request.resource.caching.IResourceCachingStrategy;
import org.apache.wicket.request.resource.caching.IStaticCacheableResource;
import org.apache.wicket.util.io.Streams;
import org.apache.wicket.util.lang.Args;
import org.apache.wicket.util.lang.Classes;
import org.apache.wicket.util.string.Strings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Convenience resource implementation. The subclass must implement
 * {@link #newResourceResponse(org.apache.wicket.request.resource.IResource.Attributes)} method.
 * 
 * @author Matej Knopp
 * @author Tobias Soloschenko
 */
public abstract class AbstractResource implements IResource
{
	private static final Logger LOG = LoggerFactory.getLogger(AbstractResource.class);

	private static final long serialVersionUID = 1L;

	/** header values that are managed internally and must not be set directly */
	public static final Set<String> INTERNAL_HEADERS;

	/**
	 * The meta data key of the content range start byte: the first byte of the range the request
	 * asks for. A negative value stands for a suffix range, the last that many bytes of the
	 * content; {@link #firstBytePosition(long, long)} resolves it against the content length. A
	 * start at or past the end of the content makes the range unsatisfiable, as does
	 * {@link Long#MAX_VALUE}, which stands for {@code bytes=-0}.
	 * <p>
	 * Neither this key nor {@link #CONTENT_RANGE_ENDBYTE} is set when the request has no
	 * {@code Range} header, or when its range is invalid or cannot be parsed. The whole content is
	 * served then.
	 */
	public static final MetaDataKey<Long> CONTENT_RANGE_STARTBYTE = new MetaDataKey<>()
	{
		private static final long serialVersionUID = 1L;
	};

	/**
	 * The meta data key of the content range end byte: the last byte of the range the request asks
	 * for, or -1 if the range extends to the end of the content, as a suffix range does. It may lie
	 * past the end of the content, which then ends the range. Like {@link #CONTENT_RANGE_STARTBYTE},
	 * it is not set when the request has no range, or an invalid one.
	 */
	public static final MetaDataKey<Long> CONTENT_RANGE_ENDBYTE = new MetaDataKey<>()
	{
		private static final long serialVersionUID = 1L;
	};

	/** Set when the {@code Range} header holds more ranges than the first, which alone is served */
	private static final MetaDataKey<Boolean> SEVERAL_RANGES = new MetaDataKey<>()
	{
		private static final long serialVersionUID = 1L;
	};

	/** Set while the response is a 416, which must go out without a body */
	private static final MetaDataKey<Boolean> RANGE_NOT_SATISFIABLE = new MetaDataKey<>()
	{
		private static final long serialVersionUID = 1L;
	};

	/** A byte-range-spec of RFC 9110, section 14.1.1: first-pos, last-pos, both optional */
	private static final Pattern BYTE_RANGE = Pattern.compile("([0-9]*)-([0-9]*)");

	public static final String CONTENT_DISPOSITION_HEADER_NAME = "content-disposition";

	/**
	 * All available content range types. The type name represents the name used in header
	 * information.
	 */
	public enum ContentRangeType
	{
		BYTES("bytes"), NONE("none");

		private final String typeName;

		ContentRangeType(String typeName)
		{
			this.typeName = typeName;
		}

		public String getTypeName()
		{
			return typeName;
		}
	}

	static
	{
		INTERNAL_HEADERS = new HashSet<>();
		INTERNAL_HEADERS.add("server");
		INTERNAL_HEADERS.add("date");
		INTERNAL_HEADERS.add("expires");
		INTERNAL_HEADERS.add("last-modified");
		INTERNAL_HEADERS.add("content-type");
		INTERNAL_HEADERS.add("content-length");
		INTERNAL_HEADERS.add(CONTENT_DISPOSITION_HEADER_NAME);
		INTERNAL_HEADERS.add("transfer-encoding");
		INTERNAL_HEADERS.add("connection");
		INTERNAL_HEADERS.add("content-range");
		INTERNAL_HEADERS.add("accept-range");
	}

	/**
	 * Construct.
	 */
	public AbstractResource()
	{
	}

	/**
	 * Override this method to return a {@link ResourceResponse} for the request.
	 * 
	 * @param attributes
	 *            request attributes
	 * @return resource data instance
	 */
	protected abstract ResourceResponse newResourceResponse(Attributes attributes);

	/**
	 * Represents data used to configure response and write resource data.
	 * 
	 * @author Matej Knopp
	 */
	public static class ResourceResponse
	{
		private Integer errorCode;
		private Integer statusCode;
		private String errorMessage;
		private String fileName = null;
		private ContentDisposition contentDisposition = ContentDisposition.INLINE;
		private String contentType = null;
		private String contentRange = null;
		private ContentRangeType contentRangeType = null;
		private String textEncoding;
		private long contentLength = -1;
		private Instant lastModified = null;
		private WriteCallback writeCallback;
		private Duration cacheDuration;
		private WebResponse.CacheScope cacheScope;
		private final HttpHeaderCollection headers;

		/**
		 * Construct.
		 */
		public ResourceResponse()
		{
			// disallow caching for public caches. this behavior is similar to wicket 1.4:
			// setting it to [PUBLIC] seems to be sexy but could potentially cache confidential
			// data on public proxies for users migrating to 1.5
			cacheScope = WebResponse.CacheScope.PRIVATE;

			// collection of directly set response headers
			headers = new HttpHeaderCollection();
		}

		/**
		 * Sets the error code for resource. If there is an error code set the data will not be
		 * rendered and the code will be sent to client.
		 * 
		 * @param errorCode
		 *            error code
		 *
		 * @return {@code this}, for chaining.
		 */
		public ResourceResponse setError(Integer errorCode)
		{
			setError(errorCode, null);
			return this;
		}

		/**
		 * Sets the error code and message for resource. If there is an error code set the data will
		 * not be rendered and the code and message will be sent to client.
		 * 
		 * @param errorCode
		 *            error code
		 * @param errorMessage
		 *            error message
		 *
		 * @return {@code this}, for chaining.
		 */
		public ResourceResponse setError(Integer errorCode, String errorMessage)
		{
			this.errorCode = errorCode;
			this.errorMessage = errorMessage;
			return this;
		}

		/**
		 * @return error code or <code>null</code>
		 */
		public Integer getErrorCode()
		{
			return errorCode;
		}

		/**
		 * Sets the status code for resource.
		 *
		 * @param statusCode
		 *            status code
		 *
		 * @return {@code this}, for chaining.
		 */
		public ResourceResponse setStatusCode(Integer statusCode)
		{
			this.statusCode = statusCode;
			return this;
		}

		/**
		 * @return status code or <code>null</code>
		 */
		public Integer getStatusCode()
		{
			return statusCode;
		}

		/**
		 * @return error message or <code>null</code>
		 */
		public String getErrorMessage()
		{
			return errorMessage;
		}

		/**
		 * Sets the file name of the resource.
		 * 
		 * @param fileName
		 *            file name
		 *
		 * @return {@code this}, for chaining.
		 */
		public ResourceResponse setFileName(String fileName)
		{
			this.fileName = fileName;
			return this;
		}

		/**
		 * @return resource file name
		 */
		public String getFileName()
		{
			return fileName;
		}

		/**
		 * Determines whether the resource will be inline or an attachment.
		 * 
		 * @see ContentDisposition
		 * 
		 * @param contentDisposition
		 *            content disposition (attachment or inline)
		 *
		 * @return {@code this}, for chaining.
		 */
		public ResourceResponse setContentDisposition(ContentDisposition contentDisposition)
		{
			Args.notNull(contentDisposition, "contentDisposition");
			this.contentDisposition = contentDisposition;
			return this;
		}

		/**
		 * @return whether the resource is inline or attachment
		 */
		public ContentDisposition getContentDisposition()
		{
			return contentDisposition;
		}

		/**
		 * Sets the content type for the resource. If no content type is set it will be determined
		 * by the extension.
		 * 
		 * @param contentType
		 *            content type (also known as mime type)
		 *
		 * @return {@code this}, for chaining.
		 */
		public ResourceResponse setContentType(String contentType)
		{
			this.contentType = contentType;
			return this;
		}

		/**
		 * @return resource content type
		 */
		public String getContentType()
		{
			if (contentType == null && fileName != null)
			{
				contentType = Application.get().getMimeType(fileName);
			}
			return contentType;
		}

		/**
		 * Gets the content range of the resource. If no content range is set the client assumes the
		 * whole content.
		 *
		 * @return the content range
		 */
		public String getContentRange()
		{
			return contentRange;
		}

		/**
		 * Sets the content range of the resource. If no content range is set the client assumes the
		 * whole content. Please note that if the content range is set, the content length, the
		 * status code and the accept range must be set right, too.
		 *
		 * @param contentRange
		 *            the content range
		 */
		public void setContentRange(String contentRange)
		{
			this.contentRange = contentRange;
		}

		/**
		 * If the resource accepts ranges
		 *
		 * @return the type of range (e.g. bytes)
		 */
		public ContentRangeType getAcceptRange()
		{
			return contentRangeType;
		}

		/**
		 * Sets the accept range header (e.g. bytes)
		 *
		 * @param contentRangeType
		 *            the content range header information
		 */
		public void setAcceptRange(ContentRangeType contentRangeType)
		{
			this.contentRangeType = contentRangeType;
		}

		/**
		 * Sets the text encoding for the resource. This setting must only used if the resource
		 * response represents text.
		 * 
		 * @param textEncoding
		 *            character encoding of text body
		 *
		 * @return {@code this}, for chaining.
		 */
		public ResourceResponse setTextEncoding(String textEncoding)
		{
			this.textEncoding = textEncoding;
			return this;
		}

		/**
		 * @return text encoding for resource
		 */
		protected String getTextEncoding()
		{
			return textEncoding;
		}

		/**
		 * Sets the content length (in bytes) of the data. Content length is optional but it's
		 * recommended to set it so that the browser can show download progress.
		 * 
		 * @param contentLength
		 *            length of response body
		 *
		 * @return {@code this}, for chaining.
		 */
		public ResourceResponse setContentLength(long contentLength)
		{
			this.contentLength = contentLength;
			return this;
		}

		/**
		 * @return content length (in bytes)
		 */
		public long getContentLength()
		{
			return contentLength;
		}

		/**
		 * Sets the last modified data of the resource. Even though this method is optional it is
		 * recommended to set the date. If the date is set properly Wicket can check the
		 * <code>If-Modified-Since</code> to determine if the actual data really needs to be sent
		 * to client.
		 * 
		 * @param lastModified
		 *            last modification timestamp
		 *
		 * @return {@code this}, for chaining.
		 */
		public ResourceResponse setLastModified(Instant lastModified)
		{
			this.lastModified = lastModified;
			return this;
		}

		/**
		 * @return last modification timestamp
		 */
		public Instant getLastModified()
		{
			return lastModified;
		}

		/**
		 * Check to determine if the resource data needs to be written. This method checks the
		 * <code>If-Modified-Since</code> request header and compares it to lastModified property.
		 * In order for this method to work {@link #setLastModified(Instant)} has to be called first.
		 * 
		 * @param attributes
		 *            request attributes
		 * @return <code>true</code> if the resource data does need to be written,
		 *         <code>false</code> otherwise.
		 */
		public boolean dataNeedsToBeWritten(Attributes attributes)
		{
			WebRequest request = (WebRequest)attributes.getRequest();
			Instant ifModifiedSince = request.getIfModifiedSinceHeader();

			if (cacheDuration != Duration.ZERO && ifModifiedSince != null && lastModified != null)
			{
				// [Last-Modified] headers have a maximum precision of one second
				// so we have to truncate the milliseconds part for a proper compare.
				// that's stupid, since changes within one second will not be reliably
				// detected by the client ... any hint or clarification to improve this
				// situation will be appreciated...
				Instant roundedLastModified = lastModified.truncatedTo(ChronoUnit.SECONDS);

				return ifModifiedSince.isBefore(roundedLastModified);
			}
			else
			{
				return true;
			}
		}

		/**
		 * Disables caching.
		 *
		 * @return {@code this}, for chaining.
		 */
		public ResourceResponse disableCaching()
		{
			return setCacheDuration(Duration.ZERO);
		}

		/**
		 * Sets caching to maximum available duration.
		 *
		 * @return {@code this}, for chaining.
		 */
		public ResourceResponse setCacheDurationToMaximum()
		{
			cacheDuration = WebResponse.MAX_CACHE_DURATION;
			return this;
		}

		/**
		 * Controls how long this response may be cached.
		 * 
		 * @param duration
		 *            caching duration in seconds
		 *
		 * @return {@code this}, for chaining.
		 */
		public ResourceResponse setCacheDuration(Duration duration)
		{
			cacheDuration = Args.notNull(duration, "duration");
			return this;
		}

		/**
		 * Returns how long this resource may be cached for.
		 * <p/>
		 * The special value Duration.NONE means caching is disabled.
		 * <p/>
		 * Unless a duration has been set, a response with an error code, or with a status code of 400
		 * or above, is not cached, and any other response is cached for the default duration.
		 * 
		 * @return duration for caching
		 * 
		 * @see org.apache.wicket.settings.ResourceSettings#setDefaultCacheDuration(Duration)
		 * @see org.apache.wicket.settings.ResourceSettings#getDefaultCacheDuration()
		 */
		public Duration getCacheDuration()
		{
			Duration duration = cacheDuration;
			if (duration == null && isError())
			{
				duration = Duration.ZERO;
			}
			else if (duration == null && Application.exists())
			{
				duration = Application.get().getResourceSettings().getDefaultCacheDuration();
			}

			return duration;
		}

		private boolean isError()
		{
			return errorCode != null || (statusCode != null && statusCode >= 400);
		}

		/**
		 * returns what kind of caches are allowed to cache the resource response
		 * <p/>
		 * resources are only cached at all if caching is enabled by setting a cache duration.
		 * 
		 * @return cache scope
		 * 
		 * @see org.apache.wicket.request.resource.AbstractResource.ResourceResponse#getCacheDuration()
		 * @see org.apache.wicket.request.resource.AbstractResource.ResourceResponse#setCacheDuration(Duration)
		 * @see org.apache.wicket.request.http.WebResponse.CacheScope
		 */
		public WebResponse.CacheScope getCacheScope()
		{
			return cacheScope;
		}

		/**
		 * controls what kind of caches are allowed to cache the response
		 * <p/>
		 * resources are only cached at all if caching is enabled by setting a cache duration.
		 * 
		 * @param scope
		 *            scope for caching
		 * 
		 * @see org.apache.wicket.request.resource.AbstractResource.ResourceResponse#getCacheDuration()
		 * @see org.apache.wicket.request.resource.AbstractResource.ResourceResponse#setCacheDuration(Duration)
		 * @see org.apache.wicket.request.http.WebResponse.CacheScope
		 *
		 * @return {@code this}, for chaining.
		 */
		public ResourceResponse setCacheScope(WebResponse.CacheScope scope)
		{
			cacheScope = Args.notNull(scope, "scope");
			return this;
		}

		/**
		 * Sets the {@link WriteCallback}. The callback is responsible for generating the response
		 * data.
		 * <p>
		 * It is necessary to set the {@link WriteCallback} if
		 * {@link #dataNeedsToBeWritten(org.apache.wicket.request.resource.IResource.Attributes)}
		 * returns <code>true</code> and {@link #setError(Integer)} has not been called.
		 * 
		 * @param writeCallback
		 *            write callback
		 *
		 * @return {@code this}, for chaining.
		 */
		public ResourceResponse setWriteCallback(final WriteCallback writeCallback)
		{
			Args.notNull(writeCallback, "writeCallback");
			this.writeCallback = writeCallback;
			return this;
		}

		/**
		 * @return write callback.
		 */
		public WriteCallback getWriteCallback()
		{
			return writeCallback;
		}

		/**
		 * get custom headers
		 * 
		 * @return collection of the response headers
		 */
		public HttpHeaderCollection getHeaders()
		{
			return headers;
		}
	}

	/**
	 * Configure the web response header for client cache control.
	 * 
	 * @param data
	 *            resource data
	 * @param attributes
	 *            request attributes
	 */
	protected void configureCache(final ResourceResponse data, final Attributes attributes)
	{
		Response response = attributes.getResponse();

		if (response instanceof WebResponse)
		{
			Duration duration = data.getCacheDuration();
			WebResponse webResponse = (WebResponse)response;
			if (duration.compareTo(Duration.ZERO) > 0)
			{
				webResponse.enableCaching(duration, data.getCacheScope());
			}
			else
			{
				webResponse.disableCaching();
			}
		}
	}

	protected IResourceCachingStrategy getCachingStrategy()
	{
		return Application.get().getResourceSettings().getCachingStrategy();
	}

	/**
	 * 
	 * @see org.apache.wicket.request.resource.IResource#respond(org.apache.wicket.request.resource.IResource.Attributes)
	 */
	@Override
	public void respond(final Attributes attributes)
	{
		// Sets the request attributes
		setRequestMetaData(attributes);

		// Get a "new" ResourceResponse to write a response
		ResourceResponse data = newResourceResponse(attributes);

		boolean writeStarted = false;
		Throwable failure = null;
		try
		{
			// is resource supposed to be cached?
			if (this instanceof IStaticCacheableResource)
			{
				final IStaticCacheableResource cacheable = (IStaticCacheableResource)this;

				// is caching enabled?
				if (cacheable.isCachingEnabled() && !data.isError())
				{
					// apply caching strategy to response
					getCachingStrategy().decorateResponse(data, cacheable);
				}
			}
			// set response header
			setResponseHeaders(data, attributes);

			if (takeRangeNotSatisfiable() || !data.dataNeedsToBeWritten(attributes) ||
				data.getErrorCode() != null || needsBody(data.getStatusCode()) == false)
			{
				return;
			}

			if (data.getWriteCallback() == null)
			{
				throw new IllegalStateException("ResourceResponse#setWriteCallback() must be set.");
			}

			writeStarted = true;
			data.getWriteCallback().writeData(attributes);
		}
		catch (IOException iox)
		{
			throw new WicketRuntimeException(iox);
		}
		catch (Throwable t)
		{
			failure = t;
			throw t;
		}
		finally
		{
			if (!writeStarted)
			{
				takeRangeNotSatisfiable();
				discardWriteCallback(data.getWriteCallback(), failure);
			}
		}
	}

	private static void discardWriteCallback(WriteCallback writeCallback, Throwable failure)
	{
		if (writeCallback == null)
		{
			return;
		}
		if (failure == null)
		{
			try
			{
				writeCallback.discard();
			}
			catch (RuntimeException e)
			{
				// the response is complete without the data
				LOG.error("Could not discard the data of a response without a body", e);
			}
		}
		else
		{
			try
			{
				writeCallback.discard();
			}
			catch (Throwable discardFailure)
			{
				if (discardFailure != failure)
				{
					failure.addSuppressed(discardFailure);
				}
			}
		}
	}

	/**
	 * @return whether {@link #setResponseContentRangeHeaderFields(WebResponse, Attributes, long)}
	 *         answered with 416, clearing the mark for the next resource of the request cycle
	 */
	private static boolean takeRangeNotSatisfiable()
	{
		RequestCycle requestCycle = RequestCycle.get();
		if (requestCycle == null || requestCycle.getMetaData(RANGE_NOT_SATISFIABLE) == null)
		{
			return false;
		}
		requestCycle.setMetaData(RANGE_NOT_SATISFIABLE, null);
		return true;
	}

	/**
	 * Decides whether a response body should be written back to the client depending on the set
	 * status code
	 *
	 * @param statusCode
	 *            the status code set by the application
	 * @return {@code true} if the status code allows response body, {@code false} - otherwise
	 */
	private boolean needsBody(Integer statusCode)
	{
		return statusCode == null ||
								(statusCode < 300 &&
								statusCode != HttpServletResponse.SC_NO_CONTENT &&
								statusCode != HttpServletResponse.SC_RESET_CONTENT);
	}

	/**
	 * check if header is directly modifiable
	 * 
	 * @param name
	 *            header name
	 * 
	 * @throws IllegalArgumentException
	 *             if access is forbidden
	 */
	private void checkHeaderAccess(String name)
	{
		name = Args.notEmpty(name.trim().toLowerCase(Locale.ROOT), "name");

		if (INTERNAL_HEADERS.contains(name))
		{
			throw new IllegalArgumentException("you are not allowed to directly access header [" +
				name + "], " + "use one of the other specialized methods of " +
						Classes.simpleName(getClass()) + " to get or modify its value");
		}
	}

	/**
	 * Reads the plain request header information and applies enriched information as meta data to
	 * the current request. Those information are available for the whole request cycle.
	 *
	 * @param attributes
	 *            the attributes to get the plain request header information
	 */
	protected void setRequestMetaData(Attributes attributes)
	{
		Request request = attributes.getRequest();
		if (request instanceof WebRequest)
		{
			WebRequest webRequest = (WebRequest)request;

			setRequestRangeMetaData(webRequest);
		}
	}

	protected void setRequestRangeMetaData(WebRequest webRequest)
	{
		RequestCycle requestCycle = RequestCycle.get();
		if (requestCycle == null)
		{
			return;
		}

		String rangeHeader = webRequest.getHeader("range");
		long[] range = null;
		boolean severalRanges = false;

		// The content range header is only calculated if a range is given
		if (!Strings.isEmpty(rangeHeader))
		{
			List<String> rangeSpecs = byteRangeSpecs(rangeHeader);

			// support only the first range (WICKET-5995)
			if (!rangeSpecs.isEmpty())
			{
				range = parseByteRangeSpec(rangeSpecs.get(0));
				severalRanges = range != null && rangeSpecs.size() > 1;
			}
		}

		// Make the content range information available for the whole request cycle. An absent or
		// invalid range clears what an earlier resource of the request cycle may have left.
		requestCycle.setMetaData(CONTENT_RANGE_STARTBYTE, range != null ? range[0] : null);
		requestCycle.setMetaData(CONTENT_RANGE_ENDBYTE, range != null ? range[1] : null);
		requestCycle.setMetaData(SEVERAL_RANGES, severalRanges ? Boolean.TRUE : null);
	}

	/**
	 * @param rangeHeader
	 *            the value of a {@code Range} header
	 * @return its byte-range-specs, without white space, or none if its unit is not bytes
	 */
	private static List<String> byteRangeSpecs(String rangeHeader)
	{
		String ranges = rangeHeader.replaceAll("\\s", "");
		int equals = ranges.indexOf('=');

		List<String> rangeSpecs = new ArrayList<>();
		if (equals > 0 &&
			ContentRangeType.BYTES.getTypeName().equalsIgnoreCase(ranges.substring(0, equals)))
		{
			for (String rangeSpec : Strings.split(ranges.substring(equals + 1), ','))
			{
				if (!rangeSpec.isEmpty())
				{
					rangeSpecs.add(rangeSpec);
				}
			}
		}
		return rangeSpecs;
	}

	/**
	 * Parses a byte-range-spec of RFC 9110, section 14.1.1.
	 *
	 * @param rangeSpec
	 *            the byte-range-spec, such as {@code 0-499}, {@code 500-} or {@code -500}
	 * @return the start and the end byte, as {@link #CONTENT_RANGE_STARTBYTE} and
	 *         {@link #CONTENT_RANGE_ENDBYTE} hold them, or {@code null} if the range is invalid or
	 *         cannot be parsed
	 */
	private static long[] parseByteRangeSpec(String rangeSpec)
	{
		Matcher matcher = BYTE_RANGE.matcher(rangeSpec);
		if (!matcher.matches())
		{
			return null;
		}

		String startByteString = matcher.group(1);
		String endByteString = matcher.group(2);
		try
		{
			if (!startByteString.isEmpty())
			{
				long first = Long.parseLong(startByteString);
				long last = !endByteString.isEmpty() ? Long.parseLong(endByteString) : -1;
				// a last byte before the first makes the range invalid
				return last == -1 || last >= first ? new long[] { first, last } : null;
			}
			if (!endByteString.isEmpty())
			{
				long suffixLength = Long.parseLong(endByteString);
				// a zero-length suffix selects no bytes, just like a range starting past the end
				return new long[] { suffixLength > 0 ? -suffixLength : Long.MAX_VALUE, -1 };
			}
			// "-" names neither a first byte nor a suffix length
			return null;
		}
		catch (NumberFormatException e)
		{
			// a position too large for a long
			return null;
		}
	}

	/**
	 * Sets the response header of resource response to the response received from the attributes.
	 * The Content Security Policy headers of {@link WebApplication#getResourceCspSettings()} are
	 * written as well, unless their filter leaves this resource out. A
	 * {@code Content-Security-Policy} header that the resource adds to
	 * {@link ResourceResponse#getHeaders()} is sent next to them, and the browser enforces both
	 * policies: the resource can make its policy stricter, not looser. A resource that needs a
	 * looser policy is left out with the filter and sends its own.
	 * <p>
	 * A {@code Cross-Origin-Resource-Policy} header that the resource sets there replaces the one
	 * of {@link CrossOriginResourcePolicyConfiguration}, also when the resource is not modified or
	 * is an error.
	 *
	 * @param resourceResponse
	 *            the resource response to get the header fields from
	 * @param attributes
	 *            the attributes to get the response from to which the header information are going
	 *            to be applied
	 */
	protected void setResponseHeaders(final ResourceResponse resourceResponse,
		final Attributes attributes)
	{
		Response response = attributes.getResponse();
		if (response instanceof WebResponse)
		{
			WebResponse webResponse = (WebResponse)response;

			// a browser updates the headers of its cached copy with those of a 304 response
			writeCrossOriginResourcePolicy(resourceResponse.getHeaders(), webResponse);

			// 1. Last Modified
			Instant lastModified = resourceResponse.getLastModified();
			if (lastModified != null)
			{
				webResponse.setLastModifiedTime(lastModified);
			}

			// 2. Caching
			configureCache(resourceResponse, attributes);

			if (resourceResponse.getErrorCode() != null)
			{
				webResponse.sendError(resourceResponse.getErrorCode(),
					resourceResponse.getErrorMessage());
				return;
			}

			if (resourceResponse.getStatusCode() != null)
			{
				webResponse.setStatus(resourceResponse.getStatusCode());
			}

			if (!resourceResponse.dataNeedsToBeWritten(attributes))
			{
				webResponse.setStatus(HttpServletResponse.SC_NOT_MODIFIED);
				return;
			}

			// 3. Content Disposition
			String fileName = resourceResponse.getFileName();
			ContentDisposition disposition = resourceResponse.getContentDisposition();
			if (ContentDisposition.ATTACHMENT == disposition)
			{
				webResponse.setAttachmentHeader(fileName);
			}
			else if (ContentDisposition.INLINE == disposition)
			{
				webResponse.setInlineHeader(fileName);
			}

			// 4. Mime Type (+ encoding)
			String mimeType = resourceResponse.getContentType();
			if (mimeType != null)
			{
				final String encoding = resourceResponse.getTextEncoding();

				if (encoding == null)
				{
					webResponse.setContentType(mimeType);
				}
				else
				{
					webResponse.setContentType(mimeType + "; charset=" + encoding);
				}
			}

			// 5. Accept Range
			ContentRangeType acceptRange = resourceResponse.getAcceptRange();
			if (acceptRange != null)
			{
				webResponse.setAcceptRange(acceptRange.getTypeName());
			}

			long contentLength = resourceResponse.getContentLength();
			boolean contentRangeApplied = false;

			// 6. Content Range
			// for more information take a look here:
			// http://stackoverflow.com/questions/8293687/sample-http-range-request-session
			// if the content range header has been set directly
			// to the resource response use it otherwise calculate it
			String contentRange = resourceResponse.getContentRange();
			if (contentRange != null)
			{
				webResponse.setContentRange(contentRange);
			}
			else
			{
				// content length has to be set otherwise the content range header can not be
				// calculated, and empty content has no part to describe - accept range must be set
				// to bytes - others are not supported at the moment
				if (contentLength > 0 && ContentRangeType.BYTES.equals(acceptRange))
				{
					contentRangeApplied = setResponseContentRangeHeaderFields(webResponse,
						attributes, contentLength);
				}
			}

			// 7. Content Length
			if (contentLength != -1 && !contentRangeApplied)
			{
				webResponse.setContentLength(contentLength);
			}

			writeCspHeaders(webResponse);

			// add custom headers and values
			final HttpHeaderCollection headers = resourceResponse.getHeaders();

			for (String name : headers.getHeaderNames())
			{
				checkHeaderAccess(name);

				if (CrossOriginResourcePolicyConfiguration.HEADER_NAME.equalsIgnoreCase(name))
				{
					continue;
				}

				for (String value : headers.getHeaderValues(name))
				{
					webResponse.addHeader(name, value);
				}
			}
		}
	}

	private static void writeCrossOriginResourcePolicy(HttpHeaderCollection headers,
		WebResponse response)
	{
		String policy = headers.getHeader(CrossOriginResourcePolicyConfiguration.HEADER_NAME);
		if (policy != null)
		{
			response.setHeader(CrossOriginResourcePolicyConfiguration.HEADER_NAME, policy);
		}
	}

	private void writeCspHeaders(WebResponse response)
	{
		if (response.isHeaderSupported() && Application.exists()
			&& Application.get() instanceof WebApplication application)
		{
			var settings = application.getResourceCspSettings();
			if (settings.mustProtect(this))
			{
				settings.getHeaderWriter().write(response, RequestCycle.get());
			}
		}
	}

	/**
	 * Sets the content range header fields to the given web response: status 206 with the
	 * requested range, a suffix range resolved and the last byte limited to the end of the content.
	 * If the range starts at or past the end of the content, the response is a 416 with a
	 * {@code Content-Range} that gives only the length, which is neither cached nor given a body;
	 * but if the request asked for several ranges, of which only the first is looked at, another
	 * one could be served, so the range is ignored and the whole content is served instead.
	 *
	 * @param webResponse
	 *            the web response to apply the content range information to
	 * @param attributes
	 *            the attributes to get the request from
	 * @param contentLength
	 *            the content length of the response
	 * @return if the content range header information has been applied
	 */
	protected boolean setResponseContentRangeHeaderFields(WebResponse webResponse,
		Attributes attributes, long contentLength)
	{
		boolean contentRangeApplied = false;
		if (attributes.getRequest() instanceof WebRequest)
		{
			RequestCycle requestCycle = RequestCycle.get();
			Long startbyte = requestCycle.getMetaData(CONTENT_RANGE_STARTBYTE);
			Long endbyte = requestCycle.getMetaData(CONTENT_RANGE_ENDBYTE);

			if (startbyte != null && endbyte != null)
			{
				long first = firstBytePosition(startbyte, contentLength);
				if (first < contentLength)
				{
					long last = endbyte == -1 ? contentLength - 1
						: Math.min(endbyte, contentLength - 1);

					// Change the status code to 206 partial content
					webResponse.setStatus(HttpServletResponse.SC_PARTIAL_CONTENT);
					// currently only bytes are supported.
					webResponse.setContentRange(ContentRangeType.BYTES.getTypeName() + " " +
						first + '-' + last + '/' + contentLength);
					// WARNING - DO NOT SET THE CONTENT LENGTH, even if it is calculated right -
					// SAFARI / CHROME are causing issues otherwise!
					// webResponse.setContentLength((last - first) + 1);

					// content range has been applied do not set the content length again!
					contentRangeApplied = true;
				}
				else if (requestCycle.getMetaData(SEVERAL_RANGES) == null)
				{
					webResponse.setStatus(HttpServletResponse.SC_REQUESTED_RANGE_NOT_SATISFIABLE);
					webResponse.setContentRange(
						ContentRangeType.BYTES.getTypeName() + " */" + contentLength);
					// the caching headers are those of the content, which a shared cache must not
					// replace with this response
					webResponse.disableCaching();
					// respond() writes no body for it
					requestCycle.setMetaData(RANGE_NOT_SATISFIABLE, Boolean.TRUE);

					contentRangeApplied = true;
				}
			}
		}
		return contentRangeApplied;
	}

	/**
	 * Resolves a start byte taken from {@link #CONTENT_RANGE_STARTBYTE} against the length of the
	 * content: a suffix range, a negative start byte, starts that many bytes before the end, but not
	 * before the first byte. A start byte that is not negative is returned as it is. Code that
	 * reads {@link #CONTENT_RANGE_STARTBYTE} to skip to the start of the range itself, rather than
	 * passing it to {@link PartWriterCallback}, needs this first.
	 *
	 * @param startbyte
	 *            the value of {@link #CONTENT_RANGE_STARTBYTE}
	 * @param contentLength
	 *            the length of the content
	 * @return the position of the first byte of the range, at or past {@code contentLength} if the
	 *         range is unsatisfiable
	 * @since 12.0.0
	 */
	public static long firstBytePosition(long startbyte, long contentLength)
	{
		return startbyte < 0 ? Math.max(0, contentLength + startbyte) : startbyte;
	}

	/**
	 * Callback invoked when resource data needs to be written to response. Subclass needs to
	 * implement the {@link #writeData(org.apache.wicket.request.resource.IResource.Attributes)}
	 * method.
	 * 
	 * @author Matej Knopp
	 */
	public abstract static class WriteCallback
	{
		/**
		 * Write the resource data to response.
		 * 
		 * @param attributes
		 *            request attributes
		 */
		public abstract void writeData(Attributes attributes) throws IOException;

		/**
		 * Convenience method to write an {@link InputStream} to response.
		 * 
		 * @param attributes
		 *            request attributes
		 * @param stream
		 *            input stream
		 */
		protected void writeStream(Attributes attributes, InputStream stream) throws IOException
		{
			final Response response = attributes.getResponse();
			Streams.copy(stream, response.getOutputStream());
		}

		/**
		 * Called instead of {@link #writeData(Attributes)} when a response exits before writing a
		 * body, so callbacks in this package can release resources they hold. A callback outside
		 * this package is not told about such a response.
		 */
		void discard()
		{
		}
	}
}
