---
layout: post
title: Apache Wicket 11.1.0 released
---
The Apache Wicket PMC is proud to announce Apache Wicket 11.1.0!

Apache Wicket is an open source Java component oriented web application
framework that powers thousands of web applications and web sites for
governments, stores, universities, cities, banks, email providers, and
more. You can find more about Apache Wicket at https://wicket.apache.org

This release marks another minor release of Wicket 11. We
use semantic versioning for the development of Wicket, and as such no
API breaks are present in this release compared to 11.0.0.

<OPTIONAL> New and noteworthy
<OPTIONAL> ------------------
<OPTIONAL>
Using this release
------------------

With Apache Maven update your dependency to (and don't forget to
update any other dependencies on Wicket projects to the same version):

{% highlight xml%}
<dependency>
    <groupId>org.apache.wicket</groupId>
    <artifactId>wicket-core</artifactId>
    <version>11.1.0</version>
</dependency>
{% endhighlight%}

Or download and build the distribution yourself, or use our
convenience binary package you can find here:

 * Download: http://wicket.apache.org/start/wicket-11.x.html#manually

<!--more-->

Upgrading from earlier versions
-------------------------------

If you upgrade from 11.y.z this release is a drop in replacement. If
you come from a version prior to 11.0.0, please read our Wicket 11
migration guide found at

 * http://s.apache.org/wicket11migrate

Have fun!

— The Wicket team


========================================================================

### This Release

#### CHANGELOG for 11.1.0:
    
##### Bug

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

##### New Feature

 * [GH-1942] - Ajax: publish a topic when a call waits in its channel's queue, and when a call is dropped without being sent

##### Task

 * [GH-1720] - Stage release candidates in apache/wicket without the rel/ tag, then protect rel/ tags
 * [GH-1844] - Style the reference guide like wicket.apache.org and restore syntax highlighting
 * [GH-1846] - Evaluate font licenses across Wicket repositories
 * [GH-1932] - Style the wicket-11.x reference guide like wicket.apache.org
 * [GH-2041] - Release Wicket through Apache Trusted Releases (ATR)

##### Other

 * [GH-2087] - ThumbnailImageResource skips IAuthorizationStrategy on wrapped resource and shares per-instance cache across requests
