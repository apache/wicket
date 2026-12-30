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
package org.apache.wicket.util.thread;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * Tests for {@link Task}
 */
class TaskTest
{
	private final Task task = new Task("test");

	private final CountDownLatch ran = new CountDownLatch(1);

	@AfterEach
	void interruptTask()
	{
		task.interrupt();
	}

	@Test
	void waitsForStartTimeInTheFuture() throws Exception
	{
		task.setStartTime(Instant.now().plus(Duration.ofHours(1)));
		run();

		assertFalse(ran.await(500, TimeUnit.MILLISECONDS), "the task ran before its start time");
	}

	@Test
	void runsWhenStartTimeIsReached() throws Exception
	{
		task.setStartTime(Instant.now().plusMillis(200));
		run();

		assertTrue(ran.await(10, TimeUnit.SECONDS), "the task did not run at its start time");
	}

	@Test
	void runsAtOnceWhenStartTimeHasPassed() throws Exception
	{
		task.setStartTime(Instant.now().minus(Duration.ofHours(1)));
		run();

		assertTrue(ran.await(10, TimeUnit.SECONDS), "the task waited although its start time has passed");
	}

	private void run()
	{
		task.run(Duration.ofHours(1), log -> ran.countDown());
	}
}
