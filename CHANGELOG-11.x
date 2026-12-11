This file contains all changes done in releases for Apache Wicket 11.x.

=======================================================================

Release Notes - Wicket - Version 11.1.0

** Bug

    * [GH-1660] - The CSP report-uri is lost in development mode because strict() clears it
    * [GH-1661] - COOP and COEP exemptions compare with the context path, so page exemptions never match
    * [GH-1678] - Quickstart archetype: give slf4j-simple test scope
    * [GH-1690] - Quickstart: mvn jetty:run has no SLF4J back end after slf4j-simple moved to test scope
    * [GH-1723] - LICENSE does not cover the bundled jQuery, jQuery UI, QUnit and Mockjax
    * [GH-1724] - mvn verify installs Wicket artifacts into the user's local Maven repository
    * [GH-1752] - MigrateToWicket10 does not move wicket-metrics to the experimental.wicket10 groupId
    * [GH-1755] - MigrateToWicket10 on master does not move wicket-metrics to the experimental.wicket10 groupId
    * [GH-1757] - The generated promote script fails to release the staging repository on JDK 17 and later
    * [GH-1832] - A second build without clean fails in resources-optimizer-maven-plugin because minified files are minified again
    * [GH-1840] - User guide on wicket-11.x still says Wicket 10.x
    * [GH-1866] - PageParameters.hashCode is inconsistent with equals for named parameters in a different order
    * [GH-1884] - EmailTextField renders a pattern attribute that browsers reject as an invalid regular expression
    * [GH-1886] - A reversed PatternValidator renders a pattern attribute that rejects the input the validator accepts
    * [GH-1891] - Fix dark-mode table headers and phone-width overflow in the reference guide's CSS
    * [GH-1899] - Native WebSocket connection remains open when its target page has expired
    * [GH-1943] - PageVeilBehavior: Enter or Space pressed twice on a focused button sends two requests
    * [GH-1944] - PageVeilBehavior: a click on a button that leaves a field updating on change is lost
    * [GH-1947] - Stop the autocomplete from accumulating request parameters while typing
    * [GH-1962] - wicket-ajax-jquery.js binds a deprecated "unload" listener on window
    * [GH-2020] - Page template is broken for wicket-11
    * [GH-2026] - wicket-core does not export org.apache.wicket.markup.html.form.upload.resource
    * [GH-2090] - PopupCloseLink leaves a script-opened popup open under strict CSP
    * [GH-2093] - Palette writes the option id unescaped when escapeModelStrings is false

** New Feature

    * [GH-1942] - Ajax: publish a topic when a call waits in its channel's queue, and when a call is dropped without being sent

** Task

    * [GH-1720] - Stage release candidates in apache/wicket without the rel/ tag, then protect rel/ tags
    * [GH-1844] - Style the reference guide like wicket.apache.org and restore syntax highlighting
    * [GH-1846] - Evaluate font licenses across Wicket repositories
    * [GH-1932] - Style the wicket-11.x reference guide like wicket.apache.org
    * [GH-2041] - Release Wicket through Apache Trusted Releases (ATR)

** Other

    * [GH-2087] - ThumbnailImageResource skips IAuthorizationStrategy on wrapped resource and shares per-instance cache across requests

=======================================================================

Release Notes - Wicket - Version 11.0.0

** Bug

    * [WICKET-7107] - CSP Header not rendered when using RedirectPolicy.AUTO_REDIRECT
    * [WICKET-7182] - Wicket Autocomplete calls event on a non jquery object
    * [WICKET-7186] - wicket 10.9.0 / 10.9.1 leaks File Reaper threads
    * [WICKET-7189] - make partial page update creation pluggable.
    * [WICKET-7199] - Vulnerable dependencies need to be updated
    * [WICKET-7203] - wicket-extensions: Dependency on jackson-databind should be optional in module-info.java
    * [WICKET-7205] - CSP-Headers not set if RenderPageRequestHandler wrapped in more than one IRequestHandlerDelegates
    * [GH-1576] - BUG since 10.11.0: Wrong escaping in Button label,while getEscapeModelStrings=false
    * [GH-1582] - build fails on SignOut
    * [GH-1593] - Typo in WARN message
    * [GH-1616] - AsynchronousPageStoreTest.storeAsynchronousContextClosed never observes its own assertions
    * [GH-1620] - TrapFocusBehavior: Tab/Shift+Tab at trap boundary throws TypeError on wicket-10.x
    * [GH-1646] - Wicket.Event.remove does not remove a listener added for several event types
    * [GH-1647] - The WebSocket charts example calls jQuery.parseJSON, which jQuery 4 removed
    * [GH-1650] - AjaxButton triggering the submit event also submits the form in Firefox
    * [GH-1658] - The quickstart archetype's Start.java does not compile against Jetty 12
    * [GH-1659] - CrossOrigin.USE_CREDENTIALS renders user-credentials instead of use-credentials
    * [GH-1670] - problems with upload to resource
    * [GH-1678] - Quickstart archetype: give slf4j-simple test scope
    * [GH-1688] - WebSocket: Request wrappers break the Servlet header contract (case-sensitive lookup, single-use enumerations)
    * [GH-1721] - Fix the failures in release.sh found while releasing 9.25.0
    * [GH-1739] - MigrateToWicket11 leaves the org.apache.wicket dependencies at their Wicket 10 version
    * [GH-1749] - release.sh generates a wrong staging repository ID and a duplicated changelog

** New Feature

    * [WICKET-7169] - Make partHeaderSizeMax in AbstractFileUpload configurable
    * [WICKET-7190] - Unified cryptography API
    * [WICKET-7196] - Allow unescaped wicket:label tags
    * [GH-1492] - AjaxRequestHandler generation of PartialPageUpdate is not extensible
    * [GH-1583] - create a version of wicket ajax and all the other standard components that is jQuery independent.
    * [GH-1614] - Make LoadableDetachableModel#detach() final and add detach hooks that receive the attached object
    * [GH-1631] - Add Ajax veil behaviors that block the page, or a component, while a request runs
    * [GH-1669] - multiple file upload to resource + drag and drop files and upload to resource.

** Improvement

    * [WICKET-7135] - Work on deprecation warnings
    * [WICKET-7144] - Improve Ajax updates of form component panels
    * [WICKET-7172] - Support new CSP style, script directives
    * [WICKET-7176] - Bump up CDI API and Weld versions
    * [WICKET-7179] - add support for jQuery 4.0.0
    * [WICKET-7184] - Make <wicket:header-items/> HTML spec compliant
    * [WICKET-7187] - JavaScript header items: `module` for content, and import maps
    * [WICKET-7188] - Sign file upload resource constraints
    * [WICKET-7191] - Deprecate HTML5Attributes and move its logic to FormComponet hierarchy
    * [WICKET-7192] - restrict SourcesPage to resources of the page's own package
    * [WICKET-7195] - Add tag type="search" to those supported by TextField
    * [WICKET-7200] - Align class-vs-package resolution across the wicket-auth-roles annotations
    * [WICKET-7204] - Don't use INJECTION for ByteBuddy proxy creation

** Task

    * [WICKET-7193] - Deprecate and remove IAuthenticationStrategy
    * [WICKET-7194] - Deprecate and remove Include
    * [GH-1584] - Redundant japicmp exclusions need to removed
    * [GH-1699] - Include GitHub issues in the release notes built by build-changelog.sh
    * [GH-1708] - build-versions.py fails on Python 3 and misses the experimental modules

=======================================================================

