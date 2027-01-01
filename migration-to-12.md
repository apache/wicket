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
# Migration to Wicket 12

This guide lists the changes in Wicket 12.0.0 that break code written for Wicket 11, or deliberately change its intended behaviour, and what you have to do about them. Wicket 12 is in development, and the guide grows with every change that lands on master.

To come from Wicket 10, migrate to Wicket 11 first, with the [migration guide to Wicket 11](https://github.com/apache/wicket/blob/wicket-11.x/migration-to-11.md).

## Pages render `lang` and `dir` on `<html>`

`WebPage` now writes the language and direction of the page on its `<html>` tag, from the page locale: `lang` with the language tag of `getLocale()`, such as `nl-NL`, and `dir="rtl"` for a language written right to left, `dir="ltr"` for every other language. Screen readers need `lang` to pronounce the page (WCAG 2.2 success criterion 3.1.1), and browsers take the base direction only from `dir`, never from `lang`.

What the markup says is kept:

- A `lang` or `xml:lang` on `<html>` in your markup declares the language of the page. Wicket then writes neither `lang` nor `dir`.
- A `dir` in your markup is kept. Put `dir="ltr"` on `<html>` to keep a page left to right in every locale.
- An `<html wicket:id="...">` belongs to its component and is left alone, so a `TransparentWebMarkupContainer` that you bound to `<html>` to set `lang` keeps working. You can remove it.

Because the tag is now written from its attributes, the way component tags are, attribute values get double quotes, a valueless attribute such as `xmlns:wicket` becomes `xmlns:wicket=""`, and an `<html>` tag spread over several lines is written on one line.

If your tests compare rendered pages with expected files, update the `<html>` line of those files. `WicketTestCase` renders with `Locale.US`, which gives `<html lang="en-US" dir="ltr">`.

If your stylesheets don't support a right-to-left layout yet, an application with Arabic, Hebrew or Persian translations now shows those pages mirrored. Put `dir="ltr"` in the markup, or override `onHtmlTag` in your base page:

```java
@Override
protected void onHtmlTag(ComponentTag tag)
{
	super.onHtmlTag(tag);
	tag.remove("dir");
}
```

The same method adds other attributes that belong to the whole document, such as a theme class. To render neither `lang` nor `dir`, override it without calling `super`. The `<html>` tag is not rendered again on an Ajax request, so an attribute that has to change during one, such as a theme switched by an `AjaxLink`, has to be changed in the browser with JavaScript as well.

The pages Wicket ships with English text, `PageExpiredErrorPage`, `AccessDeniedPage`, `InternalErrorPage`, `ExceptionErrorPage` and `BrowserInfoPage`, have `lang="en"` in their markup, so they render `lang="en"` and no `dir` in every locale ([#1924](https://github.com/apache/wicket/issues/1924)). Their doctype is now `<!DOCTYPE html>` instead of HTML 4.01 Transitional. A subclass that renders the markup of one of these pages gets the same; a subclass with markup of its own is not affected. To show them in the language of the user, replace them with pages of your own: `PageExpiredErrorPage`, `AccessDeniedPage` and `InternalErrorPage` in `ApplicationSettings`, `BrowserInfoPage` by overriding `WebSession#newBrowserInfoPage()`.

## Development mode markup ids separate the component id from the sequence

In development mode, `DefaultMarkupIdGenerator` now puts an underscore between the component id and the hexadecimal sequence number ([#1951](https://github.com/apache/wicket/issues/1951), WICKET-7114). A link with the id `link` now gets the markup id `link_1` where it got `link1`. Before, nothing separated the two parts, so two components could get the same id: component `1` with sequence `1a` and component `11` with sequence `a` both got `id11a`. Repeater children have numeric ids, so this happened in list views, and the duplicate id made an Ajax update replace the wrong element.

Deployment mode is unchanged: ids are still `id` followed by the sequence, such as `id1a`.

If your tests compare rendered pages with expected files, or look components up by a generated markup id written into the test, update those ids. A markup id you set yourself with `setMarkupId` is not affected.

## Markup encoding from `<meta charset>`

Wicket now reads the character encoding of a markup file from an HTML5 `<meta charset="...">` tag, or from `<meta http-equiv="Content-Type" content="text/html; charset=...">`, when the file has no XML declaration ([#1953](https://github.com/apache/wicket/issues/1953)). Before, it only looked at `<?xml version="1.0" encoding="..."?>` and otherwise read the file with `MarkupSettings#getDefaultMarkupEncoding()`, or the JVM default when that is not set.

Like a browser, Wicket looks for the meta tag in the first 1024 bytes of the file, outside of comments, and takes the first one that names a charset the JVM supports. An XML declaration still wins over a meta tag, and a file with neither is still read with the default encoding. The meta tag stays in the rendered page.

A markup file whose meta tag names a different encoding than the default is now read in the encoding of its meta tag. If its characters looked right before, the file is most likely not saved in the encoding its meta tag declares: save it in that encoding, or correct the tag.

A markup file with a meta charset no longer counts as having no encoding declared, so `MarkupSettings#setThrowExceptionOnMissingXmlDeclaration(true)` no longer throws for it.

## Markup is parsed the way HTML parses it

The markup parser now reads attributes, `<script>` and `<style>` the way the HTML tokenizer does ([#1864](https://github.com/apache/wicket/issues/1864)). Markup that parsed before can now give different attributes, and that shows in every tag Wicket writes from its parsed attributes: component tags, tags changed by a markup filter, and the `<html>` tag of a page.

Whitespace inside quotes is now part of an attribute value, including Wicket's own attributes. `wicket:id="label "` refers to a component with the id `label `, so a page whose markup has stray spaces in `wicket:id`, `wicket:message` or `wicket:for` fails with "Unable to find component with id" when it renders, and `<wicket:message key="foo ">` looks up the key `foo `. Remove the spaces from the markup. For other attributes the spaces are now rendered: `class=" a "` used to come out as `class="a"`.

The other changes:

- A backslash no longer escapes a quote. `title="C:\dir\"` is the value `C:\dir\`; markup that used `\"` inside a quoted value now has the value end at that quote.
- The body of a `<script>` with an empty type, a JavaScript MIME type such as `application/javascript`, or a JSON type such as `application/ld+json` is raw text and passed through untouched. Before, such a script was parsed as a template, so a Wicket component inside one is no longer found. Scripts of other types, such as `text/x-handlebars-template`, are still templates.

## `ModalDialog` is accessible by default

`ModalDialog` now follows the [WAI-ARIA pattern of a modal dialog](https://www.w3.org/WAI/ARIA/apg/patterns/dialog-modal/) ([#1927](https://github.com/apache/wicket/issues/1927)). Before, it was a plain `<div>` that screen readers did not announce as a dialog, and focus handling and Escape only worked after `trapFocus()` and `closeOnEscape()`.

These changes need nothing from you:

- The dialog element, the one with the class `modal-dialog`, renders `role="dialog"`, `aria-modal="true"` and a markup id. A `role` or `aria-modal` that your markup sets, or an `AttributeModifier` that you add in `newDialog`, is kept, so the workaround of setting them yourself keeps working and can go. If your tests compare rendered pages with expected files, the dialog `<div>` of an open dialog has these attributes now.
- When the dialog opens, the focus moves into it: to an element with `autofocus`, else to its first element that can be focused, else to the dialog itself. When it closes, the focus goes back to the element that had it before. A dialog's content that moves the focus itself, or a `focusComponent` on the `AjaxRequestTarget`, still decides where it goes.

These change what users see, and can be switched off:

- Tab and Shift+Tab cycle through the dialog. Before, Tab moved on from the last element of the dialog to the page behind the overlay, unless you called `trapFocus()`. `trapFocus(false)` gives the old behaviour back. `trapFocus()` still adds a `TrapFocusBehavior`, which in addition pulls the focus back into the dialog when it moves outside, for example into a popup that a widget renders at the end of the page's body.
- Escape closes the dialog, through `close(AjaxRequestTarget)`. Before, it did only after `closeOnEscape()`, which is now the default and can stay. A dialog that has to stay open until the user makes a choice calls `closeOnEscape(false)`. So does a dialog whose Cancel button does more than `close()`, unless you move that work into an override of `close(AjaxRequestTarget)`.
- Escape closes only the innermost open dialog, also when no element has the focus, and a dialog no longer stops the propagation of every key pressed in it. The request that Escape sends is no longer bound to a `keydown` event of the overlay: `postProcessCloseBehaviorAjaxAttributes` now gets its attributes for every open dialog that closes on Escape, and `attrs.event` is the keyboard event in the browser.
- An open dialog that closes on Escape has an Ajax behavior, so a stateless page that renders one open becomes stateful. `closeOnEscape(false)` keeps it stateless.

## Dependencies

Wicket's modules no longer bring in libraries they don't use themselves. If your application or its tests use one of these, declare it as a dependency of your own.

| Module | No longer brings in |
|---|---|
| `wicket-tester`, `wicket-extensions-tester`, `wicket-native-websocket-tester` | AssertJ (`org.assertj:assertj-core`), the JUnit Jupiter engine (`org.junit.jupiter:junit-jupiter-engine`) and JUnit Jupiter params (`org.junit.jupiter:junit-jupiter-params`). They bring in only `org.junit.jupiter:junit-jupiter-api`. |
| `wicket-ioc`, and through it `wicket-spring` and `wicket-guice` | ASM (`org.ow2.asm:asm`) |

Check that your build declares a JUnit engine in test scope, `org.junit.jupiter:junit-jupiter-engine` or `org.junit.jupiter:junit-jupiter`. Without one, Maven Surefire finds no tests to run and the build still passes. Projects created from the quickstart archetype declare the engine.

## `IPageAndComponentProvider#hasComponent()`

`IPageAndComponentProvider` has a new method without a default implementation, `hasComponent()` ([#1653](https://github.com/apache/wicket/issues/1653)). Wicket's `PageAndComponentProvider` implements it, so a provider that extends that class needs no change. A class of your own that implements the interface directly no longer compiles until it implements the method.

Return `true` only when `getComponent()` can return the component without creating the page or running any of its lifecycle callbacks: because the provider has resolved the component already, or because a page instance it holds already contains it. Return `false` otherwise. Wicket asks while it collects the log data of a listener request, after the response has been written, and only calls `getComponent()` when the answer is `true`; with `false`, the log data has no component class, behavior class or submitting component.

## Autocomplete choices use the selection event

Wicket 12 removes `AbstractAutoCompleteRenderer#getOnSelectJavaScriptExpression(T)` ([#2050](https://github.com/apache/wicket/issues/2050)). Wicket no longer evaluates a choice's `onselect` attribute when the user selects that choice.

Search your application code and custom renderers for `getOnSelectJavaScriptExpression`. An override without `@Override` can still compile after the upgrade. Wicket no longer calls that method, so remove it and move its selection logic into a `wicket-autocomplete-select` listener on the input. Return any per-choice values from `getChoiceData(T)`. In this example the listener uses the renderer's `code` entry as the selected text.

```javascript
const input = document.getElementById('my-autocomplete');
input.addEventListener('wicket-autocomplete-select', event => {
    event.detail.value = event.detail.item.dataset.code;
});
```

Replace `my-autocomplete` with the field's rendered HTML ID. Register the listener after the input is in the DOM. For an example using the field's `renderHead()` with `OnDomReadyHeaderItem`, see the [`AbstractAutoCompleteRenderer` Javadoc](wicket-extensions/src/main/java/org/apache/wicket/extensions/ajax/markup/html/autocomplete/AbstractAutoCompleteRenderer.java).

The initial `event.detail.value` is the choice's text value. Call `event.preventDefault()` to leave the input unchanged. If Ajax replaces the input, attach the listener when the field is rendered again, or listen on a stable ancestor and check `event.target`.

## `Wicket.Ajax` no longer compiles strings

The attributes given to `Wicket.Ajax.ajax()`, `get()`, `post()` and `Wicket.Ajax.Call` in the browser could have a string where a function is expected: a call listener (`ih`, `bh`, `bsh`, `ah`, `sh`, `fh`, `coh`, `dh`, `qh`, `drh`), a precondition (`pre`) or a dynamic extra parameter (`dep`). Wicket compiled it with `new Function(...)`, which a Content Security Policy without `'unsafe-eval'` blocks. Now they have to be functions. A string given as a listener or as a dynamic extra parameter is ignored, and reported in the console when the Ajax debug mode is enabled. A precondition that is a string stops the request, and is always reported in the console. Empty entries, as in `pre: [condition ? check : null]`, are skipped.

The default policy already blocks these strings, so only applications that allow `'unsafe-eval'` or disable the policy are affected. The `CSPHeaderConfiguration#unsafeInline()` preset allows `'unsafe-eval'`, so applications that use it are the ones to check.

What an `AjaxRequestAttributes` or an `IAjaxCallListener` returns as JavaScript code on the server is not affected: Wicket renders it as a function. This affects JavaScript of your own that calls `Wicket.Ajax` with strings, and an `AbstractDefaultAjaxBehavior` that puts strings in the attributes in `postprocessConfiguration(...)`:

```javascript
// before
Wicket.Ajax.get({ u: url, pre: ["return confirm('Delete it?');"] });

// after
Wicket.Ajax.get({ u: url, pre: [ function (attrs) { return confirm('Delete it?'); } ] });
```

In `postprocessConfiguration(...)`, wrap the function in a `JSONFunction`, because a plain string is written as a string: `attributesJson.append("pre", new JSONFunction("function(attrs) { return confirm('Delete it?'); }"))`.

The arguments that a string found in `arguments` are the parameters of the function, and `this` is the same as before. An application that allowed `'unsafe-eval'` only for these strings can remove it from its policy.

## An Ajax redirect to a `javascript:` URL is refused

`Wicket.Ajax.redirect()` in the browser no longer follows a `javascript:` URL, and reports it in the console. Before, a redirect to such a URL during an Ajax request, for example with `RedirectToUrlException`, ran the script in the current page when the Content Security Policy allowed it. A browser does not run it when the same redirect answers a normal request.

An application that used this to run JavaScript after an Ajax request calls `AjaxRequestTarget#appendJavaScript(...)` instead.

## New abstract methods for the data part of an Ajax response

An Ajax response can carry named data for client-side code, besides components and scripts. On the server, `IPartialPageRequestHandler#addData(String, CharSequence)` adds an entry, and on the client the topic `'/ajax/call/data'` publishes it. That added two abstract methods: `IPartialPageRequestHandler#addData(String, CharSequence)` and `PartialPageUpdate#writeData(Response, String, CharSequence)`.

An application that uses `AjaxRequestTarget`, the web socket request handler or `XmlPartialPageUpdate` sees no change. A class that implements `IPartialPageRequestHandler` without extending `AbstractPartialPageRequestHandler`, or that extends `PartialPageUpdate` without extending `XmlPartialPageUpdate`, no longer compiles until it implements the new method.

## The CDI `BeanManager` is passed to the `CdiConfiguration` constructor

`CdiConfiguration` no longer has `setBeanManager`, `setFallbackBeanManager` and `getFallbackBeanManager` (WICKET-7126). Pass the `BeanManager` to the new constructor instead: `new CdiConfiguration(beanManager).configure(this)`. Without one, `configure(Application)` looks the `BeanManager` up once, through JNDI or `CDI.current()`, and the application keeps using it. When the lookup finds none, `configure` throws an `IllegalStateException`. To keep a fallback, look the `BeanManager` up yourself:

```java
BeanManager beanManager = BeanManagerLookup.lookup();
new CdiConfiguration(beanManager != null ? beanManager : fallbackBeanManager).configure(this);
```

The `BeanManager` is no longer looked up again for every injection. Code that set the private field `BeanManagerLookup.lastSuccessful` by reflection to avoid those lookups must be removed: the field no longer exists.

The methods that remain changed as well:

- `CdiConfiguration.get(Application)` throws an `IllegalStateException` for an application that is not configured for CDI, where it returned `null`.
- `CdiConfiguration#getBeanManager()` throws an `IllegalStateException` when no `BeanManager` was passed to the constructor and `configure` has not run yet, where it returned `null`.
- `BeanManagerLookup.lookup()` returns `null` when none of its strategies finds a `BeanManager`, where it threw an `IllegalStateException`. It no longer remembers the strategy that succeeded, so every call does the lookups again.
- `NonContextual` takes the `BeanManager` from the configuration of the application bound to the current thread, so injecting with it always needs `Application.get()` to work. Outside a request, bind the application with `ThreadContext.setApplication` first.

## `PackageMapper` no longer serves subpackages by default

A package mount now serves only the pages directly in the mounted package ([#2089](https://github.com/apache/wicket/pull/2089)). Before, it also served the pages in its subpackages: after `mountPackage("/app", HomePage.class)` with `HomePage` in `com.example`, the URL `/app/admin.UsersPage` rendered `com.example.admin.UsersPage`, although the mapper never generated that URL itself. Such a URL now gets a 404, whether it is bookmarkable, carries a page instance (`?15`) or is a listener URL.

This affects:

- links or bookmarks pointing into a subpackage of a mounted package;
- subclasses of `PackageMapper` whose `transformFromUrl()` maps a name into a subpackage;
- subclasses of `PackageMapper` overriding `checkPageClass()`, which now also decides which URLs the mapper accepts, not only which ones it generates.

To serve the pages in subpackages again, call `mountPackage(...).setIncludeSubpackages(true)`, or `setIncludeSubpackages(true)` on a `PackageMapper` you construct yourself. The mapper then also generates the URLs for those pages, ahead of mappers that were mounted before it, so a page in a subpackage that was mounted on a path of its own before the package was, or that rendered as `wicket/bookmarkable/...`, now gets a URL under the package mount.

Wicket 10.13.0 and 11.1.0 have `setIncludeSubpackages(boolean)` as well, but keep decoding the URLs of pages in subpackages by default. Their `setDecodeExcludedSubpackages(boolean)` does not exist in Wicket 12, so remove the call: after `setDecodeExcludedSubpackages(false)`, the mapper already behaves the way Wicket 12 does by default.

## An application without a configuration type runs in deployment mode

`WebApplication#getConfigurationType()` now returns `DEPLOYMENT` when neither the system property `wicket.configuration` nor an init parameter sets the type. Before, it returned `DEVELOPMENT`, so an application that went live without this setting showed its visitors stack traces and had the development utilities enabled.

Nothing changes for an application that sets the type or overrides `getConfigurationType()`. Any other application no longer reloads changed templates, and no longer has the detailed exception page, the component use check and the Ajax debug log. Choose the mode where you develop, for example in the run configuration of your IDE:

```
-Dwicket.configuration=development
```

Tests with `WicketTester` still run in development mode, because `MockServletContext` now has the init parameter `configuration` with the value `development`. Use `addInitParameter("configuration", "deployment")` on it to test an application in deployment mode. A test that gives `WicketTester` another `ServletContext` has to set the type itself.

## CSRF protection is on by default

`WebApplication` now registers `ResourceIsolationRequestCycleListener` by default ([#2107](https://github.com/apache/wicket/issues/2107)). Before, an application had no protection against cross-site request forgery unless it added the listener itself. Now a request from another origin that invokes a listener, such as a link click, a form submit or an Ajax call, is aborted with `403 Forbidden`. Navigating to a page is still allowed, so pages can still be linked to from other sites.

The listener is configured through `getSecuritySettings().getResourceIsolationConfiguration()` in `init()`, and is created from that configuration when the application has been initialized:

```java
getSecuritySettings().getResourceIsolationConfiguration()
	.setPolicies(new FetchMetadataResourceIsolationPolicy().setSameSiteAllowed(true))
	.setUnknownOutcomeAction(CsrfAction.ALLOW)
	.addExemptedPaths("/callback");
```

`setEnabled(false)` turns it off. A subclass of the listener, for example one that overrides `isChecked`, is registered with `setListenerFactory(MyListener::new)`; its constructor takes the configuration.

### An application that registers the listener itself does not start

If `init()` adds a `ResourceIsolationRequestCycleListener` to `getRequestCycleListeners()`, the application now fails to start with an `IllegalStateException`, also when the configuration is disabled, because the listener Wicket registers is the only one there may be. Move its configuration to the settings: the arguments of the constructor become `setPolicies(...)`, and `setUnknownOutcomeAction`, `setDisallowedOutcomeAction`, `setErrorCode`, `setErrorMessage` and `addExemptedPaths` move to the configuration unchanged. Those methods, and the constructor that takes policies, are deprecated on the listener. A subclass is registered with `setListenerFactory`. A listener added after `init()` is not detected, and then runs next to the default one.

The default listener is registered ahead of the request cycle listeners the application adds, so it sees every request before they do.

`WebSocketAwareResourceIsolationRequestCycleListener` has been removed: remove its registration. The default listener does not check the messages sent over a WebSocket connection, because `WebSocketRequestHandler` and `WebSocketMessageBroadcastHandler` implement `IResourceIsolationExempt`, which is all the subclass did.

### Requests without Fetch Metadata are aborted

By default the listener consults only `FetchMetadataResourceIsolationPolicy`. Until Wicket 11, its default constructor also added `OriginResourceIsolationPolicy`, which decided requests without `Sec-Fetch-*` headers by their `Origin` or `Referer`. Now the outcome of such a request is unknown, and an unknown outcome aborts a listener invocation. This affects:

- browsers that send no Fetch Metadata;
- pages served over plain HTTP to a host other than `localhost`, because browsers send Fetch Metadata only to secure origins. The listener logs a warning the first time it refuses such a request;
- HTTP clients other than browsers, and proxies that remove these headers.

`setUnknownOutcomeAction(CsrfAction.ALLOW)` lets such requests through, from any origin. `setPolicies(new FetchMetadataResourceIsolationPolicy(), new OriginResourceIsolationPolicy())` restores the policies of Wicket 11.

### Pages that another origin loads without navigating to them are aborted

The listener also checks the render of a page. Another origin can still navigate to a page, in a tab or in an `<iframe>`, and a form on another site can still post to one. A page that another origin loads in any other way is aborted with `403 Forbidden` before the page is created. This affects:

- a page that another origin loads through `fetch` or `XMLHttpRequest`, for example one that renders a feed or a fragment. Another subdomain or port of the same site is another origin too;
- a page that another origin uses as a script, a stylesheet or an image, or embeds with `<object>` or `<embed>`. An identity provider that signs the user out by loading a page of the application as an image is one case.

A request without Fetch Metadata is rendered as before, so crawlers, monitoring and other clients that are not browsers are not affected.

`setRenderChecked(false)` turns this check off and keeps the protection of listeners. To let other origins load only some pages, put a policy in front that returns `ALLOWED` for them from `IResourceIsolationPolicy#isRenderAllowed`:

```java
getSecuritySettings().getResourceIsolationConfiguration()
	.setPolicies(new PublicPagesPolicy(), new FetchMetadataResourceIsolationPolicy());
```

`OriginResourceIsolationPolicy` does this for the origins added with `addAcceptedOrigin`. A policy of your own that lets another origin invoke listeners has to do it as well, because the page that is shown after a listener is usually loaded by a request of its own.

`addExemptedPaths` lets these requests in as well, but it also lets any origin invoke the listeners of the pages at these paths.

A subclass of the listener that overrides `isChecked(IRequestHandler)` to check renders as well, as the user guide of Wicket 11 describes, keeps working and is no longer needed. It creates the page before checking it, and by default it aborts every request for a page that carries no Fetch Metadata. A subclass that opts pages out with `isChecked(IRequestablePage)` has to opt them out of this check as well, with `isRenderChecked(RenderPageRequestHandler)`: the page has not been created yet when that is asked, but its class is known.

### WebSocket connections

With `wicket-native-websocket`, the opening of a WebSocket connection to a page is judged by the same configuration. Chromium sends no Fetch Metadata with a WebSocket handshake, so `wicket-native-websocket` adds a fallback policy that judges a handshake without it by its `Origin`. It is added with `addFallbackPolicies`, so it stays when the application calls `setPolicies`.

That fallback accepts only an `Origin` that matches the scheme, host and port the servlet container reports for the handshake. Behind a proxy that terminates TLS, the container itself has to handle the forwarded headers, for example with Tomcat's `RemoteIpValve` or Jetty's `ForwardedRequestCustomizer`. Otherwise every connection from Chromium is closed with code 1008, while other browsers, which do send Fetch Metadata, connect. `XForwardedRequestWrapperFactory` does not apply to WebSocket connections.

An application that accepts other origins as well, for example with `setSameSiteAllowed(true)`, accepts them on a handshake without Fetch Metadata with a handshake policy of its own, which is consulted before the fallback:

```java
getSecuritySettings().getResourceIsolationConfiguration()
	.setPolicies(new FetchMetadataResourceIsolationPolicy().setSameSiteAllowed(true),
		new WebSocketHandshakePolicy(new OriginResourceIsolationPolicy().addAcceptedOrigin("example.com")));
```

`addAcceptedOrigin("example.com")` accepts `example.com` and every subdomain of it.

### Tests

`WicketTester` now sends the `Sec-Fetch-Site`, `Sec-Fetch-Mode` and `Sec-Fetch-Dest` headers a browser would send: `same-origin` for a link click, a form submit or an Ajax request, `none` for a page or URL the test starts itself. Tests that invoke listeners therefore pass with the listener in place, and tests that set `sec-fetch-site` themselves no longer have to. A header the test sets is kept, so a test that sets `same-site` now gets that request aborted, as a browser would: set `same-origin` instead, or configure `setSameSiteAllowed(true)` on the policy. `WicketTester#setFetchMetadataEnabled(false)` sends no Fetch Metadata, to test a client without it. `WebSocketTester` opens its connections with the headers of a same-origin handshake.

## Stored pages are encrypted by default

`StoreSettings#isEncrypted()` is now `true` by default, so the default page manager encrypts a page before `DiskPageStore` writes it to disk. Before, the serialized page was written as it was: the values in its models could be read in the file, and a changed file was handed to Java deserialization. A page that was changed on disk is now treated as if it were no longer stored.

The pages are encrypted with AES-256-GCM and a random key that is kept in the user's session. Nothing has to be configured. This affects:

- an application that reads the files of the page store itself, or that shares them with something that doesn't have the session. It can no longer read the pages;
- an application that overrides `DefaultPageManagerProvider#newPersistentStore()`. Its store now gets encrypted pages. A store that has to read the content of a page needs the encryption turned off;
- an application that overrides `DefaultPageManagerProvider#newSerializingStore()` to keep pages that are not serialized. `CryptingPageStore` accepts serialized pages only and throws an exception for others, which `AsynchronousPageStore` logs, so these pages are not stored. Turn the encryption off.

Two cases concern sessions that survive a restart. A page that was stored before the encryption was turned on can't be read any more, and counts as no longer stored. When the encryption is turned off again, reading a page that was stored encrypted throws an exception: clear the page store and the persisted sessions when you turn it off.

An application with an `IPageManagerProvider` of its own that doesn't extend `DefaultPageManagerProvider` is not affected. To store the pages without encryption, call this in `init()`:

```java
getStoreSettings().setEncrypted(false);
```

## Byte ranges: suffix ranges in `CONTENT_RANGE_STARTBYTE`, and 416 for unsatisfiable ranges

`AbstractResource` now answers the byte ranges of RFC 9110 the way it defines them ([#1676](https://github.com/apache/wicket/issues/1676)). A suffix range such as `bytes=-500` gets the last 500 bytes, where it got the first 501. A range that starts at or past the end of the content gets `416 Range Not Satisfiable` with `Content-Range: bytes */<length>`, no body and caching disabled, where it got a 206 with an empty body. An invalid range such as `bytes=20-10`, or a header that cannot be parsed, is ignored and the whole content is served with 200, where it got a wrong part of the content or a 500. Of a header with several ranges only the first is served, as before; if it starts past the end, the whole content is served with 200.

This changes the values behind `AbstractResource.CONTENT_RANGE_STARTBYTE` and `CONTENT_RANGE_ENDBYTE`:

- For a suffix range, `CONTENT_RANGE_STARTBYTE` holds the negated suffix length, `-500`, and `CONTENT_RANGE_ENDBYTE` holds -1. Before, they held 0 and 500. For `bytes=-0`, which selects no bytes, the start is `Long.MAX_VALUE`.
- Neither key is set for an invalid range, including `bytes=-`, or for a header that cannot be parsed.
- `CONTENT_RANGE_ENDBYTE` may still lie past the end of the content.

A resource that passes both values to `PartWriterCallback`, as `PackageResource` and `FileSystemResource` do, needs no change. A resource that skips to the start of the range itself, or writes a `Content-Range` from the values, has to resolve the start against the content length first, with `AbstractResource.firstBytePosition(startbyte, contentLength)`, and end the range at `contentLength - 1` at the latest. Otherwise its body no longer matches the `Content-Range` that `AbstractResource` writes: for `bytes=-5` on 25 bytes the header says `bytes 20-24/25`, while `skip(-5)` skips nothing and the whole content goes out.

`AbstractResource` no longer runs the write callback for a 416, so no body goes out with it. A `PartWriterCallback` that was to close its stream closes it unread.

`PartWriterCallback` applies a range only when its content length is known and greater than 0 and the range starts before the end of the content, the cases that `AbstractResource` answers with 206. Otherwise it copies the whole stream. Before, it applied a range to a stream of unknown length as well, so the body of a 200 without a `Content-Range` was only a part of the content. It also no longer writes past `contentLength - 1`.

## Resources are served with a Content Security Policy of their own

A resource that extends `AbstractResource` now sends a `Content-Security-Policy` header with its response. Before, only pages did. The policy is not the one of the pages: it is configured in `WebApplication#getResourceCspSettings()` and is `default-src 'none'; frame-ancestors 'self'; base-uri 'none'; sandbox` by default, whatever `getPageCspSettings()` holds.

For the stylesheets, scripts and images that a page loads nothing changes. This affects:

- a resource that the browser opens as a document of its own, in a tab or in a frame, such as a file served inline as HTML or SVG. Its scripts no longer run, and it no longer loads its styles, images, fonts or frames. Allow what such documents need, for example with `getResourceCspSettings().blocking().add(CSPDirective.STYLE_SRC, CSPDirectiveSrcValue.UNSAFE_INLINE)`, or serve one resource without the header again by excluding it: `getResourceCspSettings().setProtectedFilter(resource -> !(resource instanceof ReportResource))`. An image, a stylesheet or a script that the application serves as a file of its own also needs `Cross-Origin-Resource-Policy: cross-origin`, described below. Allowing a font or a frame of the application is not enough under `sandbox`: the browser requests such a font from the `null` origin of the document and blocks it, and a page or a resource of the application shown in the frame has `frame-ancestors 'self'`, which does not match that origin. Exclude the resource in these cases;
- the scripts of such a document. Because of `sandbox`, a looser `script-src` alone does not bring them back: the browser still blocks them for the missing `allow-scripts`. Allow both, with `getResourceCspSettings().blocking().sandbox(CSPDirectiveSandboxValue.ALLOW_SCRIPTS).add(CSPDirective.SCRIPT_SRC, CSPDirectiveSrcValue.UNSAFE_INLINE)`, or exclude the resource with the filter. Allowed scripts still run in an opaque origin;
- a form, a popup or a link that targets the top-level page in such a document. The sandbox blocks them, and gives the document an opaque origin, so a page of the application can't read into it in a frame. Allow what is needed with `sandbox(CSPDirectiveSandboxValue.ALLOW_FORMS)` and the other values of `CSPDirectiveSandboxValue`, all in one call, because each call replaces the values;
- an audio or video file that is served by a resource and opened on its own, in a tab or in a frame. Chromium does not play it under `default-src 'none'`, and `media-src 'self'` does not bring it back under `sandbox`: Chromium then loads the file from the `null` origin of the document and blocks it. Exclude such a resource with the filter. An image opened on its own is still shown, and so is anything a page loads with `<audio>`, `<video>` or `<img>`;
- a resource that a page of another origin shows in a frame, an `<object>` or an `<embed>`. The browser no longer shows it there. Add the origin with `getResourceCspSettings().blocking().add(CSPDirective.FRAME_ANCESTORS, "https://portal.example")`. This policy does not affect images, scripts and stylesheets that another origin loads; the `Cross-Origin-Resource-Policy` header, described below, does;
- a script that is served by a resource and started as a worker, with `new Worker(url)`, as a shared worker or as a service worker. The worker runs under the policy of its own response, so its `importScripts()`, `fetch()` and WebSocket connections are blocked. Exclude the resource with the filter;
- an application that disabled the Content Security Policy with `getPageCspSettings().blocking().disabled()`. That call still disables the policy of the pages only. To serve the resources without the header as well, add `getResourceCspSettings().blocking().disabled()`;
- the `UploadProgressBar`. It reads the progress with `fetch` instead of an iframe, because a page can't read into a sandboxed document. A page policy of your own has to allow `'self'` in `connect-src`, or in `default-src` if it has no `connect-src`; the default one does. A script that replaces `update()` of `Wicket.WUPB` now gets the HTML of the body of the response as its argument, and `_createIFrame()` is gone;
- an `IResource` that does not extend `AbstractResource`. It is served without the header, as before. To send it, call `getResourceCspSettings().getHeaderWriter().write(response, cycle)` where the resource responds.

In development mode the violations are reported back to the application and logged, as they are for pages.

## `X-Content-Type-Options: nosniff` is set on every response

`ServletWebResponse` now sets the response header `X-Content-Type-Options: nosniff` when it is created and again after `reset()`, so every response of Wicket has it, whatever its content type: pages, Ajax responses, resources, redirects, `304 Not Modified`, error pages and responses without a content type. The response to a request that Wicket passes on to the next filter or servlet has it as well. A browser takes the content type of such a response as it is: it does not guess a type from the content, and it refuses a script or a stylesheet that does not have the content type its context asks for.

A script or stylesheet that your application serves with a wrong content type or without one, such as a JavaScript file served as `text/plain` by a resource, no longer runs in the browser, and the console says that it was refused because of its MIME type. A file served without a content type and opened on its own is no longer shown as what its content looks like: Chromium shows it as plain text. Correct the content type of the resource.

A resource that adds `X-Content-Type-Options: nosniff` to the headers of its `ResourceResponse` now sends the header twice, because `AbstractResource` adds those headers with `addHeader`. Remove the header from such resources.

A deployment that sets the header itself, in a filter or a proxy, can turn Wicket's header off in `init()`:

```java
getSecuritySettings().getContentTypeOptionsConfiguration().setEnabled(false);
```

## `Cross-Origin-Resource-Policy: same-site` is set on every response

`ServletWebResponse` now sets the response header `Cross-Origin-Resource-Policy: same-site`, on the same responses as `X-Content-Type-Options`. A browser no longer hands such a response to a page of another site that loads it without CORS, with an `<img>`, a `<script>` or a `<link>` for example. Pages of the same site, which includes other subdomains and ports, still load it. Links, frames, web fonts and requests that use CORS are not affected.

This affects:

- an image, a script, a stylesheet, an audio or a video file that a page of another site uses, such as a widget, a logo or a tracking pixel, or an HTML mail that is shown in a browser;
- applications that load the resources of each other and whose host names do not end in the same registered domain, such as `http://portal` and `http://wiki` in an intranet, or two customers of a hosting service. Browsers count them as two sites;
- a page that loads the resources of the application through a CDN with a host name of another site, when the CDN passes the header on;
- a page sent over HTTP that loads a resource of the same site over HTTPS, for example while a part of the site still uses HTTP;
- a document without an origin of its own, such as one that a resource serves with the sandbox described above, a frame with the `sandbox` attribute and without `allow-same-origin`, or an HTML file opened from disk. It is on no site, even when the application itself serves it;
- a page that uses the plain IP address of the server and another port. Chromium does not count the two as the same site;
- a file below the path of the Wicket filter that the servlet container, another servlet or another Wicket filter serves. If other sites load it, list its path in the `ignorePaths` parameter of the filter.

Let every site load the responses of the application again in `init()`:

```java
getSecuritySettings().getCrossOriginResourcePolicyConfiguration().setMode(CorpMode.CROSS_ORIGIN);
```

or let a single resource replace the header, by setting it on the headers of its `ResourceResponse`:

```java
@Override
protected ResourceResponse newResourceResponse(Attributes attributes)
{
	ResourceResponse response = super.newResourceResponse(attributes);
	response.getHeaders().setHeader("Cross-Origin-Resource-Policy", "cross-origin");
	return response;
}
```

An `IResource` that does not extend `AbstractResource` replaces it with `WebResponse#setHeader`. A cache keeps the header with its copy of a resource, so clear the cache of a CDN after you changed the header.

A browser ignores the header when it is sent twice. Code that adds it with `addHeader`, in a page or a request cycle listener for example, must use `setHeader` now. If a proxy adds the header, turn Wicket's header off with `CorpMode.DISABLED`.

Wicket keeps a value that the response already has when the request reaches it, for example from a filter in front of Wicket. Spring Security is different: by default it adds its headers at the end of the request, and only those that the response does not have yet. If you set `Cross-Origin-Resource-Policy` there, turn Wicket's header off with `CorpMode.DISABLED` or set the same mode in Wicket. Otherwise the response has `same-site` instead of your value, even if your value is stricter.

## `CookieUtils` saves cookies as `HttpOnly` by default

`CookieDefaults#isHttpOnly()` is now `true` by default, so the scripts of a page can no longer read a cookie that is saved with `CookieUtils`. Before, a script that is injected into a page could read the value and send it away.

An application that reads such a cookie in its own JavaScript turns it off for that cookie:

```java
CookieDefaults defaults = new CookieDefaults();
defaults.setHttpOnly(false);
new CookieUtils(defaults).save("theme", "dark");
```

A cookie that the application creates itself and adds to the response is not changed.

## `CookieUtils` saves cookies as `Secure` over HTTPS by default

A cookie that is saved with `CookieUtils` in an HTTPS request is now `Secure`, so the browser doesn't send it over HTTP. Before, it did so unless the application called `CookieDefaults#setSecure(true)`, and anyone on the network could read the cookie from such a request. A cookie that is saved over HTTP is not changed.

This affects an application that also serves pages over HTTP and uses the same cookie there. Such a page can no longer read, change or remove a cookie that was saved over HTTPS. The application turns this off wherever it saves that cookie over HTTPS:

```java
CookieDefaults defaults = new CookieDefaults();
defaults.setSecure(false);
new CookieUtils(defaults).save("theme", "dark");
```

Whether a request uses HTTPS is what the servlet container says. Behind a proxy that terminates TLS, the container has to handle the forwarded headers, or the application calls `setSecure(true)`.

## The strict Content Security Policy has the embedding protection

`CSPHeaderConfiguration#strict()`, the default policy of the pages, now includes the directives of `enableStrictEmbeddingProtection()`: `frame-ancestors 'self'` and `object-src 'none'`. Before, any site could show a page of the application in a frame. `unsafeInline()` is not changed.

This affects:

- an application that is embedded by another origin on purpose, such as a portal: the browser no longer shows its pages there. Add the origin with `getPageCspSettings().blocking().add(CSPDirective.FRAME_ANCESTORS, "https://portal.example")`, or call `getPageCspSettings().blocking().remove(CSPDirective.FRAME_ANCESTORS)` to be embedded by any origin again;
- an application that forbids embedding altogether with `add(CSPDirective.FRAME_ANCESTORS, CSPDirectiveSrcValue.NONE)`: the directive now holds `'self'`, and `'none'` can't stand next to another value, so `add` throws an `IllegalArgumentException` when the application starts. Replace the value with `set(CSPDirective.FRAME_ANCESTORS, CSPDirectiveSrcValue.NONE)`;
- an application that adds a source to `object-src` after `strict()`, to show a PDF in an `<object>` for example: `add(CSPDirective.OBJECT_SRC, ...)` now throws an `IllegalArgumentException` when the application starts, because a directive that holds `'none'` accepts no other value. Use `set(CSPDirective.OBJECT_SRC, ...)` instead.

## The strict Content Security Policy submits forms to the current host only

`CSPHeaderConfiguration#strict()`, the default policy of the pages, now includes `form-action 'self'`. Before, the browser submitted a form to any host, because `form-action` does not fall back to `default-src`. `unsafeInline()` is not changed.

This affects an application where a form ends up at another origin. The browser no longer submits it, and reports the violation in its console:

- a form with an `action` on another host, such as a search engine or a SAML identity provider that is reached with a POST;
- a form that is submitted to Wicket, without Ajax, and redirects to another host from `onSubmit()`, with a `RedirectToUrlException` to a payment provider for example. Chromium also applies the directive to the redirect. An Ajax submit is not affected;
- a form on a page with `@RequireHttps` that redirects to a page that `HttpsMapper` serves over HTTP: `'self'` of an HTTPS page does not match the same host over HTTP.

Add the other origin with `getPageCspSettings().blocking().add(CSPDirective.FORM_ACTION, "https://login.example")`, or call `getPageCspSettings().blocking().remove(CSPDirective.FORM_ACTION)` to allow any again. An application that forbids forms altogether with `add(CSPDirective.FORM_ACTION, CSPDirectiveSrcValue.NONE)` now gets an `IllegalArgumentException`, as described for `frame-ancestors` above. Use `set(CSPDirective.FORM_ACTION, CSPDirectiveSrcValue.NONE)` instead.

## The values of a Content Security Policy directive are changed on the configuration only

The lists in the map of `CSPHeaderConfiguration#getDirectives()` can't be modified anymore. Before, only the map was unmodifiable, and an application could change the values of a directive through its list. That now throws an `UnsupportedOperationException`: use `add`, `set` or `remove` of the configuration instead.

A list that the application keeps may not represent the configuration after a change. Call `getDirectives()` again to get the current values.

## The strict Content Security Policy allows only scripts with the nonce

`CSPHeaderConfiguration#strict()`, the default policy of the pages, no longer includes `'strict-dynamic'` in `script-src`. With it, the browser blocked a script without the nonce when the page was loaded, but ran it when it was added by an Ajax or WebSocket update or by another script.

Header items for JavaScript and CSS, `appendJavaScript`, `<wicket:link>` and components that use them need no change, except in the last case below. This affects:

- JavaScript of the application or of a library that adds scripts without the nonce: a map or an analytics tool that creates `script` elements, `$.getScript()`, or `$(...).html()` with a `<script>` in the markup. If the library has an option for the nonce, use it: `document.querySelector('script[nonce]').nonce` is the nonce of the page. `jQuery.ajax` takes it as `scriptAttrs: { nonce: ... }`. If there is no such option, allow the URL of the scripts: `getPageCspSettings().blocking().add(CSPDirective.SCRIPT_SRC, "https://maps.example/api/")`. That does not help for a script of the current host that jQuery adds from markup, with `$(...).html()` for example: jQuery requests the file and runs it as an inline script. If the scripts are inline, or come from hosts that are not known, add `'strict-dynamic'` again with `getPageCspSettings().blocking().add(CSPDirective.SCRIPT_SRC, CSPDirectiveSrcValue.STRICT_DYNAMIC)`, after any call of `strict()`, which clears it. The cost is that a script without the nonce in an Ajax or WebSocket update runs again, one in a model value that is not escaped included;
- a `<script>` without the nonce in the markup of a component that is added or replaced by an update, in `<wicket:head>` too, in a `StringHeaderItem` or in the template of a `VelocityContributor`. It was already blocked when the page was loaded. Render it with a `JavaScriptHeaderItem`, or put a file of the package inside `<wicket:link>`;
- an application that added a host, `https:` or `'self'` to `script-src`. Browsers ignored it because of `'strict-dynamic'`, and now any script of that host can run, or of that path when the source has one. With `https:`, any script that is loaded over HTTPS can. The browser does not report this. Remove it if it is not needed, `'self'` above all when the application serves files that users upload;
- JavaScript of the application that updates a stateless page with a request of its own, with `fetch()` and `Wicket.Ajax.process()` for example. The server does not know the nonce of the document then, so the scripts of the update are blocked, as its styles already were. Send the request with `Wicket.Ajax.ajax()`, which passes the nonce on when Wicket's JavaScript is in a `script` element with the nonce, as a header item renders it. The updates of a stateless page have the same problem when the application loads Wicket's JavaScript with `import()`: load it with a header item.

The browser reports a blocked script in its console. To see during a test what the new policy would block, add `'strict-dynamic'` as above and let the browser only report what the policy without it blocks, with `getPageCspSettings().reporting().strict().reportBack()`. Add the application's own sources to `reporting()` as well, or they are reported too.

## A page gets a new Content Security Policy nonce each time it is rendered

A page instance kept its nonce for as long as it lived, so a reload of a stateful page sent the nonce of the previous response again. `ContentSecurityPolicySettings#getNonce(RequestCycle)` now returns a new nonce for every complete render of a page. An Ajax request gets the nonce of the document that sent it, also when the page is stateless, and a WebSocket message gets the nonce of the document that opened the connection, also when the connection goes to a `WebSocketResource`.

Header items and automatically linked resources need no change. This affects:

- a component that keeps the result of `getNonce` in a field, a model or an `AttributeModifier` with a fixed value. A nonce that is read before the render starts, in a constructor, in `onInitialize` or in `onClick`, may not be the one of the document, even on the first render, and the browser then blocks the script or style. Call `getNonce` while the component is rendered, in `onComponentTag` or `renderHead` for example;
- an application that sets `ContentSecurityPolicySettings#NONCE_KEY` on a page itself. The value is removed before the page is rendered. Use `setNonceCreator` instead.

## `WebApplication#getCspSettings()` is now `getPageCspSettings()`

The settings of the Content Security Policy of the pages are now reached with `getPageCspSettings()` and replaced with `setPageCspSettings(...)`, next to `getResourceCspSettings()` for the resources. `getCspSettings()` and `setCspSettings(...)` still work: they are deprecated, return or set the same settings, and will be removed. The `org.apache.wicket.MigrateToWicket12` OpenRewrite recipe renames the calls.

## `ContentSecurityPolicySettings` has the type of what it protects

`ContentSecurityPolicySettings` now has a type parameter: `getPageCspSettings()` returns a `ContentSecurityPolicySettings<WebPage>` and `getResourceCspSettings()` a `ContentSecurityPolicySettings<IResource>`. `setProtectedFilter(...)` and `mustProtect(...)` take that type, so the same methods select the pages to protect on the first and the resources on the second. Code that names the class without the parameter still compiles, with a raw type warning. `mustProtect(WebPage)` is now `mustProtect(T)`, so code compiled against Wicket 11 that calls it has to be recompiled.

## The application's own WebSocket endpoints are deployed next to Wicket's

`wicket-native-websocket-javax` no longer contains `WicketServerApplicationConfig` ([#2183](https://github.com/apache/wicket/issues/2183)). Because it was a `ServerApplicationConfig`, a container that found it in `WEB-INF/lib` deployed only what it returned, and it returned none of the `@ServerEndpoint` classes of the application: they answered every handshake with 404. Now `WicketEndpointInitializer` adds Wicket's endpoint at `/wicket/websocket` programmatically, in the same applications, and the container deploys the application's own endpoints as it would without Wicket.

This affects:

- an application with `@ServerEndpoint` classes that Wicket kept from being deployed. They are now deployed and answer handshakes. Remove the ones that are not meant to be reachable, or leave them out with a `ServerApplicationConfig` of your own, which Wicket no longer overrides;
- an application that extends `WicketServerApplicationConfig`. Implement `ServerApplicationConfig` instead, and leave Wicket's endpoint out of what it returns, because `WicketEndpointInitializer` deploys it;
- an application that adds a `WicketServerEndpointConfig` to the `ServerContainer` itself while its container scans Wicket's jars. That already failed with `WicketServerApplicationConfig`, and it still does: only one endpoint can be deployed at a path, so the application does not start. Remove the call. This includes an embedded Tomcat with a web application added by `Tomcat#addWebapp`, which scans its class path, and a Spring Boot application deployed as a WAR. The embedded container of Spring Boot and an embedded Jetty without annotation scanning do not scan Wicket's jars, so there the application still adds the endpoint itself, as before.

## Upload tokens and encrypted page component parameters are bound to their purpose

`CryptoMapper` now encrypts the page component parameter of a URL, `wicket-crypt`, for a purpose of its own, and so do `FileUploadToResourceField` for its upload token and `CryptFactoryGrantSigner` for the grants of resumable uploads. They call the new methods `encryptUrlSafe(String, String)`, `encryptUrlSafeDeterministic(String, String)` and `decryptUrlSafe(String, String)` of `ICrypt`. A text encrypted for one purpose does not decrypt for another.

URLs that `CryptoMapper` encrypts as a whole are not changed, and those encrypted by Wicket 11 still work as long as the key is the same. What Wicket 11 encrypted for the other uses no longer decrypts. With the default `KeyInSessionCryptFactory` it already ends with the session, so this matters to an application with a fixed key, or if sessions are kept across the upgrade:

- a URL of a mounted page or of the home page with a `wicket-crypt` parameter still opens its page, but the value is not used: the page is rendered anew, and the page instance, link or form the URL was for is not reached;
- an upload from a page that was rendered before the upgrade is refused, and works again once the page is reloaded.

Check an `ICrypt` of your own if it

- overrides `encryptUrlSafe(String)`, `encryptUrlSafeDeterministic(String)`, `decryptUrlSafe(String)`, `encrypt(byte[])`, `encryptDeterministic(byte[])` or `decrypt(byte[])`. It still compiles, but the uses above no longer call these methods. Override the methods with a purpose, or the `byte[]` methods with associated data, as well. If the `byte[]` methods with associated data return their input, for example because only the `String` methods encrypt, the uses above do not work until you do: the methods with a purpose throw an `IllegalStateException` instead of sending plain text, and give `null` instead of accepting it. An `ICrypt` that is not meant to encrypt should extend `NoCrypt`. Subclasses of `NoCrypt` keep encrypting, because its methods with a purpose call those without, but do not keep the purposes apart;
- does not accept associated data. The uses above passed `null` before and now pass the purpose, so encrypting may throw an exception and decrypting may give `null`, depending on the implementation. If it ignores associated data it keeps working, but does not keep the purposes apart.

A subclass of `CryptoMapper` that overrides only one of `encryptRequestListenerParameter` and `decryptRequestListenerParameter`, and encrypts or decrypts there itself, has to override both.

## `wicket-velocity` enables `SecureUberspector` by default

The default `velocity.properties` shipped in `wicket-velocity` now configures `introspector.uberspect.class = org.apache.velocity.util.introspection.SecureUberspector`, blocking reflective access to `java.lang.Class`, `ClassLoader`, `Runtime`, `Thread` and other restricted classes from Velocity templates (matching what `wicket-examples` has configured since WICKET-5927). Applications that intentionally rely on unrestricted reflection in Velocity templates can supply their own `velocity.properties` via the `velocityPropertiesFolder` servlet context init parameter. An application that already supplies its own file that way is not affected by the new default: add the `introspector.uberspect.class` line to that file to restrict its templates as well.

## `FolderUploadsFileManager` keeps uploads private to their owner

On a POSIX file system, `FolderUploadsFileManager` now creates files with the permissions `rw-------` and the uploads folder and its sub-folders with `rwx------`, where the umask used to decide. Files and folders that already exist keep their permissions.

If another user of the machine reads the uploads, such as a web server that serves them, grant that access in the application after the upload. A default ACL on the uploads folder no longer grants it on its own: these permissions set the mask of the ACL a new file or sub-folder inherits to `---`. Setting the group permissions sets that mask, for example with `Files.setPosixFilePermissions(...)` to `rw-r-----` on the file and `rwxr-x---` on its sub-folder. The uploads folder itself needs `rwxr-x---` as well when Wicket created it, as on a new server. That also lets the owning group in as far as its own ACL entry allows.

## `DeflatedJavaSerializer` ends `Deflater` and `Inflater` instances

`DeflatedJavaSerializer` now ends the `Deflater` and `Inflater` instances it uses when its serialization streams are closed, or when stream construction fails ([#2257](https://github.com/apache/wicket/pull/2257)). Before, those instances stayed open until garbage collection freed their native zlib resources.

Subclasses that override `createDeflater()` must return a fresh, non-`null` `Deflater` instance on every call. An override that resets and returns a single shared `Deflater` worked in Wicket 11, but now the first `serialize` call ends that instance, and subsequent `serialize` calls log an error and return `null`, so pages are no longer stored.

`DeflatedJavaSerializer` also adds a protected `createInflater()` hook mirroring `createDeflater()` for subclasses that need to customize decompression. Overrides of `createInflater()` must likewise return a fresh, non-`null` `Inflater` instance per call.

## Upload progress and the layout of the disk page store use `long` sizes

These methods had an `int` for a number of bytes, which is wrong from 2 GB on, and have a `long` now:

- the constructor `UploadInfo(long)`, and `onUploadStarted(long)` and `onUploadUpdate(long, long)` of `MultipartServletWebRequestImpl`;
- `PageWindowManager#getTotalSize()` and `PageWindowManager.FileWindow#getFilePartOffset()`.

A subclass of `MultipartServletWebRequestImpl` that overrides `onUploadStarted` or `onUploadUpdate` has to change the types of the parameters. Without `@Override` the old methods still compile, but Wicket no longer calls them.

## A failing script in an Ajax response no longer stops the scripts after it

All scripts of a phase still go to the browser in one `<evaluate>` (or `<priority-evaluate>`), but each now runs through `Wicket.Ajax.run`. An exception in one script is thrown again from a `setTimeout`, so it still reaches the console and `window.onerror`, and the scripts after it run. Before, it stopped every later script of the block, among them the dom-ready scripts that bind the Ajax behaviors of the components in the response.

The wrapper around each script changed from `(function(){...})();` to `Wicket.Ajax.run(function(){...});`. A test that looks for the old wrapper text in an Ajax response has to look for the new one.

## `<wicket:message>` escapes the message by default

`<wicket:message key="...">` now escapes the message it renders. Before, it wrote the message to the page as markup, including every `${name}` it took from the model of the surrounding component or from a property of that component, so user input in the model could end up as markup. The attribute `escape` now defaults to `true`, as it does on `<wicket:label>`. The output of child components inside the tag is not escaped again: `Click ${link} to view the details` still renders the link.

A message with markup or an HTML entity in the bundle, such as `Read the <b>manual</b>` or `Save&nbsp;as`, now shows that markup as text. To find these messages, search the bundles for values that contain `<` or `&`, and check whether their key is used in a `<wicket:message>`. Then:

- For an entity, put the character itself in the bundle, for example `\u00a0` instead of `&nbsp;` and `&` instead of `&amp;`.
- For markup, set `escape="false"` on the tag, which renders the message the way Wicket 11 did. First check the message for a `${name}` without a child component with that `wicket:id`: its value is then written without escaping. Add a `Label` for it, unless the value can be fully trusted.

An application that escapes such a model value itself has to stop doing that, or the value is escaped twice.

A tag with `escape="true"` used to escape the output of its child components as well, so their tags were shown as text. It now renders them. A tag with `escape=""` used to render the message as markup and now escapes it.

The attribute form, `wicket:message="title:key"`, is not changed.
