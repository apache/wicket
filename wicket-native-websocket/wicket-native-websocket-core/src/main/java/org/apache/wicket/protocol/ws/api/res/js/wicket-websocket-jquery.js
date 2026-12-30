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

/*jshint evil: true, nomen: false, onevar: false, regexp: false, strict: true, boss: true, undef: true, maxlen: 160, curly: true, eqeqeq: true */
/*global document: false, DOMParser: true, window: false, Wicket: true */

;(function (undefined) {

	'use strict';

	if (typeof(Wicket) === 'undefined' || typeof(Wicket.Ajax) === 'undefined') {
		throw 'Wicket.WebSocket needs wicket-ajax.js as prerequisite.';
	}

	Object.assign(Wicket.Event.Topic, {
		WebSocket: {
			Opened:       '/websocket/open',
			Message:      '/websocket/message',
			Closed:       '/websocket/closed',
			Error:        '/websocket/error',
			NotSupported: '/websocket/notsupported'
		}
	});

	// only known while this script runs, empty when the page has no nonces
	const documentNonce = document.currentScript ? document.currentScript.nonce : '';

	Wicket.WebSocket = Wicket.Class.create();

	Wicket.WebSocket.MESSAGE_CHANNEL = 'websocketMessage|s';

	Wicket.WebSocket.prototype = {

		ws: null,

		initialize: function () {
			const topics = Wicket.Event.Topic.WebSocket;

			if (('WebSocket' in window)) {

				const self = this;
				let url,
					_port;
				const WWS = Wicket.WebSocket,
					port = WWS.port || document.location.port,
					securePort = WWS.securePort || document.location.port;

				const protocol = document.location.protocol
					.replace('https:', 'wss:')
					.replace('http:', 'ws:');

				if ('wss:' === protocol) {
					_port = securePort ? ':' + securePort : '';
				} else {
					_port = port ? ':' + port : '';
				}
				url = protocol + '//' + document.location.hostname + _port + WWS.contextPath + WWS.filterPrefix + '/wicket/websocket';

				if (WWS.sessionId !== '') {
					url += ';jsessionid=' + encodeURIComponent(WWS.sessionId);
				}

				if (WWS.pageId !== false) {
					url += '?pageId=' + encodeURIComponent(WWS.pageId);
				} else if (WWS.resourceName) {
					url += '?resourceName=' + encodeURIComponent(WWS.resourceName);
					if (WWS.connectionToken) {
						url += '&connectionToken=' + encodeURIComponent(WWS.connectionToken);
					}
				}

				if (WWS.context) {
					url += '&context=' + encodeURIComponent(WWS.context);
				}

				url += '&wicket-ajax-baseurl=' + encodeURIComponent(WWS.baseUrl);
				url += '&wicket-app-name=' + encodeURIComponent(WWS.appName);
				if (documentNonce) {
					url += '&wicket-nonce=' + encodeURIComponent(documentNonce);
				}

				self.ws = new WebSocket(url);

				self.ws.onopen = function (evt) {
					Wicket.Event.publish(topics.Opened, evt);
				};

				self.ws.onmessage = function (event) {

					const message = event.data;
					if (typeof(message) === 'string' && message.indexOf('<ajax-response>') > -1) {
						Wicket.channelManager.schedule(Wicket.WebSocket.MESSAGE_CHANNEL, Wicket.bind(function () {
							const context = {
								attrs: {},
								steps: []
							};
							const xmlDocument = Wicket.Xml.parse(message);
							this.loadedCallback(xmlDocument, context);
							context.steps.push(function () {
								Wicket.channelManager.done(Wicket.WebSocket.MESSAGE_CHANNEL);
								return Wicket.ChannelManager.FunctionsExecuter.DONE;
							});
							const executer = new Wicket.ChannelManager.FunctionsExecuter(context.steps);
							executer.start();
						}, new Wicket.Ajax.Call()));
					} else {
						Wicket.Event.publish(topics.Message, message);
					}
				};

				self.ws.onclose = function (evt) {
					if (self.ws) {
						self.ws.close();
						self.ws = null;
					}
					if (Wicket.WebSocket.INSTANCE === self) {
						delete Wicket.WebSocket.INSTANCE;
					}
					Wicket.Event.publish(topics.Closed, evt);
				};

				self.ws.onerror = function (evt) {
					if (self.ws) {
						self.ws.close();
						self.ws = null;
					}
					Wicket.Event.publish(topics.Error, evt);
				};
			} else {
				const errMessage = '[WebSocket.initialize] WebSocket is not supported in your browser!';
				Wicket.Log.error(errMessage);
				Wicket.Event.publish(topics.NotSupported, errMessage);
			}
		},

		send: function (text) {
			if (text === undefined || text === null) {
				Wicket.Log.error('[WebSocket.send] Cannot send a null or undefined text message!');
			} else if (this.ws && this.ws.readyState === WebSocket.OPEN) {
				Wicket.Log.info('[WebSocket.send] Sending: ' + text);
				this.ws.send(text);
			} else {
				Wicket.Log.error('[WebSocket.send] No open WebSocket connection! Cannot send text message: ' + text);
			}
		},

		close: function (code, reason) {
			if (this.ws) {
				// used as an event listener, the first argument is the event
				if (typeof(code) === 'number') {
					this.ws.close(code, reason);
				} else {
					this.ws.close();
				}
				Wicket.Log.info('[WebSocket.close] Connection closed.');
			} else {
				Wicket.Log.info('[WebSocket.close] Connection already closed.');
			}
		}
	};

	Wicket.WebSocket.createDefaultConnection = function () {
		if (!Wicket.WebSocket.INSTANCE) {
			Wicket.WebSocket.INSTANCE = new Wicket.WebSocket();
		}
	};

	Wicket.WebSocket.send = function (text) {
		if (Wicket.WebSocket.INSTANCE) {
			Wicket.WebSocket.INSTANCE.send(text);
		} else {
			Wicket.Log.error('[WebSocket.send] No default connection available!');
		}
	};

	Wicket.WebSocket.close = function (code, reason) {
		if (Wicket.WebSocket.INSTANCE) {
			Wicket.WebSocket.INSTANCE.close(code, reason);
			delete Wicket.WebSocket.INSTANCE;
		} else {
			Wicket.Log.info('[WebSocket.close] No default connection to close.');
		}
	};

})();
