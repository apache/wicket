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
 * Grunt.js is a task runner for JavaScript development.
 * Grunt and its plugins are installed and managed via npm, the Node.js package manager.
 * http://gruntjs.com/
 *
 * To use it:
 * 1) install node.js - http://nodejs.org/#download. This will install 'npm' (Node Package Manager) too.
 * 3) run: npm install (This will use package.json and install grunt and all dependencies)
 * 4.1) grunt jshint - checks all JavaScript files with JSHint
 * 4.2) grunt jshint:core - checks only the files in wicket-core
 * 4.3) grunt - starts the registered tasks: starting a web server and running all tests (Ajax, non-Ajax and AMD)
 */

 /*global module: true */

module.exports = function(grunt) {
	"use strict";

	var
		coreJs = [
			'../../wicket-core/src/main/java/org/apache/wicket/ajax/res/js/wicket-ajax-jquery-debug.js',
			'../../wicket-core/src/main/java/org/apache/wicket/ajax/res/js/wicket-ajax-jquery.js',
			'../../wicket-core/src/main/java/org/apache/wicket/ajax/res/js/wicket-ajax.js',
			"../../wicket-core/src/main/java/org/apache/wicket/markup/html/form/CheckSelector.js",
			"../../wicket-core/src/main/java/org/apache/wicket/markup/html/form/upload/MultiFileUploadField.js",
			"../../wicket-core/src/main/java/org/apache/wicket/markup/html/form/upload/resource/FileUploadToResourceField.js",
			"../../wicket-core/src/main/java/org/apache/wicket/ajax/form/AjaxFormChoiceComponentUpdatingBehavior.js",
			"../../wicket-core/src/main/java/org/apache/wicket/markup/html/pages/wicket-browser-info.js"
		],
		extensionsJs = [
			"../../wicket-extensions/src/main/java/org/apache/wicket/extensions/ajax/markup/html/form/upload/progressbar.js",
			"../../wicket-extensions/src/main/java/org/apache/wicket/extensions/ajax/wicket-ajaxdownload.js",
			"../../wicket-extensions/src/main/java/org/apache/wicket/extensions/markup/html/form/palette/palette.js",
			"../../wicket-extensions/src/main/java/org/apache/wicket/extensions/ajax/markup/html/autocomplete/wicket-autocomplete.js",
			"../../wicket-extensions/src/main/java/org/apache/wicket/extensions/ajax/markup/html/modal/res/modal.js",
			"../../wicket-extensions/src/main/java/org/apache/wicket/extensions/ajax/markup/html/modal/modal-dialog.js",
			"../../wicket-extensions/src/main/java/org/apache/wicket/extensions/markup/html/repeater/data/table/filter/wicket-filterform.js",
			"../../wicket-extensions/src/main/java/org/apache/wicket/extensions/ajax/veil/wicket-veil.js"
		],
		experimentalJs = [
			"../../wicket-experimental/wicket-resumable-upload/src/main/java/org/apache/wicket/upload/resumable/ResumableUploadToResourceField.js"
		],
		nativeWebSocketJs = [
			"../../wicket-native-websocket/wicket-native-websocket-core/src/main/java/org/apache/wicket/protocol/ws/api/res/js/wicket-websocket-jquery.js"
		],
		testsJs = [
			"../../wicket-core/src/test/js/ajax.js",
			"../../wicket-core/src/test/js/head.js",
			"../../wicket-core/src/test/js/form.js",
			"../../wicket-core/src/test/js/dom.js",
			"../../wicket-core/src/test/js/channels.js",
			"../../wicket-core/src/test/js/event.js",
			"../../wicket-core/src/test/js/timer.js",
			"../../wicket-core/src/test/js/trusted-types.js",
			"../../wicket-core/src/test/js/trusted-types-off.js",
			"../../wicket-core/src/test/js/upload-to-resource.js",
			"../../wicket-core/src/test/js/browser-info.js"
		],
		extensionsTestsJs = [
			"../../wicket-extensions/src/test/js/ajax-download-test.js",
			"../../wicket-extensions/src/test/js/autocomplete-test.js",
			"../../wicket-extensions/src/test/js/modal-dialog-test.js",
			"../../wicket-extensions/src/test/js/palette-test.js",
			"../../wicket-extensions/src/test/js/progressbar-test.js",
			"../../wicket-extensions/src/test/js/trapfocus-test.js",
			"../../wicket-extensions/src/test/js/veil-test.js"
		],
		experimentalTestsJs = [
			"../../wicket-experimental/wicket-resumable-upload/src/test/js/resumable-upload-test.js"
		],
		nativeWebSocketTestsJs = [
			"../../wicket-native-websocket/wicket-native-websocket-core/src/test/js/websocket-test.js"
		],
		gymTestsJs = [
			"../../wicket-examples/src/main/webapp/js-test/tests/ajax/form.js",
			"../../wicket-examples/src/main/webapp/js-test/tests/bean-validation/birthdate.js",
			"../../wicket-examples/src/main/webapp/js-test/tests/bean-validation/email.js",
			"../../wicket-examples/src/main/webapp/js-test/tests/bean-validation/name.js",
			"../../wicket-examples/src/main/webapp/js-test/tests/bean-validation/phone.js",
			"../../wicket-examples/src/main/webapp/js-test/tests/cdi/auto-conversation.js",
			"../../wicket-examples/src/main/webapp/js-test/tests/cdi/conversation.js",
			"../../wicket-examples/src/main/webapp/js-test/tests/cdi/injection.js",
			"../../wicket-examples/src/main/webapp/js-test/tests/echo.js",
			"../../wicket-examples/src/main/webapp/js-test/tests/forminput.js",
			"../../wicket-examples/src/main/webapp/js-test/tests/helloworld.js",
			"../../wicket-examples/src/main/webapp/js-test/tests/mailtemplate.js"
		],
		gruntJs = [
			"Gruntfile.js"
		];

	// Project configuration.
	grunt.initConfig({
		pkg: grunt.file.readJSON('package.json'),

		jshint: {
			core: coreJs,
			extensions: extensionsJs,
			experimental: experimentalJs,
			nativeWebSocket: nativeWebSocketJs,
			testsJs: testsJs,
			extensionsTestsJs: extensionsTestsJs,
			experimentalTestsJs: experimentalTestsJs,
			nativeWebSocketTestsJs: nativeWebSocketTestsJs,
			gymTestsJs: gymTestsJs,
			grunt: gruntJs,

			options: {
				"boss": true,
				"browser": true,
				"curly": true,
				"eqnull": true,
				"eqeqeq": true,
				"expr": true,
				"evil": true,
				"jquery": true,
				"latedef": true,
				"noarg": true,
				"onevar": false,
				"smarttabs": true,
				"trailing": true,
				"undef": true,
				"strict": true,
		        "esversion": 6,
				"predef": [
					"Wicket"
				]
			}
		},

		qunit: {
			/*
			 * Runs all tests (w/ ajax) against the default, JQuery-based wicket-ajax.js.
			 * See ajax.js header for details how to setup it.
			 */
			all: {
				options: {
					urls: [
						'http://localhost:38887/test/js/all.html?4.0.0',
						'http://localhost:38888/wicket-extensions/src/test/js/ajax-download.html?4.0.0',
						'http://localhost:38888/wicket-extensions/src/test/js/autocomplete.html?4.0.0',
						'http://localhost:38888/wicket-extensions/src/test/js/modal-dialog.html?4.0.0',
						'http://localhost:38888/wicket-extensions/src/test/js/palette.html?4.0.0',
						'http://localhost:38888/wicket-extensions/src/test/js/progressbar.html?4.0.0',
						'http://localhost:38888/wicket-extensions/src/test/js/trap-focus.html?4.0.0',
						'http://localhost:38888/wicket-extensions/src/test/js/veil.html?4.0.0',
						'http://localhost:38888/wicket-experimental/wicket-resumable-upload/src/test/js/resumable-upload.html?4.0.0',
						'http://localhost:38888/wicket-native-websocket/wicket-native-websocket-core/src/test/js/websocket.html?4.0.0',
						'http://localhost:38888/wicket-core/src/test/js/trusted-types.html?4.0.0',
						'http://localhost:38888/wicket-core/src/test/js/trusted-types-off.html?4.0.0'
					],
					puppeteer: {
						headless: true,
						args: ['--no-sandbox']
					}
				}
			},

			/*
			 * Runs the very same tests again against the JQuery-free wicket-ajax.js,
			 * to make sure both implementations of the Wicket.* client-side API stay in sync.
			 */
			vanilla: {
				options: {
					urls: [
						'http://localhost:38887/test/js/all.html?vanilla',
						'http://localhost:38888/wicket-extensions/src/test/js/ajax-download.html?vanilla',
						'http://localhost:38888/wicket-extensions/src/test/js/autocomplete.html?vanilla',
						'http://localhost:38888/wicket-extensions/src/test/js/modal-dialog.html?vanilla',
						'http://localhost:38888/wicket-extensions/src/test/js/palette.html?vanilla',
						'http://localhost:38888/wicket-extensions/src/test/js/progressbar.html?vanilla',
						'http://localhost:38888/wicket-extensions/src/test/js/trap-focus.html?vanilla',
						'http://localhost:38888/wicket-extensions/src/test/js/veil.html?vanilla',
						'http://localhost:38888/wicket-experimental/wicket-resumable-upload/src/test/js/resumable-upload.html?vanilla',
						'http://localhost:38888/wicket-native-websocket/wicket-native-websocket-core/src/test/js/websocket.html?vanilla',
						'http://localhost:38888/wicket-core/src/test/js/trusted-types.html?vanilla',
						'http://localhost:38888/wicket-core/src/test/js/trusted-types-off.html?vanilla'
					],
					puppeteer: {
						headless: true,
						args: ['--no-sandbox']
					}
				}
			}
		},

		connect: {
			server: {
				options: {
					port: 38887,
					debug: true,
					middleware: function(connect, options, middlewares) {
						middlewares.unshift(function(req, res, next) {
							if (req.url.indexOf('submitNestedForm') > 0) {
								// WICKET-5631
								req.method = 'GET';
							}
							return next();
						});

						return middlewares;
					  },
					base: '../../wicket-core/src'
				}
			},
			// serves wicket-extensions' own JavaScript and its QUnit tests; a separate
			// target because they live outside the wicket-core/src root above
			extensions: {
				options: {
					port: 38888,
					debug: true,
					middleware: function(connect, options, middlewares) {
						middlewares.unshift(function(req, res, next) {
							const path = '/upload-status/';
							if (req.url.indexOf(path) !== 0) {
								return next();
							}
							// the content type, the policy and the body of UploadStatusResource
							res.setHeader('Content-Type', 'text/html; charset=UTF-8');
							res.setHeader('Content-Security-Policy',
								"default-src 'none'; frame-ancestors 'self'; base-uri 'none'; sandbox");
							res.end('<html><body>|' + decodeURIComponent(req.url.substring(path.length)) + '|</body></html>');
						});

						return middlewares;
					},
					base: '../..'
				}
			}
		}
	});

	grunt.loadNpmTasks('grunt-contrib-qunit');
	grunt.loadNpmTasks('grunt-contrib-jshint');

	// This plugin provides the "connect" task - starts a web server for the Ajax tests.
	grunt.loadNpmTasks('grunt-contrib-connect');

	grunt.registerTask('default', ['jshint', 'connect', 'qunit']);
};
