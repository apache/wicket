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
 * The reference guide's page behaviour: the table of contents follows the section being read,
 * opens that chapter's sections and lets the reader expand or collapse any chapter, every
 * listing gets a bar with its language and a copy button, and the places where markup binds to
 * Java are marked in the code.
 */
(function () {
	'use strict';

	var LANGUAGES = { java: 'Java', html: 'HTML', xml: 'XML', javascript: 'JavaScript', js: 'JavaScript',
		bash: 'Shell', shell: 'Shell', properties: 'Properties', css: 'CSS', json: 'JSON' };

	function addLandmarks() {
		var content = document.getElementById('content');
		if (content) {
			content.setAttribute('role', 'main');
		}
		var toc = document.getElementById('toc');
		if (toc) {
			toc.setAttribute('role', 'navigation');
			toc.setAttribute('aria-label', 'Table of contents');
		}
	}

	function addCodeBars() {
		var status = document.createElement('div');
		status.className = 'visually-hidden';
		status.setAttribute('role', 'status');
		document.body.appendChild(status);

		document.querySelectorAll('.listingblock > .content > pre').forEach(function (pre) {
			var code = pre.querySelector('code');
			var lang = code && code.getAttribute('data-lang');
			var language = lang ? (LANGUAGES[lang] || lang) : '';
			var bar = document.createElement('div');
			bar.className = 'code-bar';

			var label = document.createElement('span');
			label.className = 'code-lang';
			label.textContent = language;
			bar.appendChild(label);

			if (navigator.clipboard) {
				var button = document.createElement('button');
				button.type = 'button';
				button.className = 'code-copy';
				button.setAttribute('aria-label', language ? 'Copy ' + language + ' code' : 'Copy code');
				button.textContent = 'Copy';
				button.addEventListener('click', function () {
					navigator.clipboard.writeText(pre.textContent).then(function () {
						button.textContent = 'Copied';
						status.textContent = 'Copied';
						setTimeout(function () {
							button.textContent = 'Copy';
							status.textContent = '';
						}, 2000);
					});
				});
				bar.appendChild(button);
			}
			pre.parentNode.insertBefore(bar, pre);
			pre.closest('.listingblock').classList.add('has-bar');
		});
	}

	function markWicketMarkup() {
		document.querySelectorAll('pre.rouge code[data-lang="html"], pre.rouge code[data-lang="xml"]')
			.forEach(function (code) {
				code.querySelectorAll('.na').forEach(function (attribute) {
					if (attribute.textContent.indexOf('wicket:') === 0) {
						attribute.classList.add('wicket-id');
					}
				});
				code.querySelectorAll('.nt').forEach(function (tag) {
					if (tag.textContent.indexOf('wicket:') >= 0) {
						tag.classList.add('wicket-tag');
					}
				});
			});
	}

	function syncDisclosureButtons(toc) {
		toc.querySelectorAll('.toc-toggle').forEach(function (button) {
			var expanded = String(button.nextElementSibling.getClientRects().length > 0);
			if (button.getAttribute('aria-expanded') !== expanded) {
				button.setAttribute('aria-expanded', expanded);
			}
		});
	}

	function addDisclosureButtons(toc) {
		toc.querySelectorAll('li > ul').forEach(function (list, index) {
			var chapter = list.parentElement;
			list.id = 'toc-sections-' + (index + 1);
			var button = document.createElement('button');
			button.type = 'button';
			button.className = 'toc-toggle';
			button.setAttribute('aria-label',
				'Sections for ' + chapter.querySelector('a').textContent.replace(/^[\d.]+/, '$& '));
			button.setAttribute('aria-controls', list.id);
			button.addEventListener('click', function () {
				var close = button.getAttribute('aria-expanded') === 'true';
				chapter.classList.toggle('is-manually-open', !close);
				chapter.classList.toggle('is-manually-closed', close);
				if (close) {
					chapter.classList.remove('has-focus');
				}
				syncDisclosureButtons(toc);
			});
			chapter.insertBefore(button, list);
		});

		toc.addEventListener('focusin', function (event) {
			// Focus on the button itself must not open the chapter, or its click would close it again.
			if (event.target.matches('a')) {
				event.target.closest('#toc > ul > li').classList.add('has-focus');
				syncDisclosureButtons(toc);
			}
		});
		toc.addEventListener('focusout', function (event) {
			var chapter = event.target.closest('#toc > ul > li');
			if (chapter && !chapter.contains(event.relatedTarget)) {
				chapter.classList.remove('has-focus');
				syncDisclosureButtons(toc);
			}
		});
	}

	function followSections() {
		var toc = document.getElementById('toc');
		if (!toc) {
			return;
		}
		var links = Array.prototype.slice.call(toc.querySelectorAll('a[href^="#"]'));
		var entries = links.map(function (link) {
			var match = /^(\d+(?:\.\d+)*\.)\s+(.*)$/.exec(link.textContent);
			if (match) {
				link.innerHTML = '';
				var number = document.createElement('span');
				number.className = 'toc-num';
				number.textContent = match[1];
				link.appendChild(number);
				link.appendChild(document.createTextNode(match[2]));
			}
			var id = decodeURIComponent(link.getAttribute('href').substring(1));
			return { link: link, heading: document.getElementById(id) };
		}).filter(function (entry) {
			return entry.heading;
		});
		if (!entries.length) {
			return;
		}
		document.documentElement.classList.add('js-toc');
		addDisclosureButtons(toc);

		var current = null;
		function update() {
			var offset = parseFloat(getComputedStyle(document.documentElement).scrollPaddingTop) || 0;
			var line = offset + window.innerHeight / 4;
			var found = entries[0];
			for (var i = 0; i < entries.length; i++) {
				if (entries[i].heading.getBoundingClientRect().top > line) {
					break;
				}
				found = entries[i];
			}
			if (found === current) {
				return;
			}
			if (current) {
				current.link.classList.remove('is-current');
				current.link.removeAttribute('aria-current');
			}
			if (!found.link.closest('#toc > ul > li').classList.contains('is-open')) {
				toc.querySelectorAll('li.is-manually-closed').forEach(function (li) {
					li.classList.remove('is-manually-closed');
				});
			}
			toc.querySelectorAll('li.is-open').forEach(function (li) {
				li.classList.remove('is-open');
			});
			current = found;
			current.link.classList.add('is-current');
			current.link.setAttribute('aria-current', 'location');
			for (var li = current.link.parentElement; li && li !== toc; li = li.parentElement) {
				if (li.tagName === 'LI') {
					li.classList.add('is-open');
				}
			}
			syncDisclosureButtons(toc);
			if (toc.scrollHeight > toc.clientHeight) {
				var link = current.link;
				while (!link.getClientRects().length) {
					link = link.closest('ul').parentElement.querySelector('a');
				}
				var linkBox = link.getBoundingClientRect();
				var tocBox = toc.getBoundingClientRect();
				if (linkBox.top < tocBox.top + 40 || linkBox.bottom > tocBox.bottom - 40) {
					toc.scrollTop += linkBox.top - tocBox.top - tocBox.height / 3;
				}
			}
		}

		var pending = false;
		window.addEventListener('scroll', function () {
			if (!pending) {
				pending = true;
				requestAnimationFrame(function () {
					pending = false;
					update();
				});
			}
		}, { passive: true });
		window.addEventListener('hashchange', update);
		update();
	}

	addLandmarks();
	addCodeBars();
	markWicketMarkup();
	followSections();
})();
