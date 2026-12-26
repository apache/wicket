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

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.instanceOf;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InvalidClassException;
import java.io.ObjectInputFilter;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.Deflater;
import java.util.zip.Inflater;
import java.util.zip.ZipException;

import org.apache.wicket.WicketRuntimeException;
import org.junit.jupiter.api.Test;

/**
 * Tests for {@link DeflatedJavaSerializer}.
 */
class DeflatedJavaSerializerTest
{
	@Test
	void serializeAndDeserializeEndDeflaterAndInflater()
	{
		TrackingDeflater deflater = new TrackingDeflater();
		TrackingInflater inflater = new TrackingInflater();
		DeflatedJavaSerializer serializer = new DeflatedJavaSerializer("DeflatedJavaSerializerTest")
		{
			@Override
			protected Deflater createDeflater()
			{
				return deflater;
			}

			@Override
			protected Inflater createInflater()
			{
				return inflater;
			}
		};

		byte[] bytes = serializer.serialize("hello wicket");
		assertNotNull(bytes);
		assertEquals(1, deflater.endCount.get(),
			"Deflater must be ended when serialization closes the stream");
		assertEquals(0, inflater.endCount.get());

		assertEquals("hello wicket", serializer.deserialize(bytes));
		assertEquals(1, inflater.endCount.get(),
			"Inflater must be ended when deserialization closes the stream");
	}

	@Test
	void defaultRoundTripWithRawDeflateCustomFactory()
	{
		DeflatedJavaSerializer defaultSerializer = new DeflatedJavaSerializer(
			"DeflatedJavaSerializerTest");
		byte[] defaultBytes = defaultSerializer.serialize("default-roundtrip");
		assertEquals("default-roundtrip", defaultSerializer.deserialize(defaultBytes));

		TrackingDeflater rawDeflater = new TrackingDeflater(true);
		TrackingInflater rawInflater = new TrackingInflater(true);
		DeflatedJavaSerializer rawSerializer = new DeflatedJavaSerializer(
			"DeflatedJavaSerializerTest")
		{
			@Override
			protected Deflater createDeflater()
			{
				return rawDeflater;
			}

			@Override
			protected Inflater createInflater()
			{
				return rawInflater;
			}
		};

		byte[] rawBytes = rawSerializer.serialize("raw-roundtrip");
		assertNotNull(rawBytes);
		assertEquals(1, rawDeflater.endCount.get());
		assertEquals("raw-roundtrip", rawSerializer.deserialize(rawBytes));
		assertEquals(1, rawInflater.endCount.get());
	}

	@Test
	void serializeEndsDeflaterOnSerializationFailure()
	{
		TrackingDeflater deflater = new TrackingDeflater();
		DeflatedJavaSerializer serializer = new DeflatedJavaSerializer("DeflatedJavaSerializerTest")
		{
			@Override
			protected Deflater createDeflater()
			{
				return deflater;
			}
		};

		assertNull(serializer.serialize(new Object()));
		assertEquals(1, deflater.endCount.get(),
			"Deflater must be ended even when serialization fails");
	}

	@Test
	void newObjectOutputStreamEndsDeflaterWhenCreationFails()
	{
		TrackingDeflater nullOutDeflater = new TrackingDeflater();
		DeflatedJavaSerializer nullOutSerializer = new DeflatedJavaSerializer(
			"DeflatedJavaSerializerTest")
		{
			@Override
			protected Deflater createDeflater()
			{
				return nullOutDeflater;
			}
		};

		assertThrows(NullPointerException.class,
			() -> nullOutSerializer.newObjectOutputStream(null));
		assertEquals(1, nullOutDeflater.endCount.get(),
			"Deflater must be ended when output stream is null");

		TrackingDeflater failingHeaderDeflater = new TrackingDeflater();
		DeflatedJavaSerializer failingHeaderSerializer = new DeflatedJavaSerializer(
			"DeflatedJavaSerializerTest")
		{
			@Override
			protected Deflater createDeflater()
			{
				return failingHeaderDeflater;
			}
		};

		OutputStream failingHeaderOut = new OutputStream()
		{
			@Override
			public void write(int b) throws IOException
			{
				throw new IOException("header write failure");
			}

			@Override
			public void write(byte[] b, int off, int len) throws IOException
			{
				throw new IOException("header write failure");
			}
		};

		assertThrows(IOException.class,
			() -> failingHeaderSerializer.newObjectOutputStream(failingHeaderOut));
		assertEquals(1, failingHeaderDeflater.endCount.get(),
			"Deflater must be ended when writing the stream header fails");
	}

	@Test
	void closeEndsDeflaterWhenUnderlyingOutputCloseFailsAndIsIdempotent() throws IOException
	{
		TrackingDeflater deflater = new TrackingDeflater();
		DeflatedJavaSerializer serializer = new DeflatedJavaSerializer("DeflatedJavaSerializerTest")
		{
			@Override
			protected Deflater createDeflater()
			{
				return deflater;
			}
		};

		OutputStream failingClose = new ByteArrayOutputStream()
		{
			@Override
			public void close() throws IOException
			{
				throw new IOException("close failure");
			}
		};

		ObjectOutputStream oos = serializer.newObjectOutputStream(failingClose);
		oos.writeObject("payload");
		assertThrows(IOException.class, oos::close);
		assertEquals(1, deflater.endCount.get(),
			"Deflater must be ended even when closing the underlying stream fails");

		oos.close();
		assertEquals(1, deflater.endCount.get(),
			"Subsequent close() calls must be a no-op and not end the deflater twice");
	}

	@Test
	void closeEndsDeflaterWhenUnderlyingOutputWriteFailsOnFinish() throws IOException
	{
		TrackingDeflater deflater = new TrackingDeflater();
		DeflatedJavaSerializer serializer = new DeflatedJavaSerializer("DeflatedJavaSerializerTest")
		{
			@Override
			protected Deflater createDeflater()
			{
				return deflater;
			}
		};

		AtomicBoolean failWrites = new AtomicBoolean(false);
		ByteArrayOutputStream delegate = new ByteArrayOutputStream();
		OutputStream conditionalFailOut = new OutputStream()
		{
			@Override
			public void write(int b) throws IOException
			{
				if (failWrites.get())
				{
					throw new IOException("finish write failure");
				}
				delegate.write(b);
			}

			@Override
			public void write(byte[] b, int off, int len) throws IOException
			{
				if (failWrites.get())
				{
					throw new IOException("finish write failure");
				}
				delegate.write(b, off, len);
			}
		};

		ObjectOutputStream oos = serializer.newObjectOutputStream(conditionalFailOut);
		oos.writeObject("payload");
		failWrites.set(true);
		assertThrows(IOException.class, oos::close);
		assertEquals(1, deflater.endCount.get(),
			"Deflater must be ended even when finish() fails during close()");
	}

	@Test
	void deserializeEndsInflaterOnCorruptedStreamHeader()
	{
		TrackingInflater corruptedInflater = new TrackingInflater();
		DeflatedJavaSerializer corruptedSerializer = new DeflatedJavaSerializer(
			"DeflatedJavaSerializerTest")
		{
			@Override
			protected Inflater createInflater()
			{
				return corruptedInflater;
			}
		};

		WicketRuntimeException zipEx = assertThrows(WicketRuntimeException.class,
			() -> corruptedSerializer.deserialize(new byte[] { 0, 1, 2, 3 }));
		assertThat(zipEx.getCause(), instanceOf(ZipException.class));
		assertEquals(1, corruptedInflater.endCount.get(),
			"Inflater must be ended when reading a corrupted stream header fails");

		TrackingInflater emptyInflater = new TrackingInflater();
		DeflatedJavaSerializer emptySerializer = new DeflatedJavaSerializer(
			"DeflatedJavaSerializerTest")
		{
			@Override
			protected Inflater createInflater()
			{
				return emptyInflater;
			}
		};

		WicketRuntimeException eofEx = assertThrows(WicketRuntimeException.class,
			() -> emptySerializer.deserialize(new byte[0]));
		assertThat(eofEx.getCause(), instanceOf(IOException.class));
		assertEquals(1, emptyInflater.endCount.get(),
			"Inflater must be ended when reading an empty stream header fails");
	}

	@Test
	void deserializeEndsInflaterWhenObjectInputFilterRejects()
	{
		DeflatedJavaSerializer writer = new DeflatedJavaSerializer("DeflatedJavaSerializerTest");
		byte[] bytes = writer.serialize(new ArrayList<>());

		TrackingInflater inflater = new TrackingInflater();
		ObjectInputFilter rejectAll = ObjectInputFilter.Config.createFilter("!*");
		DeflatedJavaSerializer reader = new DeflatedJavaSerializer("DeflatedJavaSerializerTest",
			rejectAll)
		{
			@Override
			protected Inflater createInflater()
			{
				return inflater;
			}
		};

		WicketRuntimeException ex = assertThrows(WicketRuntimeException.class,
			() -> reader.deserialize(bytes));
		assertThat(ex.getCause(), instanceOf(InvalidClassException.class));
		assertEquals(1, inflater.endCount.get(),
			"Inflater must be ended when ObjectInputFilter rejects the stream");
	}

	@Test
	void newObjectInputStreamEndsInflaterWhenInputIsNull()
	{
		TrackingInflater inflater = new TrackingInflater();
		DeflatedJavaSerializer serializer = new DeflatedJavaSerializer("DeflatedJavaSerializerTest")
		{
			@Override
			protected Inflater createInflater()
			{
				return inflater;
			}
		};

		assertThrows(NullPointerException.class, () -> serializer.newObjectInputStream(null));
		assertEquals(1, inflater.endCount.get(),
			"Inflater must be ended when input stream is null");
	}

	@Test
	void closeEndsInflaterWhenUnderlyingInputCloseFailsAndIsIdempotent() throws IOException
	{
		DeflatedJavaSerializer writer = new DeflatedJavaSerializer("DeflatedJavaSerializerTest");
		byte[] bytes = writer.serialize("payload");

		TrackingInflater inflater = new TrackingInflater();
		DeflatedJavaSerializer reader = new DeflatedJavaSerializer("DeflatedJavaSerializerTest")
		{
			@Override
			protected Inflater createInflater()
			{
				return inflater;
			}
		};

		ByteArrayInputStream failingClose = new ByteArrayInputStream(bytes)
		{
			@Override
			public void close() throws IOException
			{
				throw new IOException("close failure");
			}
		};

		ObjectInputStream ois = reader.newObjectInputStream(failingClose);
		assertThrows(IOException.class, ois::close);
		assertEquals(1, inflater.endCount.get(),
			"Inflater must be ended even when closing the underlying stream fails");

		ois.close();
		assertEquals(1, inflater.endCount.get(),
			"Subsequent close() calls must be a no-op and not end the inflater twice");
	}

	@Test
	void nullDeflaterAndInflaterAreRejected()
	{
		DeflatedJavaSerializer nullFactorySerializer = new DeflatedJavaSerializer(
			"DeflatedJavaSerializerTest")
		{
			@Override
			protected Deflater createDeflater()
			{
				return null;
			}

			@Override
			protected Inflater createInflater()
			{
				return null;
			}
		};

		assertThrows(IllegalArgumentException.class,
			() -> nullFactorySerializer.newObjectOutputStream(new ByteArrayOutputStream()));
		assertThrows(IllegalArgumentException.class,
			() -> nullFactorySerializer.newObjectInputStream(
				new ByteArrayInputStream(new byte[0])));
	}

	private static final class TrackingDeflater extends Deflater
	{
		private final AtomicInteger endCount = new AtomicInteger();

		private TrackingDeflater()
		{
			super(Deflater.BEST_SPEED);
		}

		private TrackingDeflater(boolean nowrap)
		{
			super(Deflater.BEST_SPEED, nowrap);
		}

		@Override
		public void end()
		{
			endCount.incrementAndGet();
			super.end();
		}
	}

	private static final class TrackingInflater extends Inflater
	{
		private final AtomicInteger endCount = new AtomicInteger();

		private TrackingInflater()
		{
			super();
		}

		private TrackingInflater(boolean nowrap)
		{
			super(nowrap);
		}

		@Override
		public void end()
		{
			endCount.incrementAndGet();
			super.end();
		}
	}
}
