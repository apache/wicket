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

	Wicket.Event.add(window, 'domready', function() {
		const { module, test } = QUnit;

		let realSetTimeout;
		let scheduled;

		function statusUrl(percent, text) {
			return '/upload-status/' + encodeURIComponent(percent + '|' + text);
		}

		function startBar(n, url, onProgressUpdated) {
			const bar = new Wicket.WUPB(null, 'status' + n, 'bar' + n, url, null, 'Upload starting...', onProgressUpdated);
			bar.start();
			return bar;
		}

		// the status text is written right after the callback
		function progressOf(n, url) {
			return new Promise(resolve => {
				startBar(n, url, percent => {
					if (percent !== 0) {
						realSetTimeout.call(window, () => resolve(percent), 0);
					}
				});
				scheduled.shift()();
			});
		}

		function widthOf(n) {
			return Wicket.$('bar' + n).firstChild.firstChild.style.width;
		}

		module('Wicket.WUPB', {
			beforeEach: function() {
				realSetTimeout = window.setTimeout;
				scheduled = [];
				window.setTimeout = function(fn, delay) {
					if (delay === 1000) {
						scheduled.push(fn);
						return 0;
					}
					return realSetTimeout.apply(window, arguments);
				};
			},
			afterEach: function() {
				window.setTimeout = realSetTimeout;
			}
		});

		test('shows the progress of a status served with the sandbox policy, and asks again', assert => {
			assert.timeout(3000);

			return progressOf(1, statusUrl(42, '42% finished')).then(percent => {
				assert.equal(percent, '42');
				assert.equal(widthOf(1), '42%');
				assert.equal(Wicket.$('status1').textContent, '42% finished');
				assert.equal(scheduled.length, 1);
			});
		});

		test('asks with keepalive, or WebKit sends nothing while a form is submitted', assert => {
			assert.timeout(3000);

			const realFetch = window.fetch;
			let keepalive;
			window.fetch = (url, options) => {
				window.fetch = realFetch;
				keepalive = new Request(url, options).keepalive;
				return realFetch.call(window, url, options);
			};

			return progressOf(1, statusUrl(42, '42% finished')).then(() => {
				assert.true(keepalive);
			});
		});

		test('hides the bar at 100 and stops asking', assert => {
			assert.timeout(3000);

			return progressOf(1, statusUrl(100, '')).then(() => {
				assert.true(Wicket.$('bar1').hasAttribute('hidden'));
				assert.true(Wicket.$('status1').hasAttribute('hidden'));
				assert.equal(scheduled.length, 0);
			});
		});

		test('shows an escaped status as text', assert => {
			assert.timeout(3000);

			return progressOf(1, statusUrl(5, '&lt;b&gt;R&amp;D&lt;/b&gt; größer')).then(() => {
				assert.equal(Wicket.$('status1').textContent, '<b>R&D</b> größer');
			});
		});

		test('two bars on one page show their own progress', assert => {
			assert.timeout(3000);

			return Promise.all([
				progressOf(1, statusUrl(10, 'first')),
				progressOf(2, statusUrl(70, 'second'))
			]).then(() => {
				assert.equal(widthOf(1), '10%');
				assert.equal(Wicket.$('status1').textContent, 'first');
				assert.equal(widthOf(2), '70%');
				assert.equal(Wicket.$('status2').textContent, 'second');
			});
		});
	});
})();
