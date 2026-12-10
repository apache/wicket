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
# Migration to Wicket 11

This guide lists the changes in Wicket 11.0.0 that break code written for Wicket 10, or deliberately change its intended behaviour, and what you have to do about them. It compares against Wicket 10.12.0.

Most of an upgrade from Wicket 10 is in two steps: Java 21 and Jakarta Servlet 6.1, and the libraries that come with them. Wicket's own API changed in a few places, and an OpenRewrite recipe makes the mechanical changes for you.

To come from Wicket 8 or 9, migrate to Wicket 10 first, with the [migration guide to Wicket 10](https://github.com/apache/wicket/blob/wicket-10.x/migration-to-10.md).

## Requirements

|  | Wicket 10 | Wicket 11 |
|---|---|---|
| Java | 17 | 21 |
| Jakarta Servlet | 6.0 | 6.1, for example Jetty 12.1 or Tomcat 11 |
| CDI (`wicket-cdi`) | 4.0, Weld 5 | 4.1, Weld 6 |
| Spring (`wicket-spring`) | 6.2 | 7.0 |
| Hibernate Validator (`wicket-bean-validation`) | 8.0 | 9.1 |
| Jackson (`JsonRequestLogger` in `wicket-extensions`) | 2 (`com.fasterxml.jackson`) | 3 (`tools.jackson`) |
| JUnit (through `wicket-tester`) | 5 | 6 |

Wicket 11 is built against these versions. Upgrade the container and the libraries first, then Wicket.

## Automatic migration

The OpenRewrite recipe `org.apache.wicket.MigrateToWicket11`, in the `wicket-migration` module, makes the mechanical changes. Run it on your project:

```
mvn -U org.openrewrite.maven:rewrite-maven-plugin:run \
  -Drewrite.recipeArtifactCoordinates=org.apache.wicket:wicket-migration:11.0.0 \
  -Drewrite.activeRecipes=org.apache.wicket.MigrateToWicket11
```

The recipe:

- moves the project to Java 21, with the `UpgradeToJava21` recipe of OpenRewrite;
- changes the version of the `org.apache.wicket` dependencies to 11;
- moves `ICrypt`, `ICryptFactory`, `NoCrypt` and `NoCryptFactory` from `org.apache.wicket.util.crypt` to `org.apache.wicket.core.util.crypt`;
- renames `SignInPanel` to `UsernamePasswordPanel` and `SignInPage` to `UsernamePasswordPage`;
- moves `wicket-metrics` to the groupId `org.apache.wicket.experimental.wicket11`.

Everything else in this guide needs a decision or a change by hand.

## Removed without a replacement

### `Include`

`Include` fetched a URL and wrote the response into the page as it was. There is nothing to migrate to: compose pages with panels, borders and markup inheritance instead. The component was deprecated in 8.19.0, 9.24.0 and 10.11.0.

### Remember me: `IAuthenticationStrategy`

Removed:

- `IAuthenticationStrategy`, `DefaultAuthenticationStrategy` and `NoOpAuthenticationStrategy`, with their packages `org.apache.wicket.authentication` and `org.apache.wicket.authentication.strategy`;
- `SecuritySettings#getAuthenticationStrategy()` and `#setAuthenticationStrategy()`;
- in `wicket-auth-roles`, the remember-me support of the sign-in panel.

The default strategy stored the user name and the password in a cookie. If your application needs a login that survives the session, implement it yourself with a random, revocable token per device. All of this API was deprecated in 8.19.0, 9.24.0 and 10.11.0.

`SignInPanel` and `SignInPage` are now `UsernamePasswordPanel` and `UsernamePasswordPage`, and the recipe renames them. The package, the member names, the component id `signInForm`, the resource key `signInFailed` and the translations stay the same. `getRememberMe()`, `setRememberMe()`, `onSignInRemembered()` and the constructor `SignInPanel(String, boolean)` have no equivalent: remove the calls. `UsernamePasswordPage(PageParameters)` passes the parameters on to `WebPage`, which `SignInPage` did not.

Wicket 11 does not clear the `LoggedIn` cookie a Wicket 10 application may have set. It expires within thirty days.

## Encryption

Wicket 10 had two unrelated encryption APIs: `ICrypt` for URLs and the remember-me cookie, and `ICrypter` for the page store. Wicket 11 has one, in `org.apache.wicket.core.util.crypt`, and all of its encryption is authenticated.

| Wicket 10 | Wicket 11 |
|---|---|
| `org.apache.wicket.util.crypt.ICrypt`, `ICryptFactory`, `NoCrypt`, `NoCryptFactory` | The same names in `org.apache.wicket.core.util.crypt`. The recipe moves them |
| `SunJceCrypt`, `AbstractCrypt`, `CryptFactoryCachingDecorator`, `AESCrypt`, `AbstractJceCrypt` | A crypt scheme: `AesGcmCryptScheme` (AES-256-GCM, the default) or `AesGcmSivCryptScheme` (AES-256-GCM-SIV, needs Bouncy Castle), set with `SecuritySettings#setCryptScheme()` |
| `KeyInSessionSunJceCryptFactory`, `AbstractKeyInSessionCryptFactory` | `KeyInSessionCryptFactory`, a key per session, the default. `ApplicationKeyCryptFactory` uses one key for the whole application |
| `ICrypter`, `DefaultCrypter`, `GCMSIVCrypter`, `StoreSettings#setCrypter()`, `CryptingPageStore#newCrypter()` | The page store encrypts with the crypt scheme of `SecuritySettings` |
| `SecuritySettings#setCryptFactory(org.apache.wicket.util.crypt.ICryptFactory)` | `SecuritySettings#setCryptFactory(org.apache.wicket.core.util.crypt.ICryptFactory)` |
| `CryptoMapper#getCrypt()` returns `org.apache.wicket.util.crypt.ICrypt` | Returns `org.apache.wicket.core.util.crypt.ICrypt` |

To migrate:

- Remove the configuration of the removed classes. The defaults need no configuration.
- To choose a scheme, call `getSecuritySettings().setCryptScheme(...)` in `init()`.
- An implementation of your own of `ICrypt` implements `encrypt(byte[], byte[])`, `decrypt(byte[], byte[])` and `encryptDeterministic(byte[], byte[])`. The second argument is associated data, authenticated but not encrypted, and may be `null`. `decrypt` returns `null` for anything it cannot decrypt and verify. `encryptUrlSafe()` and `decryptUrlSafe()` are default methods now.
- An implementation of your own of `ICrypter` becomes an `ICryptScheme`, or better, goes: the page store uses the configured scheme.

Wicket 11 cannot decrypt what Wicket 10 encrypted:

- **The encrypted page store** (`StoreSettings#setEncrypted(true)`): pages stored by Wicket 10 are not found after the upgrade. A user with such a page open gets the page-expired page, as after a restart.
- **Encrypted URLs** (`CryptoMapper`): a URL encrypted by Wicket 10 no longer resolves. With the default key per session, such a URL did not outlive its session anyway.
- **Your own data**, encrypted with Wicket's crypt classes and stored: decrypt it with Wicket 10 and encrypt it again with Wicket 11.

Every ciphertext now starts with a byte that names its scheme. To move to another scheme later without losing data, accept the old scheme next to the new one with `SecuritySettings#setWhitelistedCryptSchemes()` until the data is rewritten.

## `LoadableDetachableModel#detach()` is final

A subclass of `LoadableDetachableModel` that overrides `detach()` no longer compiles. Move the body of the override:

- to `onDetachAlways()`, and drop the call to `super.detach()`. This keeps the behaviour exactly: it runs on every detach, also when the model was not attached;
- or to `onDetach()`, if it only has to run when the model was attached.

The new `onDetach(T object)` receives the loaded object before it is discarded, so a subclass no longer has to keep its own reference to it. The default `onDetach()` calls it, so an override of `onDetach()` that does not call `super` skips it. Compiled subclasses keep running: the change is binary compatible.

## Content Security Policy

`CSPRequestCycleListener` is gone. A `WebPage` writes the CSP headers itself, from `configureResponse()`.

| Wicket 10 | Wicket 11 |
|---|---|
| `setProtectedFilter(Predicate<IRequestHandler>)`, default: every `RenderPageRequestHandler` | `setProtectedFilter(Predicate<WebPage>)`, default: every `WebPage` |
| `protected boolean mustProtectRequest(IRequestHandler)` | `public boolean mustProtect(WebPage)` |
| `CSPHeaderWriter#write(WebResponse, IRequestHandler)` | `CSPHeaderWriter#write(WebResponse, RequestCycle)` |

To migrate:

- Rewrite a protected filter to test the page instead of the request handler. A lambda taking an `IRequestHandler` no longer compiles.
- Check overrides of `WebPage#configureResponse()`: one that does not call `super` now leaves out the CSP headers.

## `IRequestHandlerDelegate.unwrap()`

Wicket 10.10.0 added the static `IRequestHandlerDelegate.unwrap(IRequestHandler)`. Wicket 11.0.0 does not have it. If you call it, use a loop of your own until it returns:

```
while (handler instanceof IRequestHandlerDelegate delegate)
{
	handler = delegate.getDelegateHandler();
}
```

## Text fields write `required`, `placeholder` and `pattern`

In Wicket 10 only the `HTML5Attributes` behavior wrote these attributes. In Wicket 11 `AbstractTextComponent` (`TextField`, `TextArea` and their subclasses) always writes:

- `required="required"` when the component is required;
- `placeholder` with the label, when the component has a label. This replaces a `placeholder` in your markup;
- `pattern` with the pattern of a `PatternValidator`.

A `Button` whose `getDefaultFormProcessing()` returns `false` gets `formnovalidate`.

When a form is submitted without Ajax, by a `Button`, a `SubmitLink` or the Enter key, the browser now checks required fields and patterns first. An empty required field or a value that does not match stops the submit in the browser, with the browser's own message, so the request never reaches Wicket and your feedback panel shows nothing. Ajax submits (`AjaxButton`, `AjaxSubmitLink`) are not affected: the browser does not validate them, and Wicket's validation and messages work as before. To keep Wicket's messages for a form submitted without Ajax, put `novalidate` on the `<form>` tag. To keep a placeholder from your markup, or to leave out an attribute, remove it in an override of `onComponentTag()` after calling `super`, or set it again there.

`HTML5Attributes#onButton()` is removed.

## `AjaxFormComponentUpdatingBehavior` on a `FormComponentPanel`

The behavior now also processes the form components inside a `FormComponentPanel`, so the model of the panel is up to date when `onUpdate()` runs. A `Palette` or a `DateTimeField` takes the behavior directly now: you no longer have to attach it to an inner component and call `processInput()` yourself. Processing the inner components makes the data of those components serialized with the page. To go back to the behaviour of Wicket 10, override `updateInnerComponents()` to return `false`.

## Component ids and markup ids

A component id and a markup id may only contain letters, digits, `_`, `-` and `.`. Wicket 10.12.0 only rejected quotes, backslashes, `{`, `}`, `<`, `>`, `;`, `&` and control characters, and `(`, `)`, `[` and `]` in a markup id. An id with another character, such as a space, `#`, `@`, `/` or `+`, now throws an exception in the constructor of its component, in `setMarkupId()`, or when markup with such an `id` attribute is read. A custom `IMarkupIdGenerator` has to keep to the same characters.

A component id used as a property expression by a `CompoundPropertyModel`, such as `address.lines[0]` or `getName()`, needs `(`, `)`, `[` or `]`, which Wicket 10.12.0 allowed. Allow them with `getMarkupSettings().setPropertyExpressionIdsAllowed(true)`, or bind the component with a `PropertyModel` instead.

## Role annotations (`wicket-auth-roles`)

The five annotations now follow one rule: an annotation on a class replaces the annotation of the same kind on its package, and rules on the same level are combined with AND.

- `@AuthorizeAction` and `@AuthorizeActions` now take the package annotation into account, per action. `@AuthorizeActions` can be put on a package.
- `@AuthorizeResource` on a class replaces the one on its package, instead of being combined with it.
- `@AuthorizeInstantiations` takes part in the same rule, and can be put on a package.

The annotations are `@Inherited`: an annotation on a superclass in another package counts as an annotation on the class, and so overrides the annotation of the class's own package. Check the pages and components in an annotated package whose superclass is annotated.

## `JsonRequestLogger` and Jackson 3

`JsonRequestLogger` uses Jackson 3. `getMapper()` returns a `tools.jackson.databind.ObjectMapper`. Jackson is an optional dependency of `wicket-extensions`, as before: if you use the logger, depend on `tools.jackson.core:jackson-databind` instead of `com.fasterxml.jackson.core:jackson-databind`.

## `wicket-metrics`

`wicket-metrics` is published under the groupId `org.apache.wicket.experimental.wicket11`. Change the groupId from `org.apache.wicket.experimental.wicket10`, or let the recipe do it.

## `XsltTransformer`

`XsltTransformer` now transforms with `FEATURE_SECURE_PROCESSING`, as `XSLTResourceStream` already did. External entities and external DTDs in the transformed output are no longer resolved.

## Uploads to a resource (`FileUploadToResourceField`)

Pull request [#1671](https://github.com/apache/wicket/pull/1671), issues [#1670](https://github.com/apache/wicket/issues/1670) and [#1669](https://github.com/apache/wicket/issues/1669). All classes are in `org.apache.wicket.markup.html.form.upload.resource`. None of these changes is mechanical, so there is no OpenRewrite recipe for them.

Each stored file now has a name chosen by the file manager, so that files of the same client name no longer overwrite each other. That name travels through the browser back to the field, which is why the file manager, the resource and `UploadInfo` all gained a file name.

### Who has to change something

You have nothing to do if you use `FileUploadToResourceField` with the default `FileUploadResourceReference`, and reach the uploaded files only through `UploadInfo#getFile()`.

You do have to act if you:

- implement `IUploadsFileManager`;
- find files stored by `FolderUploadsFileManager` by their client file name;
- extend `AbstractFileUploadResource` or `FileUploadResourceReference`;
- construct `UploadInfo` yourself;
- rely on `UploadInfo#equals()`, or on what the browser-side callbacks receive.

### `IUploadsFileManager`

Before:

```
void save(FileUpload fileItem, String uploadFieldId);

File getFile(String uploadFieldId, String clientFileName);
```

After:

```
// new, @since 11.0.0
default String store(FileUpload fileItem, String uploadFieldId)
{
	save(fileItem, uploadFieldId);
	return fileItem.getClientFileName();
}

@Deprecated(since = "11.0.0", forRemoval = true)
default void save(FileUpload fileItem, String uploadFieldId)
{
	throw new UnsupportedOperationException(...);
}

File getFile(String uploadFieldId, String fileName);
```

To migrate, implement `store()` instead of `save()`:

- Store the file under a name of your own choice and return that name. It must be unique among the files of the upload field.
- `getFile()` then receives that name.
- The name goes to the browser and comes back from it, so it must not reveal anything the user is not supposed to know.
- Since the browser can change the name, `getFile()` must never resolve it to a file of another upload field.

An existing implementation of `save()` still compiles, with a removal warning, and keeps working unchanged. The default `store()` calls it and returns the client file name, which means files of the same name still overwrite each other until you implement `store()`.

Watch out:

- `save()` used to be abstract, and the compiler made you implement it. Now it has a default, so an implementation that overrides neither method compiles. At its first upload it fails with an `UnsupportedOperationException` that says to implement `store()`.
- Wicket no longer calls `save()`. If your own code calls it, call `store()` instead. On a manager that implements only `store()`, the deprecated `save()` throws an `UnsupportedOperationException`. `FolderUploadsFileManager` still implements both.

### `FolderUploadsFileManager`

|  | Before | After |
|---|---|---|
| Stores with | `save()` | `store()`; the deprecated `save()` still works as before |
| File on disk | `<folder>/<uploadFieldId>/<client file name>` | `<folder>/<uploadFieldId>/<random UUID>` |
| `getFile(uploadFieldId, name)` | `name` is the client file name | `name` is the stored name |

To migrate, find the files with `UploadInfo#getFile()` or `UploadInfo#getFileName()`, not by their client file name. Files stored before the upgrade keep their client file name on disk, and `getFile(uploadFieldId, clientFileName)` still finds them. The checks against path traversal are unchanged.

### `AbstractFileUploadResource`

Before:

```
protected void saveFiles(List<FileUpload> fileItems, String uploadId)

protected void prepareResponse(ResourceResponse resourceResponse, ServletWebRequest webRequest,
	List<FileUpload> fileItems)

protected abstract String generateJsonResponse(ResourceResponse resourceResponse,
	ServletWebRequest webRequest, List<FileUpload> files);
```

After:

```
protected List<String> saveFiles(List<FileUpload> fileItems, String uploadId)

protected void prepareResponse(ResourceResponse resourceResponse, ServletWebRequest webRequest,
	List<FileUpload> fileItems, List<String> fileNames)

protected abstract String generateJsonResponse(ResourceResponse resourceResponse,
	ServletWebRequest webRequest, List<FileUpload> files, List<String> fileNames);
```

`fileNames` holds the stored name of each file, in the order of the files. There are no deprecated overloads with the old signatures, on purpose: these methods are hooks that the resource calls, so an override of an old signature would compile and then never be called. With `@Override` it now fails to compile, which tells you to migrate.

To migrate:

- Add the `List<String> fileNames` parameter to your overrides.
- In `generateJsonResponse()`, write each name into the JSON of its file as `fileName`.
- An override of `saveFiles()` returns the names that `IUploadsFileManager#store()` returned.

### `FileUploadResourceReference`

Before:

```
protected void generateFileInfo(JSONObject fileJson, FileUpload fileItem)
```

After:

```
protected void generateFileInfo(JSONObject fileJson, FileUpload fileItem, String fileName)
```

The JSON of each file gets `fileName` next to `clientFileName`, `size` and `contentType`. To migrate, add the parameter to your override, and keep calling `super` or put `fileName` in yourself.

### `FileUploadToResourceField.UploadInfo`

|  | Before | After |
|---|---|---|
| Constructor | `UploadInfo(String clientFileName, String contentType)` | `UploadInfo(String fileName, String clientFileName, String contentType)`. The constructor of Wicket 10.12.0 is removed: pass the client file name twice to keep its behaviour. `UploadInfo(String clientFileName, long size, String contentType)` stays deprecated, as in Wicket 10.12.0 |
| Stored name | None | `getFileName()` |
| `equals()` and `hashCode()` | By client file name | By stored name: two files of the same client name are no longer equal |
| `fromJson()` | Reads `clientFileName` and `contentType` | Also reads `fileName`, and falls back to `clientFileName` when it is missing, as in the answer of a resource written for Wicket 10 |

### `FileUploadToResourceField`: browser side

|  | Before | After |
|---|---|---|
| `getClientBeforeSendCallBack()` | Called by `jQuery.ajax` with its `jqXHR` and `settings`. The return value was ignored | Called with the plain `XMLHttpRequest` of the upload, after `open()` and before `send()`. Returning `false` keeps the upload from being sent and calls `onUploadCanceled()` |
| `errorMessage` given to `getClientSideUploadErrorCallBack()` | A resource key or an HTTP status text | Only keys: `uploadTooLarge`, `uploadSingleFileTooLarge`, `uploadTooManyFiles`, `wicket.no.files.selected`, `uploadFailed`, `uploadConnectionLost` |

To migrate:

- In a before-send callback, use only the API of `XMLHttpRequest`, not jQuery's `done()`, `fail()` or `always()`. A callback that returns `false` now cancels the upload.
- An error callback gets a key, not a text to show.
