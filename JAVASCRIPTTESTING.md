<!--
   Licensed to the Apache Software Foundation (ASF) under one or more
   contributor license agreements.  See the NOTICE file distributed with
   this work for additional information regarding copyright ownership.
   The ASF licenses this file to You under the Apache License, Version 2.0
   (the "License"); you may not use this file except in compliance with
   the License.  You may obtain a copy of the License at

        http://www.apache.org/licenses/LICENSE-2.0

   Unless required by applicable law or agreed to in writing, software
   distributed under the License is distributed on an "AS IS" BASIS,
   WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
   See the License for the specific language governing permissions and
   limitations under the License.
-->
# JavaScript testing

Wicket's client-side Ajax/event support (`Wicket.Ajax`, `Wicket.Event`, `Wicket.DOM`,
`Wicket.Form`, `Wicket.Head`, `Wicket.Focus`, ...) has two implementations:

- `wicket-core/src/main/java/org/apache/wicket/ajax/res/js/wicket-ajax-jquery.js` - the
  default, jQuery-based engine.
- `wicket-core/src/main/java/org/apache/wicket/ajax/res/js/wicket-ajax.js` - a jQuery-free,
  plain-JavaScript engine exposing the exact same public API
  (`getJavaScriptLibrarySettings().setWicketAjaxReference(WicketAjaxVanillaResourceReference.get())`).

Both are exercised by the same shared QUnit test suite under `wicket-core/src/test/js/`, run
via the `testing/wicket-js-tests` module (Grunt + Puppeteer/headless Chrome).

## Running via Maven (recommended)

The JS tests are behind the `js-test` Maven profile, which is **not active by default** -
pass `-Pjs-test` explicitly:

```bash
cd /path/to/wicket

# just this module
mvn -pl testing/wicket-js-tests -Pjs-test test

# as part of a full build
mvn -Pjs-test test
```

This uses `frontend-maven-plugin` (configured in
`testing/wicket-js-tests/pom.xml`) to:

1. Download a local Node.js v24.15.0 / npm 11.12.1 into the module (separate from any
   system Node/npm) - `install-node-and-npm` goal.
2. `npm install` - pulls in Grunt, `grunt-contrib-qunit`, `grunt-contrib-jshint`,
   `grunt-contrib-connect`, Puppeteer, etc.
3. `grunt` - runs the default Gruntfile task: `jshint` → `connect` → `qunit`.

Repeat runs are fast since Node/npm and `node_modules` are cached under
`testing/wicket-js-tests/node/` and `node_modules/`.

## Running directly with Grunt (faster iteration)

Once `npm install` has run at least once (either via the Maven profile above, or manually
with `./node/npm install` from `testing/wicket-js-tests`), you can invoke Grunt directly
without going through Maven:

```bash
cd testing/wicket-js-tests

# everything: jshint + connect + qunit (both engines)
./node/node node_modules/.bin/grunt --verbose

# lint only, no browser needed
./node/node node_modules/.bin/grunt jshint

# start the test webserver and run one engine at a time
./node/node node_modules/.bin/grunt connect qunit:all       # jQuery engine (wicket-ajax-jquery.js)
./node/node node_modules/.bin/grunt connect qunit:vanilla   # plain-JS engine (wicket-ajax.js)
```

`qunit:all` and `qunit:vanilla` launch headless Chrome via Puppeteer and serve the tests
from `grunt-contrib-connect` on `http://localhost:38887` - nothing else needs to be running
first. `all.html` also accepts other jQuery versions via a query string
(`all.html?3.7.1`, `all.html?4.0.0`, `all.html?vanilla`) if you want to check a specific
engine/jQuery version combination by hand in a real browser.

## Prerequisites

- Puppeteer downloads its own headless Chrome on first `npm install`, but that Chrome binary
  still dynamically links against your system's Chrome/Chromium shared libraries (`libatk`,
  `libatk-bridge2.0`, `libcups`, `libasound`, `libgbm`, `libpango`, `libxcomposite`,
  `libxdamage`, `libxfixes`, `libxrandr`, `libatspi`, `libgtk-3`, `libnss3`, `libnspr4`,
  `libxkbcommon`, ...). The simplest way to get all of these on Debian/Ubuntu is to install
  a real Chrome (dependency resolution pulls in the rest):

  ```bash
  sudo apt-get update
  sudo apt-get install -y google-chrome-stable
  ```

  or install the individual `lib*` packages listed above if you'd rather not install Chrome
  itself.

## What gets tested

- `wicket-core/src/test/js/{ajax,channels,dom,event,form,head,timer}.js` - the shared QUnit
  suite (`jshint:testsJs` / `qunit:all` / `qunit:vanilla` targets in
  `testing/wicket-js-tests/Gruntfile.js`), covering both Ajax engines plus `Wicket.DOM`,
  `Wicket.Event`, `Wicket.Form`, `Wicket.Head`, and the channel manager.
- `wicket-extensions/src/test/js/*-test.js` - QUnit tests for `wicket-extensions`' own scripts
  (`Wicket.AutoComplete`, `Wicket.Palette`, `Wicket.WUPB`, `Wicket.AjaxDownload`,
  `Wicket.ModalDialog`, `Wicket.trapFocus`, `Wicket.Veil`), each with its own page next to it
  (`autocomplete.html`, `palette.html`, `progressbar.html`, `ajax-download.html`,
  `modal-dialog.html`, `trap-focus.html`, `veil.html`), served on `http://localhost:38888` and
  run against both engines.
- `wicket-native-websocket/wicket-native-websocket-core/src/test/js/websocket-test.js` - QUnit
  tests for `Wicket.WebSocket` against a stand-in for the browser's WebSocket, with their page
  `websocket.html`, served and run the same way.
- `jshint:core` / `jshint:extensions` / `jshint:nativeWebSocket` - lint-only coverage
  (ES6+, no test runtime) for the rest of the framework's JS: the filter form of
  `wicket-extensions` and the dev debug bar.
- `jshint:gymTestsJs` - the `wicket-examples` JS tests.

## Browser tests with Selenium

The QUnit tests exercise the scripts in isolation, with the Ajax topics published by hand.
Behaviour that only shows in a real page - a veil that swallows clicks, timings measured
against real requests - is tested with Selenium in `wicket-examples`, against the examples
webapp started in Jetty by `JettyTestCaseDecorator`. `VeilPageSeleniumTest` drives
`ajax/veil` in headless Chrome, once per Ajax engine.

They need Chrome, so they do not run by default. Enable them with a system property:

```bash
mvn install -DskipTests -Pfast
mvn verify -pl wicket-examples -Dwicket.selenium=true -Dtest=VeilPageSeleniumTest
```

Selenium Manager, which ships with Selenium, finds a matching ChromeDriver, and downloads
Chrome for Testing too when no Chrome is installed, so the first run needs network access.

`SubmitEventSeleniumTest` checks the forms that fire a `submit` event from a script, which
Firefox and Chrome handle differently, so it is worth running in both. It takes the browser,
and optionally a Selenium grid to run it on, from system properties - for example against the
`selenium/standalone-firefox` Docker image:

```bash
docker run -d --rm -p 4444:4444 --add-host host.docker.internal:host-gateway \
	--shm-size 2g selenium/standalone-firefox
mvn verify -pl wicket-examples -Dwicket.selenium=true -Dtest=SubmitEventSeleniumTest \
	-Dwicket.selenium.browser=firefox -Dwicket.selenium.remote=http://localhost:4444 \
	-Dwicket.selenium.host=host.docker.internal
```

## Browser tests of WebSockets, resource isolation and the Content Security Policy

`testing/wicket-browser-tests` holds tests only, and is not released. They drive Chrome and
Firefox against small applications of their own, in a Jetty that runs in the tests' JVM, to
check what `WicketTester` cannot see: the requests a browser actually sends, and the scripts it
runs. They cover WebSocket handshakes and resource isolation - a page's own connection, connections
and listener calls from another origin, sandboxed frames, and a destination resumed after signing
in - and the scripts of Ajax and WebSocket updates under the default Content Security Policy.

Like the Selenium tests of the examples, they only run with `-Dwicket.selenium=true`:

```bash
mvn install -DskipTests -Pfast
mvn verify -pl testing/wicket-browser-tests -Dwicket.selenium=true
```

Every test runs in each browser and, where it matters, over each protocol and with each Ajax
engine. The Jetty has a connector per protocol: plain HTTP/1.1, HTTP/1.1 over TLS, and HTTP/2
over TLS with HTTP/1.1 offered through ALPN. TLS is needed because browsers send Fetch Metadata
only to trustworthy origins, and HTTP/2 only over TLS. The certificate is self-signed and
generated with `keytool` on each run; the browsers are told to accept it. A test asserts which
protocol a request arrived over, so a browser that falls back to HTTP/1.1 fails the test rather
than passing without testing HTTP/2.

The browsers resolve `wicket.test` (the application), `other.wicket.test` (another origin on the
same site) and `attacker.test` (another site) to the Jetty, so no change to `/etc/hosts` is
needed. The same system properties as for the examples apply:

- `-Dwicket.selenium.browsers=chrome` (or `firefox`) runs a single browser; both run by default.
- `-Dwicket.selenium.remote=http://localhost:4444` runs them on a Selenium grid, with
  `-Dwicket.selenium.host` the address under which the grid reaches the Jetty. Firefox needs an
  IP address there.

Selenium Manager cannot drive the Firefox snap of Ubuntu (`binary is not a Firefox executable`).
Point Selenium at the geckodriver that comes with the snap instead:

```bash
mvn verify -pl testing/wicket-browser-tests -Dwicket.selenium=true \
	-Dwebdriver.gecko.driver=/snap/bin/geckodriver
```

The `browser-tests` job of the GitHub workflow runs them with the Chrome and Firefox of the
runner.
