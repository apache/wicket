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

/*global QUnit: true */

;(function (undefined) {
	"use strict";

	const cookieName = "wicketAjaxDownloadTest";

	function withDownload(logEnabled, check, pollingTimeoutMillis) {
		const realTimeout = window.setTimeout;
		const realNow = Object.getOwnPropertyDescriptor(window.performance, "now");
		const realWarn = window.console.warn;
		const realLogEnabled = Wicket.Log.enabled;
		const realAjax = Wicket.Ajax.ajax;
		const timers = [];
		const warnings = [];
		const results = [];
		let now = 0;
		let frame;

		try {
			Wicket.Log.enabled = logEnabled;
			window.setTimeout = function(callback) {
				timers.push(callback);
			};
			window.performance.now = function() {
				return now;
			};
			window.console.warn = function(message) {
				warnings.push(message);
			};
			Wicket.Ajax.ajax = function(attributes) {
				results.push(attributes.ep.result);
			};

			Wicket.AjaxDownload.initiate({
				method: "iframe",
				downloadUrl: "about:blank",
				name: cookieName,
				sameSite: "",
				attributes: {},
				pollingTimeoutMillis: pollingTimeoutMillis
			});
			frame = document.querySelector('iframe[src="about:blank"]');

			check({
				warnings: warnings,
				results: results,
				frame: frame,
				pendingTimers: function() {
					return timers.length;
				},
				pollAt: function(time) {
					now = time;
					const callback = timers.shift();
					callback();
				}
			});
		} finally {
			window.setTimeout = realTimeout;
			if (realNow) {
				Object.defineProperty(window.performance, "now", realNow);
			} else {
				delete window.performance.now;
			}
			window.console.warn = realWarn;
			Wicket.Log.enabled = realLogEnabled;
			Wicket.Ajax.ajax = realAjax;
			document.cookie = cookieName + "=;path=/;Max-Age=0";
			if (frame) {
				frame.remove();
			}
		}
	}

	QUnit.test("Enabled logging warns once and accepts a late download result", function(assert) {
		withDownload(true, function(download) {
			download.pollAt(29999);
			assert.deepEqual(download.warnings, [], "no warning before the deadline");

			download.pollAt(30000);
			assert.strictEqual(download.warnings.length, 1, "warned at the deadline");
			assert.ok(/markCompleted/.test(download.warnings[0]), "the warning names the API");

			download.pollAt(60000);
			assert.strictEqual(download.warnings.length, 1, "no repeat warning");
			assert.deepEqual(download.results, [], "waiting does not report a result");

			document.cookie = cookieName + "=1;path=/";
			download.pollAt(60100);
			assert.deepEqual(download.results, ["success"], "late result was accepted");

			download.pollAt(60100);
			assert.notOk(download.frame.isConnected, "the iframe was removed on completion");
		});
	});

	QUnit.test("Disabled logging stays quiet when a download reports no result", function(assert) {
		withDownload(false, function(download) {
			download.pollAt(60000);
			assert.deepEqual(download.warnings, [], "no warning when logging is disabled");
			assert.deepEqual(download.results, [], "no result was reported");
		});
	});

	QUnit.test("A polling timeout leaves the iframe and stops checking", function(assert) {
		withDownload(false, function(download) {
			download.pollAt(499);
			assert.strictEqual(download.pendingTimers(), 1, "still checking before the deadline");

			download.pollAt(500);
			assert.strictEqual(download.pendingTimers(), 0, "stopped checking at the deadline");
			assert.ok(download.frame.isConnected, "the iframe remains available to the download");
			assert.deepEqual(download.results, [], "expiry sends no result to the server");
			assert.deepEqual(download.warnings, [], "expiry stays quiet when logging is disabled");
		}, 500);
	});

	QUnit.test("A result found at the polling deadline is accepted", function(assert) {
		withDownload(true, function(download) {
			document.cookie = cookieName + "=1;path=/";
			download.pollAt(500);
			assert.deepEqual(download.results, ["success"], "accepted the completion signal");
			assert.deepEqual(download.warnings, [], "success does not trigger a warning");

			download.pollAt(500);
			assert.notOk(download.frame.isConnected, "removed the iframe after success");
			assert.strictEqual(download.pendingTimers(), 0, "no more checks are scheduled");
		}, 500);
	});

	[20000, 30000].forEach(function(timeout) {
		QUnit.test("Warns when polling expires after " + timeout + " ms", function(assert) {
			withDownload(true, function(download) {
				download.pollAt(timeout - 1);
				assert.deepEqual(download.warnings, [], "no warning before expiry");
				assert.strictEqual(download.pendingTimers(), 1, "still checking");

				download.pollAt(timeout);
				assert.strictEqual(download.warnings.length, 1, "warned on expiry");
				assert.ok(/markCompleted/.test(download.warnings[0]), "names the API");
				assert.strictEqual(download.pendingTimers(), 0, "stopped checking");
				assert.ok(download.frame.isConnected, "the iframe remains available");
				assert.deepEqual(download.results, [], "expiry sends no result");
			}, timeout);
		});
	});

	QUnit.test("Expiry does not repeat an earlier warning", function(assert) {
		withDownload(true, function(download) {
			download.pollAt(30000);
			assert.strictEqual(download.warnings.length, 1, "warned after 30 seconds");
			assert.strictEqual(download.pendingTimers(), 1, "still checking");

			download.pollAt(60000);
			assert.strictEqual(download.warnings.length, 1, "no second warning");
			assert.strictEqual(download.pendingTimers(), 0, "stopped checking");
		}, 60000);
	});
})();
