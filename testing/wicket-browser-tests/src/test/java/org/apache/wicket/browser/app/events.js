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
;(function () {
	'use strict';

	function record(text) {
		const item = document.createElement('li');
		item.textContent = text;
		document.getElementById('events').appendChild(item);
	}

	document.addEventListener('securitypolicyviolation', function (event) {
		record('blocked ' + event.effectiveDirective + ' ' + event.blockedURI);
	});
	Wicket.Event.subscribe('/websocket/open', function () {
		record('opened');
	});
	Wicket.Event.subscribe('/websocket/message', function (jqEvent, message) {
		record('message ' + message);
	});
	Wicket.Event.subscribe('/websocket/closed', function (jqEvent, event) {
		record('closed ' + event.code + ' ' + event.reason);
	});
	Wicket.Event.subscribe('/websocket/error', function () {
		record('error');
	});
})();
