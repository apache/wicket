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

/*
	Note: these tests run only through Web Server.
	Here is a possible setup for Apache HTTPD:

		 Alias /ajax-tests "/path/to/wicket/wicket-core/src"

		 <Directory "/path/to/wicket/wicket-core/src">

		 Options Indexes
		 AllowOverride None AuthConfig

		 Order allow,deny
		 Allow from all

		 </Directory>

	Or start StartJavaScriptTests.java in project wicket-js-tests. 
 */

/*global ok: true, start: true, test: true, equal: true, deepEqual: true,
 QUnit: true, expect: true, console: true  */

Wicket.Event.add(window, 'domready', function() {
	"use strict";

	const { module, test } = QUnit;

	// mimics jQuery.param(params, true) (the 'traditional' serialization of an
	// array of {name, value} pairs) without depending on jQuery
	var toQueryString = function (params) {
		return params.map(function (p) {
			return encodeURIComponent(p.name) + '=' + encodeURIComponent(p.value);
		}).join('&');
	};

	// builds a HTML element (or fragment, for markup with several root nodes) from a
	// markup string, without depending on jQuery
	var parseHtml = function (html) {
		var template = document.createElement('template');
		template.innerHTML = html;
		return template.content;
	};

	var execute = function (attributes, assert, done) {
        const done2 = done || assert.async();
		Wicket.testDone = done2;

		var defaults = {
				fh: [
					function () {
						done2();
						assert.ok(false, 'Failure handler should not be executed!');
					}
				],
				ch: '0|s',
				sh: [
					function () {
						assert.ok(true, 'Success handler is executed');
					}
				]
		};
		var attrs = Object.assign({}, defaults, attributes);
		var call = new Wicket.Ajax.Call();
		call.ajax(attrs);
	};

	// Ajax tests are executed only when run with Web Server
	if ( !QUnit.isLocal ) {

		let logError;

		module('Wicket.Ajax', {
			beforeEach: function() {
				// unsubscribe all global listeners
				Wicket.Event.unsubscribe();
				logError = Wicket.Log.error;
			},
			afterEach: function() {
				Wicket.Log.error = logError;
				delete Wicket.scriptAfterMissing;
			}
		});

		test('processEvaluation with mock data.', assert => {
			Wicket.assert = assert;
			assert.expect(2);

			var attrs = {
				u: 'data/ajax/evaluationId.xml',
				c: 'evaluationId'
			};
			execute(attrs, assert);
		});

		/**
		 * Suspends execution.
		 */
		test('processEvaluation with suspend.', assert => {
			Wicket.assert = assert;
			assert.expect(2);

			var attrs = {
				u: 'data/ajax/evaluationIdentifierAndCodeId.xml',
				c: 'evaluationIdentifierAndCodeId'
			};
			execute(attrs, assert);
		});

		/**
		 * Suspends executions.
		 */
		test('processEvaluation*s* with suspend.', assert => {
			Wicket.assert = assert;
			assert.expect(4);

			var attrs = {
				u: 'data/ajax/multipleEvaluationsWithIdentifier.xml',
				c: 'multipleEvaluationsWithIdentifier'
			};
			execute(attrs, assert);
		});

		test('suspendCall() fails once the evaluation is over.', assert => {
			Wicket.assert = assert;
			const done = assert.async();
			assert.expect(3);

			const attrs = {
				u: 'data/ajax/suspendOutsideEvaluation.xml',
				sh: [
					function () {
						const logError = Wicket.Log.error;
						const errors = [];
						Wicket.Log.error = function (message) {
							errors.push(message);
						};
						try {
							assert.strictEqual(Wicket.Ajax.suspendCall(), undefined,
								'No suspension outside an evaluation');
						} finally {
							Wicket.Log.error = logError;
						}
						assert.deepEqual(errors, ["Can't suspend: no Ajax call in process"],
							'Suspending outside an evaluation is logged');
						done();
					}
				]
			};
			execute(attrs, assert, done);
		});

		test('a script that throws does not stop the next script of its evaluation', assert => {
			const done = assert.async();
			const originalOnError = window.onerror;
			let reportedError;
			window.onerror = function (message, source, line, column, error) {
				if (error && error.message === 'Wicket evaluation test') {
					reportedError = error;
					return true;
				}
				return originalOnError ? originalOnError.apply(this, arguments) : false;
			};

			execute({
				u: 'data/ajax/failingEvaluation.xml',
				sh: [function () {
					assert.strictEqual(Wicket.evaluationMarker, true, 'The second script ran');
					window.setTimeout(function () {
						window.onerror = originalOnError;
						delete Wicket.evaluationMarker;
						assert.ok(reportedError, 'The error reached window.onerror');
						done();
					}, 10);
				}]
			}, assert, done);
		});

		test('processData publishes data entries in order, after evaluations.', assert => {
			const done = assert.async();
			assert.expect(5);

			Wicket.dataTestEvaluated = false;
			const received = [];

			const attrs = {
				u: 'data/ajax/dataResponse.xml'
			};

			const subscriber = function (jqEvent, callAttrs, name, value) {
				assert.ok(Wicket.dataTestEvaluated, 'Data is published after the evaluations');
				assert.equal(callAttrs.u, attrs.u, 'Data is published with the attributes of the call');
				received.push([name, value]);
			};
			Wicket.Event.subscribe(Wicket.Event.Topic.AJAX_CALL_DATA, subscriber);

			attrs.sh = [
				function () {
					Wicket.Event.unsubscribe(Wicket.Event.Topic.AJAX_CALL_DATA, subscriber);
					assert.deepEqual(received, [['first', '{"value":"a]]>b"}'], ['second', 'two']],
						'All data is published, in order, before the success handlers');
					done();
				}
			];

			execute(attrs, assert, done);
		});

		test('processComponent, normal case.', assert => {
			const done = assert.async();
			assert.expect(2);

			assert.equal(document.getElementById('componentToReplace').textContent, 'old body', 'The component is existing and has the old innerHTML');

			var attrs = {
				u: 'data/ajax/componentId.xml',
				c: 'componentId',
				sh: [
					function() {
						done();
						assert.equal(document.getElementById('componentToReplace').textContent, 'new body', 'The component must be replaced');
					}
				]
			};
			execute(attrs, assert, done);
		});


		test('processScript() a script that does not load stops neither its response nor the next call on the channel.', assert => {
			assert.timeout(5000);
			assert.expect(9);
			const done = assert.async();
			const reported = [];
			let completed = 0;

			Wicket.Log.error = function() {
				reported.push(arguments[1]);
				assert.notOk(Wicket.scriptAfterMissing, 'The next script waits');
			};

			const attributes = {
				u: 'data/ajax/missingScript.xml',
				c: 'componentToReplace',
				ch: 'missingScript|s',
				sh: [
					function() {
						assert.equal(document.getElementById('componentToReplace').textContent, 'new body', 'The component must be replaced');
						assert.ok(Wicket.scriptAfterMissing, 'The next script is executed');
						assert.notOk(document.querySelector('script[src="data/doesNotExist.js"]'), 'The element is removed');
						// the next call has to do both again
						document.getElementById('componentToReplace').textContent = 'old body';
						delete Wicket.scriptAfterMissing;
					}
				],
				coh: [
					function() {
						completed++;
						if (completed === 2) {
							assert.deepEqual(reported, ['data/doesNotExist.js', 'data/doesNotExist.js'], 'Both calls request the script');
							done();
						}
					}
				]
			};
			// the second call waits in the queue of the channel for the first one
			execute(attributes, assert, done);
			execute(attributes, assert, done);
		});

		test('processComponent() but the old component doesn\'t exist.', assert => {
			const done = assert.async();
			assert.expect(2);

			var oldWicketLogError = Wicket.Log.error;

			Wicket.Log.error = function() {
				assert.equal(arguments[1], "componentToReplaceDoesNotExist");

				// restore the original method
				Wicket.Log.error = oldWicketLogError;
			};

			var attrs = {
				u: 'data/ajax/componentDoesNotExistsId.xml',
				c: 'componentDoesNotExistsId',
				sh: [
					function() {
						done();
						assert.equal(document.getElementById('componentToReplaceDoesNotExist'), null, 'A component with id \'componentToReplaceDoesNotExist\' must not exist!');
					}
				]
			};
			execute(attrs, assert, done);
		});

		test('processComponent() replace a component with a table with scripts inside.', assert => {
			const done = assert.async();
			Wicket.testDone = done;
			Wicket.assert = assert;
			assert.expect(4);

			var attrs = {
				u: 'data/ajax/complexComponentId.xml',
				c: 'complexComponentId',
				sh: [
					function() {
						done();
						assert.equal(document.getElementById('componentToReplace').tagName.toLowerCase(), 'table', 'A component with id \'componentToReplace\' must be a table now!');
					}
				]
			};
			execute(attrs, assert, done);

		});


		test('scripts and styles get the nonce of the document instead of the one in the header of the response.', assert => {
			const done = assert.async();
			assert.expect(12);

			Wicket.Event.subscribe(Wicket.Event.Topic.AJAX_CALL_DATA, function (jqEvent, callAttrs, name, value) {
				Wicket.Event.unsubscribe(Wicket.Event.Topic.AJAX_CALL_DATA);
				assert.equal(value, '<b nonce="responseNonce"></b>', 'The data of the application is kept');
			});

			const nonce = function (selector) {
				return document.querySelector(selector).nonce;
			};

			execute({
				u: 'data/ajax/nonce.xml',
				c: 'componentToReplace',
				bsh: [
					function(attrs, xhr) {
						xhr.getResponseHeader = name => name === 'Wicket-Ajax-Nonce' ? 'responseNonce' : null;
					}
				],
				sh: [
					function() {
						assert.equal(nonce('script[src="data/test.js?nonce"]'), 'documentNonce', 'An external script');
						assert.equal(nonce('link[href="data/test.css?nonce"]'), 'documentNonce', 'An external stylesheet');
						assert.equal(nonce('#styleWithNonce'), 'documentNonce', 'A style');
						assert.equal(nonce('#scriptWithNonce'), 'documentNonce', 'A script in the markup of a component');
						assert.equal(nonce('#scriptWithOtherNonce'), 'responseNonce2', 'A nonce that only starts with the one of the response is kept');
						assert.equal(document.getElementById('componentToReplace').textContent, 'responseNonce nonce="documentNonce"', 'A text is kept, except where it is written as the attribute');
						assert.equal(document.getElementById('componentToReplace').getAttribute('data-nonce'), 'responseNonce', 'Another attribute is kept');
						assert.equal(nonce('#scriptWithoutNonce'), '', 'A script without a nonce does not get one');
						assert.equal(Wicket.evaluatedNonce, 'documentNonce', 'An evaluated script');
						assert.equal(Wicket.priorityEvaluatedNonce, 'documentNonce', 'A script that is evaluated first');
						assert.equal(Wicket.evaluatedMarkup, '<style nonce="documentNonce"></style>', 'An element that a script writes');
						delete Wicket.evaluatedMarkup;
						delete Wicket.evaluatedNonce;
						delete Wicket.priorityEvaluatedNonce;
						done();
					}
				]
			}, assert, done);
		});

		test('a nonce that is only in the content of an update is not replaced.', assert => {
			const update = '<ajax-response><nonce>contentNonce</nonce><component id="componentToReplace"><![CDATA[' +
				'<span id="componentToReplace">new body<script id="scriptWithContentNonce" nonce="contentNonce"></script></span>' +
				']]></component></ajax-response>';

			Wicket.Ajax.process(update);
			assert.equal(document.querySelector('#scriptWithContentNonce').nonce, 'contentNonce');
		});

		test('a response without the header keeps the nonces and the text of its content.', assert => {
			const update = '<ajax-response><nonce>contentNonce</nonce><evaluate>a nonce="null" nonce="contentNonce"</evaluate></ajax-response>';
			const envelope = Wicket.Xml.parse(update);
			const xhr = { readyState: 4, responseText: update, getResponseHeader: () => null };

			new Wicket.Ajax.Call().processAjaxResponse(envelope, 'success', xhr, { attrs: {}, steps: [] });
			assert.equal(envelope.querySelector('evaluate').textContent, 'a nonce="null" nonce="contentNonce"');
		});

		// loads the engine in a frame, with a script that has another nonce and an element that hides
		// document.currentScript, and passes on the nonce of an element that is updated there
		const updateInFrame = function (engineNonce, callback) {
			const sources = Array.from(document.querySelectorAll('script[src*="jquery-"], script[src*="wicket-ajax"]'), script => script.src);
			const frame = document.createElement('iframe');
			const load = function () {
				const frameDocument = frame.contentDocument;
				if (sources.length > 0) {
					const script = frameDocument.createElement('script');
					script.src = sources.shift();
					script.nonce = engineNonce;
					script.onload = load;
					frameDocument.head.appendChild(script);
					return;
				}
				const wicket = frame.contentWindow.Wicket;
				const context = { attrs: {}, steps: [] };
				const update = wicket.Xml.parse('<ajax-response><component id="updated"><![CDATA[' +
					'<span id="updated" nonce="responseNonce"></span>]]></component></ajax-response>');
				const xhr = {
					readyState: 4,
					responseText: '',
					getResponseHeader: name => name === 'Wicket-Ajax-Nonce' ? 'responseNonce' : null
				};
				new wicket.Ajax.Call().processAjaxResponse(update, 'success', xhr, context);
				context.steps.shift()();
				context.steps.shift()(function () {});
				callback(frameDocument.getElementById('updated').nonce);
			};
			// Firefox replaces the first document of the frame before the load event
			frame.onload = function () {
				frame.contentDocument.head.innerHTML = '<script nonce="otherNonce"></script>';
				frame.contentDocument.body.innerHTML = '<img name="currentScript" nonce="otherNonce"><span id="updated"></span>';
				load();
			};
			document.getElementById('qunit-fixture').appendChild(frame);
		};

		test('an element named currentScript does not change the nonce of the document.', assert => {
			const done = assert.async();
			updateInFrame('documentNonce', nonce => {
				assert.equal(nonce, 'documentNonce');
				done();
			});
		});

		test('the nonce is kept when the engine was added without one.', assert => {
			const done = assert.async();
			updateInFrame('', nonce => {
				assert.equal(nonce, 'responseNonce');
				done();
			});
		});

		test('processComponent() replace title\'s text.', assert => {
			const done = assert.async();
			assert.expect(1);

			var oldTitle = document.title;

			var attrs = {
				u: 'data/ajax/componentToReplaceTitle.xml',
				c: 'componentToReplaceTitle',
				sh: [
					function() {
						done();
						assert.equal(document.title, 'new title', 'The title text should be updated!');
						document.title = oldTitle;
					}
				]
			};
			execute(attrs, assert, done);
		});

		test('non-wicket response.', assert => {
			const done = assert.async();
			assert.expect(2);

			var attrs = {
				u: 'data/ajax/nonWicketResponse.json',
				dt: 'json', // datatype
				wr: false, // not Wicket's <ajax-response>
				sh: [
					function(attributes, jqXHR, data, textStatus) {
						done();
						var expected = {
							one: 1,
							two: '2',
							three: true
						};
						assert.deepEqual(data, expected);
						assert.equal('success', textStatus);
					}
				]
			};
			execute(attrs, assert, done);
		});

		test('listen on several events.', assert => {
			const done = assert.async();
			assert.expect(4);

			var calls = 0;

			var attrs = {
				u: 'data/ajax/nonWicketResponse.json',
				e: [ 'event1', 'event2' ],
				dt: 'json', // datatype
				wr: false, // not Wicket's <ajax-response>
				sh: [
					function(attributes, jqXHR, data, textStatus) {
						var expected = {
							one: 1,
							two: '2',
							three: true
						};
						assert.deepEqual(data, expected);
						assert.equal('success', textStatus);

						if (++calls === 2) {
							done();
							Wicket.Event.remove(window, "event1 event2");
						}
					}
				]
			};

			Wicket.Ajax.ajax(attrs);

			Wicket.Event.fire(window, "event1");
			Wicket.Event.fire(window, "event2");
		});


		// a behavior on a page renders no component id
		test('listen on the children of a page.', assert => {
			assert.expect(1);

			const fixture = document.getElementById('qunit-fixture');
			const button = document.createElement('button');
			button.type = 'button';
			button.className = 'delegated';
			fixture.appendChild(button);

			const attrs = {
				u: 'data/ajax/nonWicketResponse.json',
				e: 'click',
				sel: '.delegated',
				ih: [
					function() {
						assert.ok(true, 'a click on a child of the page starts the call');
					}
				],
				pre: [
					function() {
						return false;
					}
				]
			};

			Wicket.Ajax.ajax(attrs);

			button.click();

			Wicket.Event.remove(window, 'click');
		});

		test('throttle execution.', assert => {
			const done = assert.async();
			assert.expect(2);

			var attrs = {
				tr: {
					id: "someId",
					d: 100, // in millis
					p: false
				},
				u: 'data/ajax/nonWicketResponse.json',
				e: 'event1',
				dt: 'json', // datatype
				wr: false, // not Wicket's <ajax-response>
				sh: [
					function(attributes, jqXHR, data, textStatus) {
						done();
						var expected = {
							one: 1,
							two: '2',
							three: true
						};
						assert.deepEqual(data, expected);
						assert.equal('success', textStatus);
					}
				]
			};

			Wicket.Ajax.ajax(attrs);

			// this one will be throttled
			Wicket.Event.fire(window, "event1");

			// this one will override the previous and will be throttled too
			Wicket.Event.fire(window, "event1");

			Wicket.Event.remove(window, "event1");
		});

		test('verify arguments to IAjaxCallListener handlers. Success scenario.', assert => {
			const done = assert.async();
			assert.expect(13);

			var attrs = {
				u: 'data/ajax/nonWicketResponse.json',
				e: 'event1',
				dt: 'json', // datatype
				wr: false, // not Wicket's <ajax-response>
				ih: [function() {assert.ok('Init handler should be called');}],
				dh: [function() {assert.ok('Done handler should be called');}],
				sh: [
					function(attributes, jqXHR, data, textStatus) {
						done();
						var expected = {
							one: 1,
							two: '2',
							three: true
						};
						assert.deepEqual(data, expected, 'Success: data deep equal');
						assert.equal('success', textStatus, 'Success: textStatus');
						assert.equal(attrs.u, attributes.u, 'Success: attributes equal');
						assert.ok(Wicket.isFunction(jqXHR.getResponseHeader), 'Success: Assert that jqXHR is a XMLHttpRequest');
					}
				],
				fh: [
					function(attributes, errorMessage) {
						assert.ok(false, 'Should not be called');
					}
				],
				bsh: [
					function(attributes, jqXHR, settings) {
						assert.equal(attrs.u, attributes.u, 'Before: attributes equal');
						assert.ok(Wicket.isFunction(jqXHR.getResponseHeader), 'Before: Assert that jqXHR is a XMLHttpRequest');
						assert.ok(Wicket.isFunction(settings.beforeSend), 'Before: Assert that settings is the object used to make the Ajax call');
					}
				],
				ah: [
					function(attributes) {
						assert.equal(attrs.u, attributes.u, 'After: attributes equal');
					}
				],
				coh: [
					function(attributes, jqXHR, textStatus) {
						assert.ok(Wicket.isFunction(jqXHR.getResponseHeader), 'Complete: Assert that jqXHR is a XMLHttpRequest');
						assert.equal('success', textStatus, 'Complete: textStatus');
						assert.equal(attrs.u, attributes.u, 'Complete: attributes equal');
					}
				]
			};

			Wicket.Ajax.ajax(attrs);

			Wicket.Event.fire(window, "event1");
			Wicket.Event.remove(window, "event1");
		});

		test('verify arguments to IAjaxCallListener handlers. Failure scenario.', assert => {
			const done = assert.async();
			assert.expect(13);

			var attrs = {
				u: 'data/ajax/nonExisting.json',
				e: 'event1',
				dt: 'json', // datatype
				wr: false, // not Wicket's <ajax-response>
				ih: [function() {assert.ok('Init handler should be called');}],
				dh: [function() {assert.ok('Done handler should be called');}],
				sh: [
					function(attributes, jqXHR, data, textStatus) {
						assert.ok(false, 'Should not be called');
					}
				],
				fh: [
					function(attributes, jqXHR, errorMessage, textStatus) {
						done();
						assert.equal(attrs.u, attributes.u);
						assert.ok(typeof(jqXHR) === "object", "jqXHR should be passed");
						assert.equal(errorMessage, "Not Found", "Error message should be passed");
						assert.equal(textStatus, "error", "Text status should be passed");
					}
				],
				bsh: [
					function(attributes, jqXHR, settings) {
						assert.equal(attrs.u, attributes.u);
						assert.ok(Wicket.isFunction(jqXHR.getResponseHeader), 'Assert that jqXHR is a XMLHttpRequest');
						assert.ok(Wicket.isFunction(settings.beforeSend), 'Assert that settings is the object used to make the Ajax call');
					}
				],
				ah: [
					function(attributes) {
						assert.equal(attrs.u, attributes.u);
					}
				],
				coh: [
					function(attributes, jqXHR, textStatus) {
						assert.ok(Wicket.isFunction(jqXHR.getResponseHeader), 'Assert that jqXHR is a XMLHttpRequest');
						assert.equal('error', textStatus);
						assert.equal(attrs.u, attributes.u);
					}
				]
			};

			Wicket.Ajax.ajax(attrs);

			Wicket.Event.fire(window, "event1");
			Wicket.Event.remove(window, "event1");
		});

		/**
		 * Only attributes with non-default values are transferred to the client side.
		 * All defaults are initialized at the client side.
		 */
		test('verify default attributes.', assert => {
			const done = assert.async();
			assert.expect(26);

			var attrs = {
				u: 'data/ajax/nonWicketResponse.json',
				coh: [
					function(attributes, jqXHR, textStatus) {
						done();
						// requesting a .json file with the default dataType ('xml') is a
						// dataType/content mismatch; whether that surfaces as a parse failure
						// (textStatus 'parsererror') or is treated as a successful HTTP response
						// whose body just doesn't contain the expected <ajax-response> element
						// (textStatus 'success') depends on which wicket-ajax.js engine is active
						assert.ok(textStatus === "success" || textStatus === "parsererror", "textStatus");
						assert.equal(attributes.u, attrs.u, "url");
						assert.deepEqual(attributes.e, [ "domready" ], "events");
						assert.equal(attributes.event, null, "No event for 'domready'");
						assert.equal(attributes.ch, '0|s', 'channel');
						assert.equal(attributes.dt, 'xml', 'data type');
						assert.equal(attributes.wr, true, 'wicket ajax response');
						assert.equal(attributes.m, 'GET', 'method');
						assert.ok(Wicket.isWindow(attributes.c), 'component');
						assert.ok(attributes.f === undefined, 'form');
						assert.ok(attributes.mp === undefined, 'multipart');
						assert.ok(attributes.sc === undefined, 'submitting component');
						assert.ok(attributes.i === undefined, 'indicator');
						assert.ok(attributes.pre === undefined, 'preconditions');
						assert.ok(attributes.ih === undefined, 'init handlers');
						assert.ok(attributes.bh === undefined, 'before handlers');
						assert.ok(attributes.ah === undefined, 'after handler');
						assert.ok(attributes.sh === undefined, 'success handlers');
						assert.ok(attributes.fh === undefined, 'failure handlers');
						assert.deepEqual(attrs.coh, attributes.coh, 'complete handlers');
						assert.ok(attributes.dh === undefined, 'done handlers');
						assert.ok(attributes.ep === undefined, 'extra parameters');
						assert.ok(attributes.dep === undefined, 'dynamic extra parameters');
						assert.equal(attributes.async, true, 'asynchronous');
						assert.equal(attributes.rt, 0, 'request timeout');
						assert.equal(attributes.pd, false, 'prevent default');
					}
				]
			};

			Wicket.Ajax.ajax(attrs);
		});

		test('verify arguments to global listeners. Success scenario.', assert => {
			const done = assert.async();
			assert.expect(14);

			var attrs = {
				u: 'data/ajax/nonWicketResponse.json',
				e: 'event1',
				dt: 'json', // datatype
				wr: false // not Wicket's <ajax-response>
			};

			Wicket.Event.subscribe('/ajax/call/init', function(jqEvent, attributes) {
				assert.equal(attrs.u, attributes.u, 'Complete: attrs');
			});

			Wicket.Event.subscribe('/ajax/call/success', function(jqEvent, attributes, jqXHR, data, textStatus) {
				done();
				var expected = {
					one: 1,
					two: '2',
					three: true
				};
				assert.ok(attributes.event && typeof attributes.event.target !== 'undefined', "There must be an event for non-'domready' events");
				assert.deepEqual(data, expected, 'Success: data');
				assert.equal('success', textStatus, 'Success: textStatus');
				assert.equal(attrs.u, attributes.u, 'Success: attrs');
				assert.ok(Wicket.isFunction(jqXHR.getResponseHeader), 'Success: Assert that jqXHR is a XMLHttpRequest');
			});

			Wicket.Event.subscribe('/ajax/call/failure', function(jqEvent, attributes) {
				assert.ok(false, 'Failure handler should not be called');
			});

			Wicket.Event.subscribe('/ajax/call/beforeSend', function(jqEvent, attributes, jqXHR, settings) {
				assert.equal(attrs.u, attributes.u, 'Before: attrs');
				assert.ok(Wicket.isFunction(jqXHR.getResponseHeader), 'Before: Assert that jqXHR is a XMLHttpRequest');
				assert.ok(Wicket.isFunction(settings.beforeSend), 'Before: Assert that settings is the object used to make the Ajax call');
			});

			Wicket.Event.subscribe('/ajax/call/after', function(jqEvent, attributes) {
				assert.equal(attrs.u, attributes.u, 'After: attrs');
			});

			Wicket.Event.subscribe('/ajax/call/complete', function(jqEvent, attributes, jqXHR, textStatus) {
				assert.ok(Wicket.isFunction(jqXHR.getResponseHeader), 'Complete: Assert that jqXHR is a XMLHttpRequest');
				assert.equal('success', textStatus, 'Complete: textStatus');
				assert.equal(attrs.u, attributes.u, 'Complete: attrs');
			});

			Wicket.Event.subscribe('/ajax/call/done', function(jqEvent, attributes) {
				assert.equal(attrs.u, attributes.u, 'Done: attrs');

				// unregister all subscribers
				Wicket.Event.unsubscribe();
			});

			Wicket.Ajax.ajax(attrs);

			Wicket.Event.fire(window, "event1");
			Wicket.Event.remove(window, "event1");
		});

		test('verify arguments to global listeners. Failure scenario.', assert => {
			const done = assert.async();
			assert.expect(13);

			var attrs = {
				u: 'data/ajax/nonExisting.json',
				e: 'event1',
				dt: 'json', // datatype
				wr: false // not Wicket's <ajax-response>
			};

			Wicket.Event.subscribe('/ajax/call/init', function(jqEvent, attributes) {
				assert.equal(attrs.u, attributes.u, 'Complete: attrs');
			});

			Wicket.Event.subscribe('/ajax/call/success', function(jqEvent, attributes, jqXHR, data, textStatus) {
				assert.ok(false, 'Success handles should not be called');
			});

			Wicket.Event.subscribe('/ajax/call/failure', function(jqEvent, attributes, jqXHR, errorThrown, textStatus) {
				done();
				assert.equal('Not Found', errorThrown, 'Failure: errorThrown');
				assert.ok(Wicket.isFunction(jqXHR.getResponseHeader), 'Failure: Assert that jqXHR is a XMLHttpRequest');
				assert.equal('error', textStatus, 'Failure: textStatus');
				assert.equal(attrs.u, attributes.u, 'Failure: attrs');
			});

			Wicket.Event.subscribe('/ajax/call/beforeSend', function(jqEvent, attributes, jqXHR, settings) {
				assert.equal(attrs.u, attributes.u, 'Before: attrs');
				assert.ok(Wicket.isFunction(jqXHR.getResponseHeader), 'Before: Assert that jqXHR is a XMLHttpRequest');
				assert.ok(Wicket.isFunction(settings.beforeSend), 'Before: Assert that settings is the object used to make the Ajax call');
			});

			Wicket.Event.subscribe('/ajax/call/after', function(jqEvent, attributes) {
				assert.equal(attrs.u, attributes.u, 'After: attrs');
			});

			Wicket.Event.subscribe('/ajax/call/complete', function(jqEvent, attributes, jqXHR, textStatus) {
				assert.ok(Wicket.isFunction(jqXHR.getResponseHeader), 'Complete: Assert that jqXHR is a XMLHttpRequest');
				assert.equal('error', textStatus, 'Complete: textStatus');
				assert.equal(attrs.u, attributes.u, 'Complete: attrs');
			});

			Wicket.Event.subscribe('/ajax/call/done', function(jqEvent, attributes) {
				assert.equal(attrs.u, attributes.u, 'Complete: attrs');

				// unregister all subscribers
				Wicket.Event.unsubscribe();
			});

			Wicket.Ajax.ajax(attrs);

			Wicket.Event.fire(window, "event1");
			Wicket.Event.remove(window, "event1");

		});

		test('show/hide incrementally (WICKET-4364)', assert => {
			const done = assert.async();
			assert.expect(6);

			var indicator = document.createElement('div');
			indicator.id = 'indicator';
			var el = document.createElement('div');
			el.id = 'elementId';
			var fixture = document.getElementById('qunit-fixture');
			fixture.appendChild(indicator);
			fixture.appendChild(el);

			// returns the number of 'shows' of the indicator
			var getCurrentCount = function () {
				var count = indicator.getAttribute('showIncrementallyCount');
				return count ? parseInt(count, 10) : 0;
			};

			// called as 'success' for requestOne and as 'failure' for requestTwo
			var successFailureHandler = function () {
				var count = getCurrentCount();
				assert.ok(count === 1 || count === 2, "'showIncrementallyCount' must be 1 or 2. Value is: " + count);
				assert.equal('block', window.getComputedStyle(indicator).display, "Indicator's display must be 'block'");
			};

			var attrs = {
				u: 'data/ajax/nonWicketResponse.json',
				e: 'event1',
				i: indicator.id,
				c: el.id,
				dt: 'json', // datatype
				sh: [ successFailureHandler ],
				fh: [ successFailureHandler ],
				wr: false // not Wicket's <ajax-response>
			};

			// binds requestOne (success)
			Wicket.Ajax.ajax(attrs);

			var attrsTwo = Object.assign({}, attrs, {
				u: 'data/ajax/nonExisting.json'
			});
			// binds requestTwo (failure - non-existing URL => error 404)
			Wicket.Ajax.ajax(attrsTwo);

			var attrsThree = Object.assign({}, attrs, {
				pre: [
					function () {
						done();
						assert.ok(true, 'Request 3: Precondition called.');

						var count = getCurrentCount();
						assert.equal(0, count, "'showIncrementallyCount' must be 0 after the executions but is: " + count);
						indicator.remove();
						Wicket.Event.remove(el);
						el.remove();

						return false;
					}
				]
			});
			// binds requestThree - not executed due to precondition
			Wicket.Ajax.ajax(attrsThree);

			// fire all requests
			Wicket.Event.fire(el, "event1");
		});

		/**
		 * When using GET method the parameters should be added to 'settings.url'
		 * WICKET-4606
		 */
		test('verify dynamic parameters are appended to the Ajax GET params.', assert => {
			const done = assert.async();
			assert.expect(5);

			var attrs = {
				u: 'data/ajax/nonExisting.json',
				e: 'event1',
				m: 'get',
				dt: 'json', // datatype
				wr: false, // not Wicket's <ajax-response>
				dep: [ function() {return { "one": 1, "two": 2 }; } ]
			};

			Wicket.Event.subscribe('/ajax/call/beforeSend', function(jqEvent, attributes, jqXHR, settings) {
				assert.equal(attrs.u, attributes.u, 'Before: attrs');
				assert.ok(Wicket.isFunction(jqXHR.getResponseHeader), 'Before: Assert that jqXHR is a XMLHttpRequest');
				assert.ok(Wicket.isFunction(settings.beforeSend), 'Before: Assert that settings is the object used to make the Ajax call');
				assert.ok(settings.url.indexOf('one=1') > 0, 'Parameter "one" with value "1" is found');
				assert.ok(settings.url.indexOf('two=2') > 0, 'Parameter "two" with value "2" is found');
				done();

				Wicket.Event.unsubscribe();
		});

			Wicket.Ajax.ajax(attrs);
			Wicket.Event.fire(window, "event1");
			Wicket.Event.remove(window, "event1");
		});

		/**
		 * When using POST method the parameters should be added to 'settings.data'
		 * WICKET-4606
		 */
		test('verify dynamic parameters are appended to the Ajax POST params.', assert => {
			const done = assert.async();
			assert.expect(7);

			var attrs = {
				u: 'data/ajax/nonExisting.json',
				e: 'event1',
				m: 'post',
				ep: [ {name: 'one', value: 'static1'}, {name: 'one', value: 'static2'} ],
				dt: 'json', // datatype
				wr: false, // not Wicket's <ajax-response>
				dep: [ function() {return [ {name: "one", value: 'dynamic1'}, {name: "one", value: 'dynamic2'} ]; } ]
			};

			Wicket.Event.subscribe('/ajax/call/beforeSend', function(jqEvent, attributes, jqXHR, settings) {
				assert.equal(attrs.u, attributes.u, 'Before: attrs');
				assert.ok(Wicket.isFunction(jqXHR.getResponseHeader), 'Before: Assert that jqXHR is a XMLHttpRequest');
				assert.ok(Wicket.isFunction(settings.beforeSend), 'Before: Assert that settings is the object used to make the Ajax call');
				assert.ok(settings.data.indexOf('one=static1') > -1, 'Parameter "one" with value "static1" is found');
				assert.ok(settings.data.indexOf('one=static2') > -1, 'Parameter "one" with value "static2" is found');
				assert.ok(settings.data.indexOf('one=dynamic1') > -1, 'Parameter "one" with value "dynamic1" is found');
				assert.ok(settings.data.indexOf('one=dynamic2') > -1, 'Parameter "one" with value "dynamic2" is found');
				done();

				Wicket.Event.unsubscribe();
			});

			Wicket.Ajax.ajax(attrs);
			Wicket.Event.fire(window, "event1");
			Wicket.Event.remove(window, "event1");
		});

		test('dynamic parameters that are not functions are not sent.', assert => {
			const done = assert.async();
			assert.expect(2);

			const attrs = {
				u: 'data/ajax/nonExisting.json',
				e: 'event1',
				m: 'get',
				dt: 'json', // datatype
				wr: false, // not Wicket's <ajax-response>
				dep: [
					'return { "one": 1 };',
					function() {return { "two": 2 }; }
				]
			};

			Wicket.Event.subscribe('/ajax/call/beforeSend', function(jqEvent, attributes, jqXHR, settings) {
				assert.equal(settings.url.indexOf('one=1'), -1, 'Parameter "one" is not sent');
				assert.ok(settings.url.indexOf('two=2') > 0, 'Parameter "two" with value "2" is found');
				done();

				Wicket.Event.unsubscribe();
			});

			Wicket.Ajax.ajax(attrs);
			Wicket.Event.fire(window, "event1");
			Wicket.Event.remove(window, "event1");
		});

		test('call listeners that are not functions are ignored.', assert => {
			const done = assert.async();
			assert.expect(2);

			const logError = Wicket.Log.error;
			const ignored = [];
			Wicket.Log.error = function(message, listener) {
				// a call of an earlier test may still fail here
				if (message.indexOf('Ajax call listener') === 0) {
					ignored.push(listener);
				}
			};
			window.compiledListeners = [];

			const attrs = {
				u: 'data/ajax/emptyAjaxResponse.xml',
				e: 'event1',
				bh: ['window.compiledListeners.push("before");'],
				bsh: ['window.compiledListeners.push("beforeSend");'],
				ah: ['window.compiledListeners.push("after");'],
				sh: ['window.compiledListeners.push("success");'],
				coh: ['window.compiledListeners.push("complete");'],
				dh: [
					'window.compiledListeners.push("done");',
					function() {
						Wicket.Log.error = logError;

						assert.deepEqual(window.compiledListeners, [], 'No string is executed');
						assert.deepEqual(ignored, [].concat(attrs.bh, attrs.bsh, attrs.ah, attrs.sh, attrs.coh, attrs.dh[0]), 'Every string is reported');
						delete window.compiledListeners;
						done();
					}
				]
			};

			Wicket.Ajax.ajax(attrs);
			Wicket.Event.fire(window, "event1");
			Wicket.Event.remove(window, "event1");
		});

		test('empty call listeners and dynamic parameters are not reported.', assert => {
			const done = assert.async();
			assert.expect(2);

			const logError = Wicket.Log.error;
			const reported = [];
			Wicket.Log.error = function(message, entry) {
				// a call of an earlier test may still fail here
				if (message.indexOf('is not a function') > 0) {
					reported.push(entry);
				}
			};

			// as in [condition ? listener : null] and [condition && listener]
			const empty = [null, undefined, '', false];
			const attrs = {
				u: 'data/ajax/emptyAjaxResponse.xml',
				e: 'event1',
				dep: empty,
				bh: empty,
				bsh: empty,
				ah: empty,
				sh: empty.concat(function() {
					assert.ok(true, 'The listener after them is called');
				}),
				coh: empty,
				dh: empty.concat(function() {
					Wicket.Log.error = logError;

					assert.deepEqual(reported, [], 'No empty entry is reported');
					done();
				})
			};

			Wicket.Ajax.ajax(attrs);
			Wicket.Event.fire(window, "event1");
			Wicket.Event.remove(window, "event1");
		});

		test('empty preconditions do not stop the call.', assert => {
			const done = assert.async();
			assert.expect(3);

			const consoleError = console.error;
			const reported = [];
			console.error = function(message, precondition) {
				if (String(message).indexOf('Ajax precondition') === 0) {
					reported.push(precondition);
				}
			};

			const attrs = {
				u: 'data/ajax/emptyAjaxResponse.xml',
				e: 'event1',
				// as in [condition ? check : null] and [condition && check]
				pre: [null, undefined, '', false, function() {
					assert.ok(true, 'The precondition after them is checked');
					return true;
				}],
				bsh: [function() {
					assert.ok(true, 'beforeSend handler is called');
				}],
				dh: [function() {
					console.error = consoleError;

					assert.deepEqual(reported, [], 'No empty entry is reported');
					done();
				}]
			};

			Wicket.Ajax.ajax(attrs);
			Wicket.Event.fire(window, "event1");
			Wicket.Event.remove(window, "event1");
		});

		test('a precondition that is not a function stops the call.', assert => {
			const done = assert.async();
			assert.expect(1);

			const logEnabled = Wicket.Log.enabled;
			const consoleError = console.error;
			const reported = [];
			Wicket.Log.enabled = false; // as in production
			console.error = function(message, precondition) {
				if (String(message).indexOf('Ajax precondition') === 0) {
					reported.push(precondition);
				}
			};

			const attrs = {
				u: 'data/ajax/nonExisting.json',
				e: 'event1',
				dt: 'json', // datatype
				wr: false, // not Wicket's <ajax-response>
				pre: ['return true;'],
				bsh: [function() {
					assert.ok(false, 'beforeSend handlers should not be called');
				}],
				dh: [function() {
					Wicket.Log.enabled = logEnabled;
					console.error = consoleError;

					assert.deepEqual(reported, attrs.pre, 'The string is reported in the console');
					done();
				}]
			};

			Wicket.Ajax.ajax(attrs);
			Wicket.Event.fire(window, "event1");
			Wicket.Event.remove(window, "event1");
		});

		/**
		 * 'before' handlers are called even before preconditions
		 * WICKET-4649
		 */
		test('before handler.', assert => {
			const done = assert.async();
			assert.expect(3);

			var attrs = {
				u: 'data/ajax/nonExisting.json',
				e: 'event1',
				dt: 'json', // datatype
				wr: false, // not Wicket's <ajax-response>
				bh: [function(attributes) {
					assert.equal(attrs.u, attributes.u, 'Before: attrs');
				}],
				pre: [function() {
					assert.ok(true, "Precondition is called!");
					// do not allow calling of beforeSend handlers
					return false;
				}],
				bsh: [function() {
					assert.ok(false, 'beforeSend handles should not be called');
				}]
			};

			Wicket.Event.subscribe('/ajax/call/before', function(jqEvent, attributes) {
				assert.equal(attrs.u, attributes.u, 'Global before: attrs');
				done();
			});

			Wicket.Ajax.ajax(attrs);
			Wicket.Event.fire(window, "event1");
			Wicket.Event.remove(window, "event1");
		});

		/**
		 * Verifies the order of execution of the callbacks.
		 * The order must be: before, precondition, beforeSend, after, success, complete, done.
		 * Three consecutive executions are made on the same Ajax channel validating
		 * that they do not overlap.
		 */
		test('callbacks order - success scenario.', assert => {
			const done = assert.async();
			assert.expect(42);

			var order = 0,

			// the number of assertions per iteration
			numberOfTests = 14,

			// calculates the offset for the order depending on the execution number
			offset = function(extraData) {
				return numberOfTests * extraData.round;
			};

			var attrs = {
				u: 'data/ajax/emptyAjaxResponse.xml',
				e: 'event1',
				bh: [
					function(attrs) {
						assert.equal((1 + offset(attrs.event.extraData)), ++order, "Before handler");
					}
				],
				pre: [
					function(attrs) {
						assert.equal((3 + offset(attrs.event.extraData)), ++order, "Precondition");
						return true;
					}
				],
				bsh: [
					function(attrs) {
						assert.equal((5 + offset(attrs.event.extraData)), ++order, "BeforeSend handler");
					}
				],
				ah: [
					function(attrs) {
						assert.equal((7 + offset(attrs.event.extraData)), ++order, "After handler");
					}
				],
				sh: [
					function(attrs) {
						assert.equal((9 + offset(attrs.event.extraData)), ++order, "Success handler");
					}
				],
				fh: [
					function() {
						assert.ok(false, 'Should not be called');
					}
				],
				coh: [
					function(attrs) {
						assert.equal((11 + offset(attrs.event.extraData)), ++order, "Complete handler");
					}
				],
				dh: [
					function(attrs) {
						assert.equal((13 + offset(attrs.event.extraData)), ++order, "Done handler");
					}
				]
			};


			Wicket.Event.subscribe('/ajax/call/before', function(jqEvent, attrs) {
				assert.equal((2 + offset(attrs.event.extraData)), ++order, "Global before handler");
			});

			Wicket.Event.subscribe('/ajax/call/precondition', function(jqEvent, attrs) {
				assert.equal((4 + offset(attrs.event.extraData)), ++order, "Global precondition");
				return true;
			});

			Wicket.Event.subscribe('/ajax/call/beforeSend', function(jqEvent, attrs) {
				assert.equal((6 + offset(attrs.event.extraData)), ++order, "Global beforeSend handler");
			});

			Wicket.Event.subscribe('/ajax/call/after', function(jqEvent, attrs) {
				assert.equal((8 + offset(attrs.event.extraData)), ++order, "Global after handler");
			});

			Wicket.Event.subscribe('/ajax/call/success', function(jqEvent, attrs) {
				assert.equal((10 + offset(attrs.event.extraData)), ++order, "Global success handler");
			});

			Wicket.Event.subscribe('/ajax/call/failure', function() {
				assert.ok(false, 'Global failure handler should not be called');
			});

			Wicket.Event.subscribe('/ajax/call/complete', function(jqEvent, attrs) {
				assert.equal((12 + offset(attrs.event.extraData)), ++order, "Global complete handler");
			});

			Wicket.Event.subscribe('/ajax/call/done', function(jqEvent, attrs) {
				assert.equal((14 + offset(attrs.event.extraData)), ++order, "Global done handler");

				if (attrs.event.extraData.round === 2) {
					// unregister all global subscribers
					Wicket.Event.unsubscribe();
					Wicket.Event.remove(window, "event1");

					done();
				}
			});

			Wicket.Ajax.ajax(attrs);

			Wicket.Event.fire(window, "event1", {"round": 0}); // execution No1
			Wicket.Event.fire(window, "event1", {"round": 1}); // execution No2
			Wicket.Event.fire(window, "event1", {"round": 2}); // execution No3
		});

		/**
		 * Verifies the order of execution of the callbacks.
		 * The order must be: before, beforeSend, after, failure, complete.
		 * Three consecutive executions are made on the same Ajax channel validating
		 * that they do not overlap.
		 */
		test('callbacks order - failure scenario.', assert => {
			const done = assert.async();
			assert.expect(42);

			var order = 0,

			// the number of assertions per iteration
			numberOfTests = 14,

			// calculates the offset for the order depending on the execution number
			offset = function(extraData) {
				return numberOfTests * extraData.round;
			};

			var attrs = {
				u: 'data/ajax/nonExistingResponse.xml',
				e: 'event1',
				bh: [
					function(attrs) {
						assert.equal((1 + offset(attrs.event.extraData)), ++order, "Before handler");
					}
				],
				pre: [
					function(attrs) {
						assert.equal((3 + offset(attrs.event.extraData)), ++order, "Precondition");
						return true;
					}
				],
				bsh: [
					function(attrs) {
						assert.equal((5 + offset(attrs.event.extraData)), ++order, "BeforeSend handler");
					}
				],
				ah: [
					function(attrs) {
						assert.equal((7 + offset(attrs.event.extraData)), ++order, "After handler");
					}
				],
				sh: [
					function() {
						assert.ok(false, 'Should not be called');
					}
				],
				fh: [
					function(attrs) {
						assert.equal((9 + offset(attrs.event.extraData)), ++order, "Failure handler");
					}
				],
				coh: [
					function(attrs) {
						assert.equal((11 + offset(attrs.event.extraData)), ++order, "Complete handler");
					}
				],
				dh: [
					function(attrs) {
						assert.equal((13 + offset(attrs.event.extraData)), ++order, "Done handler");
					}
				]
			};


			Wicket.Event.subscribe('/ajax/call/before', function(jqEvent, attrs) {
				assert.equal((2 + offset(attrs.event.extraData)), ++order, "Global before handler");
			});

			Wicket.Event.subscribe('/ajax/call/precondition', function(jqEvent, attrs) {
				assert.equal((4 + offset(attrs.event.extraData)), ++order, "Global precondition");
				return true;
			});

			Wicket.Event.subscribe('/ajax/call/beforeSend', function(jqEvent, attrs) {
				assert.equal((6 + offset(attrs.event.extraData)), ++order, "Global beforeSend handler");
			});

			Wicket.Event.subscribe('/ajax/call/after', function(jqEvent, attrs) {
				assert.equal((8 + offset(attrs.event.extraData)), ++order, "Global after handler");
			});

			Wicket.Event.subscribe('/ajax/call/success', function() {
				assert.ok(false, 'Global failure handler should not be called');
			});

			Wicket.Event.subscribe('/ajax/call/failure', function(jqEvent, attrs) {
				assert.equal((10 + offset(attrs.event.extraData)), ++order, "Global failure handler");
			});

			Wicket.Event.subscribe('/ajax/call/complete', function(jqEvent, attrs) {
				assert.equal((12 + offset(attrs.event.extraData)), ++order, "Global complete handler");
			});

			Wicket.Event.subscribe('/ajax/call/done', function(jqEvent, attrs) {
				assert.equal((14 + offset(attrs.event.extraData)), ++order, "Global done handler");

				if (attrs.event.extraData.round === 2) {
					// unregister all global subscribers
					Wicket.Event.unsubscribe();

					Wicket.Event.remove(window, "event1");

					done();
				}
			});

			Wicket.Ajax.ajax(attrs);

			Wicket.Event.fire(window, "event1", {"round": 0}); // execution No1
			Wicket.Event.fire(window, "event1", {"round": 1}); // execution No2
			Wicket.Event.fire(window, "event1", {"round": 2}); // execution No3
		});

		/**
		 * Submits a nested multipart form (represented with <div>).
		 *
		 * https://issues.apache.org/jira/browse/WICKET-4673
		 */
		test('Submit nested form.', assert => {
			const done = assert.async();
			Wicket.testDone = done;
			Wicket.assert = assert;
			assert.expect(1);

			var attrs = {
				f:  "innerForm", // the id of the form to submit
				mp: true,  // multipart
				u:  "data/ajax/submitNestedForm.xml", // the mock response
				e:  "nestedFormSubmit", // the event
				c:  "innerSubmitButton", // the component that submits the form
				m:  "POST" // submit method
			};

			Wicket.Ajax.ajax(attrs);

			Wicket.Event.fire(attrs.c, "nestedFormSubmit");
		});


		/**
		 * Tests that Ajax call handlers are called when a (nested) multipart form
		 * is submitted with Ajax.
		 * The url points to Ajax response that contains an evaluation that starts the test.
		 */
		test('Submit nested form - success scenario.', assert => {
			const done = assert.async();
			Wicket.testDone = done;
			Wicket.assert = assert;
			assert.expect(9);

			var attrs = {
				f:  "innerForm", // the id of the form to submit
				mp: true,  // multipart
				u:  "data/ajax/submitNestedForm.xml", // the mock response
				e:  "nestedFormSubmit", // the event
				c:  "innerSubmitButton", // the component that submits the form
				m:  "POST", // submit method,
				ad: true, // do not allow default behavior
				bh: [ function(attrs) { assert.ok(true, "Before handler executed"); } ],
				pre: [ function(attrs) {assert.ok(true, "Precondition executed"); return true; } ],
				bsh: [ function(attrs) {
					assert.ok(true, "BeforeSend handler executed");
				} ],
				ah: [ function(attrs) { assert.ok(true, "After handler executed"); } ],
				sh: [ function(attrs) { assert.ok(true, "Success handler executed"); } ],
				fh: [ function(attrs) { assert.ok(false, "Failure handler should not be executed"); } ],
				coh: [
					function(attrs) {
						assert.ok(true, "Complete handler executed");
						assert.equal(attrs.event.defaultPrevented, false, "default behavior is allowed");
					}
				],
				dep: [
					function(attrs) {
						assert.ok(true, "Dynamic parameters are collected in success scenario!");
						return { 'dynamicEPName': 'dynamicEPValue' };
					}
				],
				ep: {
					'extraParamName': 'extraParamValue'
				}
			};

			Wicket.Ajax.ajax(attrs);

			Wicket.Event.fire(attrs.c, "nestedFormSubmit");
		});

		/**
		 * Tests that Ajax call handlers are called when a (nested) multipart form
		 * is submitted with Ajax.
		 * Since the url points to not existing resource the final result is a failure.
		 */
		test('Submit nested form - failure scenario.', assert => {
			const done = assert.async();
			Wicket.testDone = done;
			assert.expect(8);

			var attrs = {
				f:  "innerForm", // the id of the form to submit
				mp: true,  // multipart
				u:  "data/ajax/submitNestedForm-NotExist.xml", // the mock response
				e:  "nestedFormSubmit", // the event
				c:  "innerSubmitButton", // the component that submits the form
				m:  "POST", // submit method,
				ad: false,
				bh: [ function(attrs) { assert.ok(true, "Before handler executed"); } ],
				pre: [ function(attrs) {assert.ok(true, "Precondition executed"); return true; } ],
				bsh: [ function(attrs) {
					assert.ok(true, "BeforeSend handler executed");
				} ],
				ah: [ function(attrs) { assert.ok(true, "After handler executed"); } ],
				sh: [ function(attrs) { assert.ok(false, "Success handler should not be executed"); } ],
				fh: [ function(attrs) { assert.ok(true, "Failure handler executed"); done(); } ],
				coh: [
					function(attrs) {
						assert.ok(true, "Complete handler executed");
						assert.equal(attrs.event.defaultPrevented, false, "default behavior is not prevented");
					}
				],
				dep: [
					function(attrs) {
						assert.ok(true, "Dynamic parameters are collected in success scenario!");
						return { 'dynamicEPName': 'dynamicEPValue' };
					}
				],
				ep: {
					'extraParamName': 'extraParamValue'
				}
			};

			Wicket.Ajax.ajax(attrs);

			Wicket.Event.fire(attrs.c, "nestedFormSubmit");
		});


		/**
		 * Tests that submitting a of multipart form calls failure and complete handlers
		 * when the server is not reachable.
		 */
		test('Submit multipart form (server down).', assert => {
			const done = assert.async();
			Wicket.testDone = done;
			assert.expect(6);

			var attrs = {
				f:  "multipartForm", // the id of the form to submit
				mp: true,  // multipart
				u:  "http://non-existing.tld/some.xml", // emulate server down by using non-existing address
				e:  "multipartFormSubmitEvent", // the event
				c:  "multipartFormSubmit", // the component that submits the form
				m:  "POST", // submit method,
				rt: 100, // 100ms request timeout
				bh: [ function(attrs) { assert.ok(true, "Before handler executed"); } ],
				pre: [ function(attrs) {assert.ok(true, "Precondition executed"); return true; } ],
				bsh: [ function(attrs) { assert.ok(true, "BeforeSend handler executed"); } ],
				ah: [ function(attrs) { assert.ok(true, "After handler executed"); } ],
				sh: [ function(attrs) { assert.ok(false, "Success handler should not be executed"); } ],
				fh: [ function(attrs) { done(); assert.ok(true, "Failure handler executed"); } ],
				coh: [ function(attrs) { assert.ok(true, "Complete handler executed"); } ]
			};

			Wicket.Ajax.ajax(attrs);

			Wicket.Event.fire(attrs.c, "multipartFormSubmitEvent");
		});

		/**
		 * Tests that a huge response with more than 1000 evaluations is properly executed.
		 * FunctionsExecuter can execute at most 1000 functions in one go, the rest are executed
		 * in setTimeout() to prevent stack size exceeds.
		 * WICKET-4675
		 */
		test('Process response with 2k+ evaluations.', assert => {
			const done = assert.async();
			Wicket.testDone = done;
			Wicket.assert = assert;
			assert.expect(2133);

			var attrs = {
				u:  "data/ajax/manyEvaluationsResponse.xml", // the mock response
				e:  "manyEvaluations", // the event
				bh: [ function(attrs) { assert.ok(true, "Before handler executed"); } ],
				pre: [ function(attrs) {assert.ok(true, "Precondition executed"); return true; } ],
				bsh: [ function(attrs) { assert.ok(true, "BeforeSend handler executed"); } ],
				ah: [ function(attrs) { assert.ok(true, "After handler executed"); } ],
				sh: [ function(attrs) { assert.ok(true, "Success handler executed"); } ],
				fh: [ function(attrs) { assert.ok(false, "Failure handler should not be executed"); } ],
				coh: [ function(attrs) { assert.ok(true, "Complete handler executed"); } ]
			};

			Wicket.Ajax.ajax(attrs);

			Wicket.Event.fire(window, "manyEvaluations");
		});

		/**
		 * The DOM element of the HTML element is used as a context (this)
		 * in the callbacks.
		 * https://issues.apache.org/jira/browse/WICKET-5025
		 */
		test('The HTML DOM element should be the context in the callbacks - success case.', assert => {
			const done = assert.async();
			Wicket.testDone = done;
			assert.expect(6);

			var attrs = {
				u: 'data/ajax/emptyAjaxResponse.xml',
				c: 'usedAsContextWicket5025',
				e: 'asContextSuccess',
				bh: [ function() { assert.equal(this.id, 'usedAsContextWicket5025', "Before handler executed"); } ],
				pre: [ function() { assert.equal(this.id, 'usedAsContextWicket5025', "Precondition executed"); return true; } ],
				bsh: [ function() { assert.equal(this.id, 'usedAsContextWicket5025', "BeforeSend handler executed"); } ],
				ah: [ function() { assert.equal(this.id, 'usedAsContextWicket5025', "After handler executed"); } ],
				sh: [ function() { assert.equal(this.id, 'usedAsContextWicket5025', "Success handler executed"); } ],
				fh: [ function() { assert.ok(false, "Failure handler should not be executed"); } ],
				coh: [
					function() {
						assert.equal(this.id, 'usedAsContextWicket5025', "Complete handler executed");
						Wicket.Event.remove('usedAsContextWicket5025');
						done();
					}
				]
			};

			Wicket.Ajax.ajax(attrs);

			Wicket.Event.fire('usedAsContextWicket5025', "asContextSuccess");
		});

		/**
		 * The DOM element of the HTML element is used as a context (this)
		 * in the callbacks.
		 * https://issues.apache.org/jira/browse/WICKET-5025
		 */
		test('The HTML DOM element should be the context in the callbacks - failure case.', assert => {
			const done = assert.async();
			assert.expect(6);

			var attrs = {
				u: 'data/ajax/nonExisting.xml',
				c: 'usedAsContextWicket5025',
				e: 'asContextFailure',
				bh: [ function() { assert.equal(this.id, 'usedAsContextWicket5025', "Before handler executed"); } ],
				pre: [ function() { assert.equal(this.id, 'usedAsContextWicket5025', "Precondition executed"); return true; } ],
				bsh: [ function() { assert.equal(this.id, 'usedAsContextWicket5025', "BeforeSend handler executed"); } ],
				ah: [ function() { assert.equal(this.id, 'usedAsContextWicket5025', "After handler executed"); } ],
				sh: [ function() { assert.ok(false, "Success handler should not be executed"); } ],
				fh: [ function() { assert.equal(this.id, 'usedAsContextWicket5025', "Failure handler should not be executed"); } ],
				coh: [
					function() {
						assert.equal(this.id, 'usedAsContextWicket5025', "Complete handler executed");
						Wicket.Event.remove('usedAsContextWicket5025');
						done();
					}
				]
			};

			Wicket.Ajax.ajax(attrs);

			Wicket.Event.fire('usedAsContextWicket5025', "asContextFailure");
		});

		/**
		 * 'null' values passed to _asParamArray() should be spliced
		 * See http://markmail.org/message/khuc2v37aakzyfth
		 * WICKET-5759
		 */
		test('_asParamArray() should drop nulls.', assert => {
			const done = assert.async();
			assert.expect(1);

			var attrs = {
				u: 'data/ajax/componentId.xml',
				e: 'event1',
				ep: [null, {name: "name", value: "value"}, null, null],
				bsh: [function(attributes) {
					var ep = attributes.ep;
					assert.equal(1, ep.length, 'The null values in the extra parameters should be dropped');
					done();
				}]
			};

			Wicket.Ajax.ajax(attrs);
			Wicket.Event.fire(window, "event1");
			Wicket.Event.remove(window, "event1");
		});

		test('Do not hide the indicator if redirecting.', assert => {
			const done = assert.async();
			assert.expect(2);

			var oldRedirect = Wicket.Ajax.redirect;
			Wicket.Ajax.redirect = function() {};

			var attrs = {
				u: 'data/ajax/redirectAjaxResponse.xml',
				e: 'event1',
				i: 'ajaxIndicator',
				sh: [function(attrs, jqXHR, data, textStatus) {
					var indicatorEl = Wicket.$(attrs.i);
					assert.equal("1", indicatorEl.getAttribute("showIncrementallyCount"));
				}],
				coh: [function(attrs, jqXHR, textStatus) {
					var indicatorEl = Wicket.$(attrs.i);
					assert.equal("1", indicatorEl.getAttribute("showIncrementallyCount"));
					Wicket.Ajax.redirect = oldRedirect;
					done();
				}]
			};

			Wicket.Ajax.ajax(attrs);
			Wicket.Event.fire(window, "event1");
			Wicket.Event.remove(window, "event1");
		});

		test('Do hide the indicator if not redirecting.', assert => {
			const done = assert.async();
			assert.expect(2);

			var attrs = {
				u: 'data/ajax/emptyAjaxResponse.xml',
				e: 'event1',
				i: 'ajaxIndicator',
				sh: [function(attrs, jqXHR, data, textStatus) {
					var indicatorEl = Wicket.$(attrs.i);
					assert.equal("1", indicatorEl.getAttribute("showIncrementallyCount"));
				}],
				coh: [function(attrs, jqXHR, textStatus) {
					var indicatorEl = Wicket.$(attrs.i);
					assert.equal("0", indicatorEl.getAttribute("showIncrementallyCount"));
					done();
				}]
			};

			Wicket.Ajax.ajax(attrs);
			Wicket.Event.fire(window, "event1");
			Wicket.Event.remove(window, "event1");
		});

		test('processAjaxResponse, normal HTTP case.', assert => {
			const done = assert.async();
			assert.expect(2);

			var originalProcessAjaxResponse = Wicket.Ajax.Call.prototype.processAjaxResponse,
				originalRedirect = Wicket.Ajax.redirect;

			Wicket.Ajax.Call.prototype.processAjaxResponse = function(data, textStatus, jqXHR, context) {
				var mockJqXHR = {
					"readyState": 4,
					getResponseHeader: function (headerName) {
						if ('Ajax-Location' === headerName) {
							return 'http://a.b.c';
						}
						return jqXHR.getResponseHeader(headerName);
					}
				};
				originalProcessAjaxResponse.call(Wicket.Ajax.Call.prototype, data, textStatus, mockJqXHR, context);
			};

			Wicket.Ajax.redirect = function(location) {
				Wicket.Ajax.Call.prototype.processAjaxResponse = originalProcessAjaxResponse;
				Wicket.Ajax.redirect = originalRedirect;
				done();
				assert.equal(location, 'http://a.b.c', 'Custom HTTP address is properly handled');
			};


			var attrs = {
				u: 'data/ajax/componentId.xml',
				c: 'componentId'
			};

			execute(attrs, assert, done);
		});

		// This test needs to synthesize a raw HTTP 301 response with a custom
		// 'Ajax-Location' header, which the static file server backing these tests cannot
		// produce. jQuery.mockjax achieves this by patching jQuery.ajax() itself, so it only
		// intercepts requests made through the jQuery-based wicket-ajax.js engine - the plain
		// JavaScript engine uses a real XMLHttpRequest directly and is unaffected by it. Only
		// run this test when jQuery + jQuery.mockjax are actually loaded.
		if (window.jQuery && window.jQuery.mockjax) {
			test('Ajax 301 with Ajax-Location response header.', assert => {
				const done = assert.async();
				assert.expect(2);

				var redirectUrl = 'http://www.example.com/ajax/location';
				var componentUrl = 'data/ajax/componentId.xml';

				jQuery.mockjax({
					url: componentUrl,
					status: 301,
					headers: {
						'Ajax-Location': redirectUrl
					}
				});

				var originalRedirect = Wicket.Ajax.redirect;

				Wicket.Ajax.redirect = function(location) {
					Wicket.Ajax.redirect = originalRedirect;
					done();
					assert.equal(location, redirectUrl, 'Ajax redirect in 301 response is properly handled');
				};

				var attrs = {
					u: componentUrl,
					c: 'componentId'
				};

				execute(attrs, assert, done);
			});
		}

		test('processAjaxResponse, chrome-extensions case.', assert => {
			const done = assert.async();
			assert.expect(2);

			var originalProcessAjaxResponse = Wicket.Ajax.Call.prototype.processAjaxResponse,
				originalRedirect = Wicket.Ajax.redirect;

			Wicket.Ajax.Call.prototype.processAjaxResponse = function(data, textStatus, jqXHR, context) {
				var mockJqXHR = {
					"readyState": 4,
					getResponseHeader: function (headerName) {
						if ('Ajax-Location' === headerName) {
							return 'chrome-extensions://a.b.c';
						}
						return jqXHR.getResponseHeader(headerName);
					}
				};
				originalProcessAjaxResponse.call(Wicket.Ajax.Call.prototype, data, textStatus, mockJqXHR, context);
			};

			Wicket.Ajax.redirect = function(location) {
				Wicket.Ajax.Call.prototype.processAjaxResponse = originalProcessAjaxResponse;
				Wicket.Ajax.redirect = originalRedirect;
				done();
				assert.equal(location, 'chrome-extensions://a.b.c', 'Custom chrome-extensions address is properly handled');
			};

			var attrs = {
				u: 'data/ajax/componentId.xml',
				c: 'componentId'
			};

			execute(attrs, assert, done);
		});

		test('processAjaxResponse, no scheme case.', assert => {
			const done = assert.async();
			assert.expect(2);

			var originalProcessAjaxResponse = Wicket.Ajax.Call.prototype.processAjaxResponse,
				originalRedirect = Wicket.Ajax.redirect;

			Wicket.Ajax.Call.prototype.processAjaxResponse = function(data, textStatus, jqXHR, context) {
				var mockJqXHR = {
					"readyState": 4,
					getResponseHeader: function (headerName) {
						if ('Ajax-Location' === headerName) {
							return 'location-without-scheme';
						}
						return jqXHR.getResponseHeader(headerName);
					}
				};
				originalProcessAjaxResponse.call(Wicket.Ajax.Call.prototype, data, textStatus, mockJqXHR, context);
			};

			Wicket.Ajax.redirect = function(location) {
				Wicket.Ajax.Call.prototype.processAjaxResponse = originalProcessAjaxResponse;
				Wicket.Ajax.redirect = originalRedirect;
				done();
				assert.ok(location.indexOf('location-without-scheme') > 0, 'Custom address without scheme is properly handled');
			};

			var attrs = {
				u: 'data/ajax/componentId.xml',
				c: 'componentId'
			};

			execute(attrs, assert, done);
		});
		
		test('redirect() refuses a javascript: URL.', assert => {
			/* jshint scripturl: true */
			const done = assert.async();
			const urls = [
				'javascript:window.redirectedToScript=1',
				'JaVaScRiPt:window.redirectedToScript=1',
				' \u0001javascript:window.redirectedToScript=1',
				'java\tscr\nipt:window.redirectedToScript=1',
				'javascript://host/%0awindow.redirectedToScript=1'
			];
			assert.expect(urls.length);

			const next = function() {
				if (urls.length === 0) {
					done();
					return;
				}
				const url = urls.shift();
				delete window.redirectedToScript;
				Wicket.Ajax.redirect(url);
				// a browser runs a javascript: URL in a later task
				setTimeout(function() {
					assert.equal(window.redirectedToScript, undefined, 'No script is run for ' + JSON.stringify(url));
					next();
				}, 50);
			};
			next();
		});

		test('redirect() refuses a javascript: URL when an element hides a property of the document.', assert => {
			/* jshint scripturl: true */
			const done = assert.async();
			assert.expect(2);
			const img = document.createElement('img');
			img.name = 'baseURI';
			document.body.appendChild(img);
			assert.equal(document.baseURI, img, 'The element hides document.baseURI');

			delete window.redirectedToScript;
			Wicket.Ajax.redirect('javascript:window.redirectedToScript=1');
			setTimeout(function() {
				img.remove();
				assert.equal(window.redirectedToScript, undefined, 'No script is run');
				done();
			}, 50);
		});

		test('redirect() still follows other URLs.', assert => {
			const originalHash = window.location.hash;

			Wicket.Ajax.redirect('#javascript:redirected');

			assert.equal(window.location.hash, '#javascript:redirected', 'A relative URL is followed');
			window.location.hash = originalHash;
		});

		var metaByName = function(name) {
			return document.querySelectorAll('head meta[name="' + name + '"]');
		};

		test('processMeta() create meta tag', assert => {
			const done = assert.async();
			assert.expect(3);

			document.querySelectorAll('meta').forEach(function(el) { el.remove(); });
			assert.equal(metaByName("m1").length, 0, "There must be no meta tag before the contribution.");

			var attrs = {
				u: 'data/ajax/metaId.xml',
				sh: [
					function() {
						done();
						assert.equal(metaByName("m1").length, 1, "There must be one meta tag after the contribution.");
						assert.equal(metaByName("m1")[0].getAttribute("content"), "c1", "The meta tag must have the content as requested.");
					}
				]
			};
			execute(attrs, assert, done);
		});

		test('processMeta() change meta tag', assert => {
			const done = assert.async();
			assert.expect(3);

			document.querySelectorAll('meta').forEach(function(el) { el.remove(); });
			document.head.appendChild(parseHtml('<meta name="m1" content="c1_old" />'));
			assert.equal(metaByName("m1").length, 1, "There must be one old meta tag before the contribution.");

			var attrs = {
				u: 'data/ajax/metaId.xml',
				sh: [
					function() {
						done();
						assert.equal(metaByName("m1").length, 1, "There must be one meta tag after the contribution.");
						assert.equal(metaByName("m1")[0].getAttribute("content"), "c1", "The meta tag must have the content as requested.");
					}
				]
			};
			execute(attrs, assert, done);
		});

		test('processMeta() add meta tag', assert => {
			const done = assert.async();
			assert.expect(5);

			document.querySelectorAll('meta').forEach(function(el) { el.remove(); });
			document.head.appendChild(parseHtml('<meta name="m2" content="c2" />'));
			assert.equal(metaByName("m2").length, 1, "There must be one old meta tag before the contribution.");

			var attrs = {
				u: 'data/ajax/metaId.xml',
				sh: [
					function() {
						done();
						assert.equal(metaByName("m2").length, 1, "There must be one old meta tag after the contribution.");
						assert.equal(metaByName("m2")[0].getAttribute("content"), "c2", "The old meta tag must still have the old content.");
						assert.equal(metaByName("m1").length, 1, "There must be one new meta tag after the contribution.");
						assert.equal(metaByName("m1")[0].getAttribute("content"), "c1", "The meta tag must have the content as requested.");
					}
				]
			};
			execute(attrs, assert, done);
		});
		
		test('no ajax send on component placeholder', assert => {
			const done = assert.async();
			assert.expect(1);

			var attrs = {
				u: 'data/ajax/componentPlaceholderId.xml',
				c: 'componentPlaceholderId',
				bsh: [
					function() {
						assert.ok(false, 'should not be sent');
					}
				],
				dh: [
					function() {
						done();
						assert.ok('Done handler should be called');
					}
				]
			};
			execute(attrs, assert, done);
		});
	}
});
