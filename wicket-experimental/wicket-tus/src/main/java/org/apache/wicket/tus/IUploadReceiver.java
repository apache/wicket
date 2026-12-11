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
package org.apache.wicket.tus;

import java.io.Serializable;

/**
 * Receives the whole file of an upload from the {@link UploadRegistry}, and stores it where the
 * application takes it from.
 *
 * @since 12.0.0
 */
@FunctionalInterface
public interface IUploadReceiver extends Serializable
{
	/**
	 * Stores the file of an upload all of whose bytes arrived. It is in
	 * {@link ResumableUpload#getFile()}, which the receiver may move away: the registry deletes
	 * what is left of it afterwards. Its name, type and other metadata are those the client
	 * reported, and must not be trusted.
	 *
	 * @param upload
	 *            the upload, which no other request writes meanwhile
	 * @param uploadFieldId
	 *            the id of the upload field the file is for, as its grant tells
	 * @return the name the file was stored under, which the client is told and hands back to the
	 *         application; never {@code null}
	 * @throws RuntimeException
	 *             when it cannot store the file: the upload is deleted, and the client told that
	 *             it failed
	 */
	String receive(ResumableUpload upload, String uploadFieldId);
}
