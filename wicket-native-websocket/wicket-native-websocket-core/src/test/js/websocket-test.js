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

/*global QUnit: true, DOMException: true */

;(function (undefined) {
	"use strict";

	Wicket.Event.add(window, 'domready', function() {
		const { module, test } = QUnit;

		const topics = Wicket.Event.Topic.WebSocket;

		// stands in for the browser's WebSocket, and behaves like it in each state
		function FakeWebSocket(url) {
			FakeWebSocket.instances.push(this);
			this.url = url;
			this.readyState = FakeWebSocket.CONNECTING;
			this.sent = [];
			this.discarded = [];
			this.closedWith = null;
		}
		FakeWebSocket.CONNECTING = 0;
		FakeWebSocket.OPEN = 1;
		FakeWebSocket.CLOSING = 2;
		FakeWebSocket.CLOSED = 3;
		FakeWebSocket.prototype.send = function (data) {
			if (this.readyState === FakeWebSocket.CONNECTING) {
				throw new DOMException("Still in CONNECTING state.", 'InvalidStateError');
			} else if (this.readyState === FakeWebSocket.OPEN) {
				this.sent.push(data);
			} else {
				this.discarded.push(data);
			}
		};
		FakeWebSocket.prototype.close = function (code, reason) {
			if (this.readyState < FakeWebSocket.CLOSING) {
				this.readyState = FakeWebSocket.CLOSING;
				this.closedWith = [code, reason];
			}
		};
		FakeWebSocket.prototype.opened = function () {
			this.readyState = FakeWebSocket.OPEN;
			this.onopen({ type: 'open' });
		};
		FakeWebSocket.prototype.closedBy = function (code, reason) {
			this.readyState = FakeWebSocket.CLOSED;
			this.onclose({ type: 'close', code: code, reason: reason, wasClean: true });
		};
		FakeWebSocket.prototype.failed = function () {
			this.readyState = FakeWebSocket.CLOSED;
			this.onerror({ type: 'error' });
			this.onclose({ type: 'close', code: 1006, reason: '', wasClean: false });
		};

		let originalWebSocket, originalInfo, originalError, infos, errors, subscriptions;

		function last() {
			return FakeWebSocket.instances[FakeWebSocket.instances.length - 1];
		}

		function subscribe(topic, subscriber) {
			subscriptions.push({ topic: topic, subscriber: subscriber });
			Wicket.Event.subscribe(topic, subscriber);
		}

		Object.assign(Wicket.WebSocket, { pageId: 1, context: '', resourceName: '', connectionToken: '',
			baseUrl: 'websocket', contextPath: '', appName: 'test', port: false, securePort: false,
			filterPrefix: '', sessionId: '' });

		module('Wicket.WebSocket', {
			beforeEach: function () {
				originalWebSocket = window.WebSocket;
				window.WebSocket = FakeWebSocket;
				FakeWebSocket.instances = [];
				originalInfo = Wicket.Log.info;
				originalError = Wicket.Log.error;
				infos = [];
				errors = [];
				Wicket.Log.info = message => infos.push(message);
				Wicket.Log.error = message => errors.push(message);
				subscriptions = [];
				delete Wicket.WebSocket.INSTANCE;
			},
			afterEach: function () {
				subscriptions.forEach(s => Wicket.Event.unsubscribe(s.topic, s.subscriber));
				delete Wicket.WebSocket.INSTANCE;
				Wicket.Log.info = originalInfo;
				Wicket.Log.error = originalError;
				window.WebSocket = originalWebSocket;
			}
		});

		test('the connection passes the nonce of the document on', assert => {
			new Wicket.WebSocket();

			assert.equal(new URL(last().url).searchParams.get('wicket-nonce'), 'document+Nonce');
		});

		test('send waits until the connection is open', assert => {
			const connection = new Wicket.WebSocket();

			connection.send('early');

			assert.deepEqual(last().sent, [], "a message was sent before the connection was open");
			assert.deepEqual(errors, ['[WebSocket.send] No open WebSocket connection! Cannot send text message: early']);

			last().opened();
			connection.send('later');

			assert.deepEqual(last().sent, ['later']);
		});

		test('send refuses a connection that is closing', assert => {
			const connection = new Wicket.WebSocket();
			last().opened();
			connection.close();

			connection.send('late');

			assert.deepEqual(last().discarded, [], "the message was handed to a closing connection");
			assert.deepEqual(infos.filter(message => message.indexOf('Sending') > -1), [],
				"a message the browser discards was logged as sent");
			assert.deepEqual(errors, ['[WebSocket.send] No open WebSocket connection! Cannot send text message: late']);
		});

		test('send sends an empty text', assert => {
			const connection = new Wicket.WebSocket();
			last().opened();

			connection.send('');

			assert.deepEqual(last().sent, ['']);
			assert.deepEqual(errors, []);
		});

		test('send refuses no text at all', assert => {
			const connection = new Wicket.WebSocket();
			last().opened();

			connection.send(null);
			connection.send(undefined);

			assert.deepEqual(last().sent, []);
			assert.deepEqual(errors, ['[WebSocket.send] Cannot send a null or undefined text message!',
				'[WebSocket.send] Cannot send a null or undefined text message!']);
		});

		test('close passes the code and the reason on', assert => {
			const connection = new Wicket.WebSocket();
			last().opened();

			connection.close(4001, 'bye');

			assert.deepEqual(last().closedWith, [4001, 'bye']);
		});

		test('the default connection is closed with the code and the reason', assert => {
			Wicket.WebSocket.createDefaultConnection();
			last().opened();

			Wicket.WebSocket.close(4002, 'done');

			assert.deepEqual(last().closedWith, [4002, 'done']);
			assert.notOk('INSTANCE' in Wicket.WebSocket, "the closed connection is still the default one");
		});

		test('close as an event listener does not pass the event on', assert => {
			Wicket.WebSocket.createDefaultConnection();
			last().opened();
			const button = document.createElement('button');
			button.addEventListener('click', Wicket.WebSocket.close);

			button.click();

			assert.deepEqual(last().closedWith, [undefined, undefined]);
		});

		test('a default connection closed by the server can be replaced on /websocket/closed', assert => {
			Wicket.WebSocket.createDefaultConnection();
			const closed = last();
			closed.opened();
			const codes = [];
			subscribe(topics.Closed, function (jqEvent, event) {
				codes.push(event.code);
				Wicket.WebSocket.createDefaultConnection();
			});

			closed.closedBy(1001, 'going away');

			assert.deepEqual(codes, [1001]);
			assert.equal(FakeWebSocket.instances.length, 2, "no new connection was opened");
			last().opened();
			Wicket.WebSocket.send('again');
			assert.deepEqual(last().sent, ['again']);
		});

		test('a failed default connection can be replaced on /websocket/closed', assert => {
			Wicket.WebSocket.createDefaultConnection();
			const failed = last();
			const published = [];
			subscribe(topics.Error, function () {
				published.push('error');
			});
			subscribe(topics.Closed, function () {
				published.push('closed');
				Wicket.WebSocket.createDefaultConnection();
			});

			failed.failed();

			assert.deepEqual(published, ['error', 'closed']);
			assert.equal(FakeWebSocket.instances.length, 2, "no new connection was opened");
		});

		test('a connection that finishes closing late leaves the newer default connection alone', assert => {
			Wicket.WebSocket.createDefaultConnection();
			const older = last();
			older.opened();
			Wicket.WebSocket.close();
			Wicket.WebSocket.createDefaultConnection();
			const newer = Wicket.WebSocket.INSTANCE;

			older.closedBy(1005, '');

			assert.strictEqual(Wicket.WebSocket.INSTANCE, newer);
		});
	});
})();
