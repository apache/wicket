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
package org.apache.wicket.serialize.java;

import java.io.IOException;
import java.io.InputStream;
import java.io.ObjectInputFilter;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.OutputStream;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.Inflater;
import java.util.zip.InflaterInputStream;

import org.apache.wicket.util.lang.Args;

/**
 * A {@link JavaSerializer} that deflates the outputstream on the fly, reducing page store size by
 * up to a factor 8. Be advised that deflating serialized objects comes at a price of about 2-20ms
 * per page request, depending on the size of the page and the cpu power of the machine.
 * 
 * <p>
 * To use this serializer, put the following code in your application's init:
 * 
 * <pre>
 * getFrameworkSettings().setSerializer(new DeflatedJavaSerializer(getApplicationKey()));
 * </pre>
 * 
 * @author papegaaij
 */
public class DeflatedJavaSerializer extends JavaSerializer
{
	private static final int COMPRESS_BUF_SIZE = 4 * 1024;

	/**
	 * Construct.
	 * 
	 * @param applicationKey
	 */
	public DeflatedJavaSerializer(String applicationKey)
	{
		super(applicationKey);
	}

	/**
	 * Construct with an optional {@link ObjectInputFilter} applied during deserialization.
	 *
	 * @param applicationKey
	 *            the name of the application
	 * @param objectInputFilter
	 *            the filter to apply when deserializing, or {@code null} to rely solely on the
	 *            JVM-wide serialization filter
	 * @since 12.0.0
	 */
	public DeflatedJavaSerializer(String applicationKey, ObjectInputFilter objectInputFilter)
	{
		super(applicationKey, objectInputFilter);
	}

	@Override
	protected ObjectOutputStream newObjectOutputStream(OutputStream out) throws IOException
	{
		Deflater deflater = Args.notNull(createDeflater(), "deflater");
		boolean success = false;
		try
		{
			ObjectOutputStream oos = super.newObjectOutputStream(
				new EndingDeflaterOutputStream(out, deflater, COMPRESS_BUF_SIZE));
			success = true;
			return oos;
		}
		finally
		{
			if (!success)
			{
				deflater.end();
			}
		}
	}

	/**
	 * Creates the {@code Deflater}. Override this method to customize the deflater, for example to
	 * change the compression level and/or strategy. The serializer ends the returned deflater when
	 * the stream is closed or if stream creation fails, so each call must return a fresh instance.
	 * 
	 * @return the {@code Deflater}
	 */
	protected Deflater createDeflater()
	{
		return new Deflater(Deflater.BEST_SPEED);
	}

	@Override
	protected ObjectInputStream newObjectInputStream(InputStream in) throws IOException
	{
		Inflater inflater = Args.notNull(createInflater(), "inflater");
		boolean success = false;
		try
		{
			ObjectInputStream ois = super.newObjectInputStream(
				new EndingInflaterInputStream(in, inflater, COMPRESS_BUF_SIZE));
			success = true;
			return ois;
		}
		finally
		{
			if (!success)
			{
				inflater.end();
			}
		}
	}

	/**
	 * Creates the {@code Inflater}. Override this method to customize the inflater, for example to
	 * match a custom {@link #createDeflater()}. The serializer ends the returned inflater when the
	 * stream is closed or if stream creation fails, so each call must return a fresh instance.
	 *
	 * @return the {@code Inflater}
	 * @since 12.0.0
	 */
	protected Inflater createInflater()
	{
		return new Inflater();
	}

	private static final class EndingDeflaterOutputStream extends DeflaterOutputStream
	{
		private boolean closed;

		private EndingDeflaterOutputStream(OutputStream out, Deflater def, int size)
		{
			super(out, def, size);
		}

		@Override
		public void close() throws IOException
		{
			if (closed)
			{
				return;
			}
			closed = true;
			try
			{
				super.close();
			}
			finally
			{
				def.end();
			}
		}
	}

	private static final class EndingInflaterInputStream extends InflaterInputStream
	{
		private boolean closed;

		private EndingInflaterInputStream(InputStream in, Inflater inf, int size)
		{
			super(in, inf, size);
		}

		@Override
		public void close() throws IOException
		{
			if (closed)
			{
				return;
			}
			closed = true;
			try
			{
				super.close();
			}
			finally
			{
				inf.end();
			}
		}
	}
}
