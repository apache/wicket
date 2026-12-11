This file contains all changes done in releases for Apache Wicket 10.x.

=======================================================================

Release Notes - Wicket - Version 10.13.0

** Bug

    * [GH-1660] - The CSP report-uri is lost in development mode because strict() clears it
    * [GH-1661] - COOP and COEP exemptions compare with the context path, so page exemptions never match
    * [GH-1678] - Quickstart archetype: give slf4j-simple test scope
    * [GH-1723] - LICENSE does not cover the bundled jQuery, jQuery UI, QUnit and Mockjax
    * [GH-1724] - mvn verify installs Wicket artifacts into the user's local Maven repository
    * [GH-1738] - MigrateToWicket10 leaves the org.apache.wicket dependencies at their Wicket 9 version
    * [GH-1739] - MigrateToWicket11 leaves the org.apache.wicket dependencies at their Wicket 10 version
    * [GH-1749] - release.sh generates a wrong staging repository ID and a duplicated changelog
    * [GH-1752] - MigrateToWicket10 does not move wicket-metrics to the experimental.wicket10 groupId
    * [GH-1757] - The generated promote script fails to release the staging repository on JDK 17 and later
    * [GH-1832] - A second build without clean fails in resources-optimizer-maven-plugin because minified files are minified again
    * [GH-1866] - PageParameters.hashCode is inconsistent with equals for named parameters in a different order
    * [GH-1884] - EmailTextField renders a pattern attribute that browsers reject as an invalid regular expression
    * [GH-1886] - A reversed PatternValidator renders a pattern attribute that rejects the input the validator accepts
    * [GH-1891] - Fix dark-mode table headers and phone-width overflow in the reference guide's CSS
    * [GH-1899] - Native WebSocket connection remains open when its target page has expired
    * [GH-1947] - Stop the autocomplete from accumulating request parameters while typing
    * [GH-1962] - wicket-ajax-jquery.js binds a deprecated "unload" listener on window
    * [GH-2026] - wicket-core does not export org.apache.wicket.markup.html.form.upload.resource
    * [GH-2087] - ThumbnailImageResource skips IAuthorizationStrategy on wrapped resource and shares per-instance cache across requests
    * [GH-2090] - PopupCloseLink leaves a script-opened popup open under strict CSP
    * [GH-2093] - Palette writes the option id unescaped when escapeModelStrings is false

** New Feature

    * [GH-1894] - Provide a BOM that manages only the Wicket modules
    * [GH-1926] - Provide wicket-bom on the wicket-10.x line

** Task

    * [GH-1720] - Stage release candidates in apache/wicket without the rel/ tag, then protect rel/ tags
    * [GH-1844] - Style the reference guide like wicket.apache.org and restore syntax highlighting
    * [GH-1846] - Evaluate font licenses across Wicket repositories
    * [GH-1923] - Investigate intermittent CryptoMapperTest.pageInstanceDecryptMultipleCryptoMapper failure in CI
    * [GH-1931] - Style the wicket-10.x reference guide like wicket.apache.org
    * [GH-2041] - Release Wicket through Apache Trusted Releases (ATR)

=======================================================================

Release Notes - Wicket - Version 10.12.0

** Bug

    * [WICKET-7199] - Vulnerable dependencies need to be updated
    * [WICKET-7203] - wicket-extensions: Dependency on jackson-databind should be optional in module-info.java
    * [WICKET-7205] - CSP-Headers not set if RenderPageRequestHandler wrapped in more than one IRequestHandlerDelegates
    * [GH-1576] - BUG since 10.11.0: Wrong escaping in Button label,while getEscapeModelStrings=false
    * [GH-1618] - Palette "move up" broken since 10.9.0: moveUpHelper calls box.trigger('focus') on a plain DOM element
    * [GH-1620] - TrapFocusBehavior: Tab/Shift+Tab at trap boundary throws TypeError on wicket-10.x
    * [GH-1658] - The quickstart archetype's Start.java does not compile against Jetty 12
    * [GH-1659] - CrossOrigin.USE_CREDENTIALS renders user-credentials instead of use-credentials
    * [GH-1688] - WebSocket: Request wrappers break the Servlet header contract (case-sensitive lookup, single-use enumerations)

** Improvement

    * [WICKET-7204] - Don't use INJECTION for ByteBuddy proxy creation

** Task

    * [GH-1584] - Redundant japicmp exclusions need to removed
    * [GH-1699] - Include GitHub issues in the release notes built by build-changelog.sh
    * [GH-1708] - build-versions.py fails on Python 3 and misses the experimental modules

=======================================================================

Release Notes - Wicket - Version 10.11.0

** New Feature

    * [WICKET-7196] - Allow unescaped wicket:label tags

** Improvement

    * [WICKET-7192] - restrict SourcesPage to resources of the page's own package
    * [WICKET-7195] - Add tag type="search" to those supported by  TextField

** Task

    * [WICKET-7193] - Deprecate and remove IAuthenticationStrategy

=======================================================================

Release Notes - Wicket - Version 10.10.0

** Bug

    * [WICKET-7107] - CSP Header not rendered when using RedirectPolicy.AUTO_REDIRECT
    * [WICKET-7182] - Wicket Autocomplete calls event on a non jquery object
    * [WICKET-7186] - wicket 10.9.0 / 10.9.1 leaks File Reaper threads
    * [WICKET-7189] - make partial page update creation pluggable.

** Improvement

    * [WICKET-7184] - Make <wicket:header-items/> HTML spec compliant
    * [WICKET-7187] - JavaScript header items: `module` for content, and import maps
    * [WICKET-7188] - Sign file upload resource constraints

=======================================================================

Release Notes - Wicket - Version 10.9.1

** Bug

    * [WICKET-7179] - fix broken focus functionality

=======================================================================

Release Notes - Wicket - Version 10.9.0

** Bug

    * [WICKET-7174] - DefaultSecureRandomSupplier does not work for FIPS

** New Feature

    * [WICKET-7169] - Make partHeaderSizeMax in AbstractFileUpload configurable

** Improvement

    * [WICKET-7172] - Support new CSP style, script directives
    * [WICKET-7179] - add support for jQuery 4.0.0

=======================================================================

Release Notes - Wicket - Version 10.8.0

** Bug

    * [WICKET-7167] - Submited Form with wantSubmitOnParentFormSubmit false does not cascade process.
    * [WICKET-7170] - SpringInjector / AnnotProxyFieldValueFactory does not consider defaultCandidate

=======================================================================

Release Notes - Wicket - Version 10.7.0

** Improvement

    * [WICKET-7141] - Add hook method afterUpdateFormComponentModels() in Form process
    * [WICKET-7162] - avoid NPE when web socket upgrade request is done in a stateless context

** Wish

    * [WICKET-7142] - Allow public access for AbstractAjaxBehavior#getComponent()

=======================================================================

Release Notes - Wicket - Version 10.6.0

** Bug

    * [WICKET-7156] - wicket-ioc: dependency on objenesis is optional in pom but not in module-info
    * [WICKET-7159] - IFormValidator Skipped When Any Dependent Component is Disabled in Wicket 10.x

** Improvement

    * [WICKET-7154] - wicket multipart support is broken for tomcat 11.0.6
    * [WICKET-7157] - Coping Url fragment when we use copy constructor 

=======================================================================

Release Notes - Wicket - Version 10.5.0

** Bug

    * [WICKET-7147] - Paramter order of null checks incorrect
    * [WICKET-7148] - Removing Metadata from Application not possible
    * [WICKET-7150] - Cyclic dependency between wicket-native-websocket-core and wicket-native-websocket-javax modules

** New Feature

    * [WICKET-7152] - Extend RedirectRequestHandler for statusCodes 307 and 308

** Improvement

    * [WICKET-7134] - To refactor Form processing code
    * [WICKET-7149] - Add Integrity and CrossOrigin values to ResourceReference and related code
    * [WICKET-7151] - Misleading message when a Link component is added with wrong id
    * [WICKET-7153] - [Resources] modify RootMapper in order to allow to define a refferent ResourceReferenceMapper

=======================================================================

Release Notes - Wicket - Version 10.4.0

** Bug

    * [WICKET-7140] - Form submit triggered by pressing return in textareas

** Improvement

    * [WICKET-7137] - Make resource URL sanitization extendable
    * [WICKET-7138] - Support URL fragment with PageParameters class

** Task

    * [WICKET-7139] - Update OSGi imports for Wicket 9.x

=======================================================================

Release Notes - Wicket - Version 10.3.0

** Bug

    * [WICKET-3899] - IFormVisitorParticipant don't get tested when validating form validators dependent components
    * [WICKET-7024] - Wrong static resource urls when their generation is triggered by <wicket:link>
    * [WICKET-7124] - The quickstart archetype fails to build 
    * [WICKET-7125] - To use cdi-unit CreationalContext to inject beans in Wicket components during tests

** Improvement

    * [WICKET-7123] - Form.setDefaultButton() supports only one button per form hierarchy
    * [WICKET-7131] - Improve accessibility and screen reader support for auto-complete component
    * [WICKET-7133] - Ability move focus back to the autocomplete field when selecting an item using the Tab key

=======================================================================

Release Notes - Wicket - Version 10.2.0

** Bug

    * [WICKET-7117] - 2 tests that fail under some circumstances
    * [WICKET-7118] - Quickstart for 10.x doesn't start HTTPS
    * [WICKET-7119] - 5 unit tests are non-idempotent (passes in the first run but fails in subsequent runs in the same environment)

** Improvement

    * [WICKET-7112] - Expand error messages in Component class
    * [WICKET-7115] - Spelling corrections, and removal of non-breaking spaces. Some doc improvements
    * [WICKET-7116] - Spelling corrections, and consistent heading case
    * [WICKET-7120] - Improve Accessibility of AutoCompleteBehavior
    * [WICKET-7121] - Make it possible to disable the noisy logs by RequestCycle
    * [WICKET-7122] - Update Wicket-CDI bean archive descriptor to use Jakarta XML namespace

=======================================================================

Release Notes - Wicket - Version 10.1.0

** Bug

    * [WICKET-7102] - Error in LiveSessionsPage
    * [WICKET-7104] - wicket-autocomplete.min.js minified too aggressively
    * [WICKET-7111] - Greek Application i18n is broken due to wrong file name

** New Feature

    * [WICKET-7109] - Create a ready to use dropdown supporting grouping

** Improvement

    * [WICKET-7098] - [Websockets] malformed XML is generated if runtime exceptions happen during rendering phase of a web socket push request
    * [WICKET-7101] - auto-label is not automatically updated when related form component is updated.
    * [WICKET-7103] - Enhance ModalDialog API
    * [WICKET-7110] - Add stack trace of lock holding thread in CouldNotLockPageException

** Wish

    * [WICKET-7105] - Remove 'final' from AbstractPartialPageRequestHandler#add(Component...)

=======================================================================

Release Notes - Wicket - Version 10.0.0

** Sub-task

    * [WICKET-7089] - Set cookie SameSite only if the container supports it

** Bug

    * [WICKET-7081] - Open packages to expose resources to other modules 
    * [WICKET-7086] - Injecting Spring bean may cause ClassCastException
    * [WICKET-7087] - AjaxLazyLoadPanelTester not available in 10.0.0-M2
    * [WICKET-7090] - Files in release jars do not have a modification timestamp set
    * [WICKET-7091] - FilePageStore throws NPE
    * [WICKET-7096] - stylesheets referenced via automatic linking miss nonce attribute

** Improvement

    * [WICKET-7080] - [Events] make default events delivery machinery pluggable and roll usable annotation based one
    * [WICKET-7082] - Easier to work with polymorphic values inside IModel
    * [WICKET-7083] - Trigger client side validation when using SubmitLinks
    * [WICKET-7088] - Improve test reliability by resolving nondeterministic order of Set and Map
    * [WICKET-7093] - Add support for missing CSP directives
    * [WICKET-7094] - Make all CSP schemes configurable
    * [WICKET-7099] - Validate FormTester constructor parameter workingForm

** Task

    * [WICKET-7079] - Update the user guide with the new wicket-tester module
    * [WICKET-7100] - Update commons-fileupload2 to 2.0.0-M2

=======================================================================

Release Notes - Wicket - Version 10.0.0-M2

** Bug

    * [WICKET-7056] - HttpSessionStore#getAttribute called on invalidated session
    * [WICKET-7061] - When I move from 9.13.0->9.14.0, my importmaps fail to parse correctly due to presence of the CDATA wrapping.
    * [WICKET-7065] - TextFilteredPropertyColumn violates CSP
    * [WICKET-7067] - DefaultExceptionMapper should not set disableCaching for  WebSocketResponse
    * [WICKET-7070] - Quick start generated app has multiple errors
    * [WICKET-7071] - Problems when calling request.getInputStream() before executing WicketFilter
    * [WICKET-7072] - JUnit code in /src/main/java breaks JPMS support in Eclipse IDE
    * [WICKET-7074] - [AJAX] malformed XML is produced if an error is produced during AJAX rendering and a redirect is issued 
    * [WICKET-7076] - JavaScriptReferenceType newly created is not serializable
    * [WICKET-7077] - 2 spring web application contexts are created

** Improvement

    * [WICKET-7039] - Improve Accessibility of wicket-autocomplete.js
    * [WICKET-7060] - Minor improvements to wicket-examples
    * [WICKET-7063] - Convert all Application_*.properties to Application_*.utf8.properties
    * [WICKET-7066] - Add possibility to define type-Attribute of JavascriptHeaderItem as "module"
    * [WICKET-7068] - Current tree themes are not RTL friendly
    * [WICKET-7078] - CSP: inline JS in Choices and Selection of Palette

** Task

    * [WICKET-7064] - commons-fileupload2 dependency should be added back
    * [WICKET-7069] - assertTrue(equals()) in tests should be replaced with assertEquals
    * [WICKET-7073] - Update JQuery to 3.7.1

=======================================================================

Release Notes - Wicket - Version 10.0.0-M1

** Bug

    * [WICKET-6895] - Links to examples in documentation points to old version of 8x
    * [WICKET-6896] - AutoCompleteTextField re-opens dropdown item list after item has been selected
    * [WICKET-6897] - Javadoc build fails on fresh checkout of master or rel/wicket-9.3.0
    * [WICKET-6902] - Change of PartialPageUpdate order of onAfterResponse and writePriorityEvaluations makes IListener.onAfterResponde ignore prepended javascripts
    * [WICKET-6908] - Possible bug / edge case where page is not detached
    * [WICKET-6913] - Java 17 compatibility with cglib
    * [WICKET-6914] - Visibility change of "File Upload" via ajax causes "missing" form-data
    * [WICKET-6921] - MultipartFormComponentListener breaks on hidden components
    * [WICKET-6936] - FilePageStore fails on windows 
    * [WICKET-6944] - Memory leak in WicketEndpoint
    * [WICKET-6945] - MultipartFormComponentListener modifies enctype on invisible forms, leading to javascript errors
    * [WICKET-6947] - IndicatingAjaxButton does not work with Bootstrap 4
    * [WICKET-6953] - JavaScriptDeferHeaderResponse not working correctly for AJAX requests
    * [WICKET-6955] - Wicket uses unstable slf4j version
    * [WICKET-6965] - Memory leak in WicketEndpoint
    * [WICKET-6966] - IndexOutOfBounds in InSessionPageStore
    * [WICKET-6970] - Unnecessary string building in AssociatedMarkupSourcingStrategy
    * [WICKET-6971] - NullPointerException in ModificationWatcher
    * [WICKET-6974] - JavaxUpgradeHttpRequest returns an empty contextPath
    * [WICKET-6975] - Behavior.renderHead may be called multiple times
    * [WICKET-6981] - InSessionPageStore does not trigger flushSession
    * [WICKET-6988] - String.format used in JS generation leads to errors
    * [WICKET-6990] - DiskPageStore loses pages when container re-binds attributes
    * [WICKET-6996] - NotSerializableException near KeyInSessionSunJceCryptFactory
    * [WICKET-6999] - Missing Export-Package of packages with "internal" in name
    * [WICKET-7005] - ByteBuddy IllegalStateException: Cannot inject already loaded type
    * [WICKET-7007] - Code snippets for CSRF documentation fixing
    * [WICKET-7013] - IndexOutOfBoundsException in InSessionPageStore
    * [WICKET-7022] - JavaScriptStripper fails to detect regular expression correctly
    * [WICKET-7028] - CSP header not rendered when using RedirectPolicy.NEVER_REDIRECT
    * [WICKET-7034] - WebSocket.Closed event not fired when error occurred
    * [WICKET-7037] - [Ajax Download] cookie used to track download complete misses the SameSite attribute
    * [WICKET-7040] - find a different way to add CSP headers
    * [WICKET-7044] - Images in the Wicket 9.x reference guide are not displayed.
    * [WICKET-7052] - Interrupting a task should not be logged as an error
    * [WICKET-7054] - Tag <script> mus be wrapped in CDATA for 'type' values 'module' and 'importmap' 
    * [WICKET-7055] - AjaxEventBehavior onload event unstable

** New Feature

    * [WICKET-6886] - LambdaChoiceRenderer
    * [WICKET-7029] - Add migration recipes to Wicket 10
    * [WICKET-7033] - add support to uploading to a resource

** Improvement

    * [WICKET-6836] - Replace CGLib with ByteBuddy and/or Javassist
    * [WICKET-6889] - Provide specialization of SpringWebApplicationFactory that could load Spring configuration class
    * [WICKET-6890] - Render debug setting 'outputMarkupContainerClassName` as an attribute
    * [WICKET-6893] - Make ApplicationContextMock smarter by delegating to DefaultListableBeanFactory
    * [WICKET-6899] - Add setExceptionMapperProvider to Application
    * [WICKET-6901] - PropertyValidator improve configuration doc
    * [WICKET-6911] - wicket-spring throws an error when a spring bean uses ctor injection
    * [WICKET-6920] - Improve the examples to use the browser's light/dark mode
    * [WICKET-6924] - Allow image/avif in SecurePackageResourceGuard
    * [WICKET-6927] - Get rid of java.security.AccessController
    * [WICKET-6933] - Ease use of InSessionPageStore as persistent store
    * [WICKET-6943] - There should be ability to check if current session's locale is RTL
    * [WICKET-6946] - isVisibleInHierarchy/isEnabledInHierarchy broken by isVisible/isEnabled override
    * [WICKET-6949] - make AjaxDownloadBehavior more dynamic
    * [WICKET-6950] - wicket web-sockets implementation does not allow to configure/access web socket session on onOpen
    * [WICKET-6952] - Performance improvements for Strings.isEmpty
    * [WICKET-6958] - Allow to use Slf4j 1.7.x in OSGi runtime
    * [WICKET-6960] - Reduce allocations when encoding ComponentInfo
    * [WICKET-6963] - Use singletons for PanelMarkupSourcingStrategy
    * [WICKET-6964] - Do not allocate when escaping empty string
    * [WICKET-6967] - allow to send non-blocking web socket messages
    * [WICKET-6972] - Add Resource key to be logged on Warning in Localizer.java
    * [WICKET-6976] - Reduce allocations when writing synthetic closing tags
    * [WICKET-6977] - hashCode computations generate excessive garbage objects
    * [WICKET-6979] - Cut back slightly on some String instance creation in PageInfo and friends.
    * [WICKET-6982] - Unnecessary initialization of stateful pages in ListenerRequestHandler
    * [WICKET-6985] - Insufficient information logged by CheckingObjectOutputStream when delegation to Externalizable
    * [WICKET-6991] - ResourceAggregator is resizing the StringBuilder several times.
    * [WICKET-6992] - Reduce object creation and wasted memory in Url toString() methods
    * [WICKET-6994] - Make the servlet API a runtime provided dependency when using JPMS.
    * [WICKET-6998] - Bump slf4j-api to 2.0.0
    * [WICKET-7000] - ParseException ("Malformed tag") if <script> attribute 'type' is 'module' 
    * [WICKET-7002] - Application metadata access should not require synchronization
    * [WICKET-7003] -  The http RequestLogger is very expensive. #524 
    * [WICKET-7004] - Jetty config example contains security hazard
    * [WICKET-7008] -  LoadableDetachableModel.toString() should reflect the actual variable name
    * [WICKET-7009] - Upgrade Jackson dependency to 2.13.x
    * [WICKET-7011] - Improve usage of JUnit 5.x APIs
    * [WICKET-7014] - Use new API for forward compatibility with CDI 4
    * [WICKET-7016] - Support GCM-SIV for page store encryption
    * [WICKET-7017] - ListenerRequestHandler should not hide IndexOutOfBoundsException
    * [WICKET-7021] - Additional OSGi import fixes
    * [WICKET-7025] - Package private methods should be proxied by ByteBuddy
    * [WICKET-7030] - Add Convenience Methods in BaseWicketTester
    * [WICKET-7031] - Update to JQuery 3.6.4
    * [WICKET-7032] - Update the JS tests to use latest version of QUnit (2.x)
    * [WICKET-7035] - fileCountMax should be added to control the amount of files being uploaded
    * [WICKET-7038] - Add support for SameSite setting to CookieDefaults
    * [WICKET-7041] - Reduce allocations when rendering component headers
    * [WICKET-7042] - Improve sizing of StringResponse when writing scripts in PartialPageResponse
    * [WICKET-7045] - Avoid allocations in PageParameters.getNamedKeys
    * [WICKET-7046] - Avoid allocating StringResponse when no response filters are active
    * [WICKET-7047] - Improve initial buffer capacity for Strings.toMultilineMarkup
    * [WICKET-7051] - fileupload2 does not seem to have exceptions to distinguish bettween file too big and total size too big
    * [WICKET-7059] - [Serialization] make easier to avoid serialization for form request

** Task

    * [WICKET-6887] - Merge wicket-http2 into wicket-core
    * [WICKET-6903] - Replace maven-clirr-plugin with something newer
    * [WICKET-6904] - Make Apache Wicket fully supporting Java9+ module system
    * [WICKET-6906] - Wicket 10 remove deprecation
    * [WICKET-6907] - Upgrade Guice to 5.x
    * [WICKET-6915] - Update common-fileupload to 2.0
    * [WICKET-6916] - Simplify JMX with StandardMBean
    * [WICKET-6919] - Improve EnclosureContainer's javadoc to explain that it should not be used with <wicket:enclosure>
    * [WICKET-6925] - Deprecate AbstractWrapModel
    * [WICKET-6940] - Update Spring to 6.0.0
    * [WICKET-6942] - Replace usage of log4j 1.x in tests and wicket-examples with slf4j-simple
    * [WICKET-7010] - Stop bundling old JQuery versions
    * [WICKET-7027] - Remove component queueing
    * [WICKET-7053] - Update Guice to 7.x (javax -> jakarta)

=======================================================================

