---
layout: post
title: Apache Wicket 10.13.0 (LTS) is released
description: Apache Wicket 10.13.0 is released. Wicket 10 is the long term support (LTS) version until Wicket 14, the next LTS version, comes out.
---
The Apache Wicket PMC is proud to announce Apache Wicket 10.13.0!

Apache Wicket is an open source Java component oriented web application
framework that powers thousands of web applications and web sites for
governments, stores, universities, cities, banks, email providers, and
more. You can find more about Apache Wicket at https://wicket.apache.org

This release marks another minor release of Wicket 10. We
use semantic versioning for the development of Wicket, and as such no
API breaks are present in this release compared to 10.0.0.

New and noteworthy
------------------

Wicket 10 is the long term support (LTS) version of Apache Wicket. As
part of our new release cadence we will support Wicket 10 until Wicket
14, the next LTS version, comes out. Read about the release cadence at

 * https://wicket.apache.org/news/2026/09/11/release-cadence.html

<OPTIONAL> * <the highlights of this release>
<OPTIONAL>
Using this release
------------------

With Apache Maven update your dependency to (and don't forget to
update any other dependencies on Wicket projects to the same version):

{% highlight xml%}
<dependency>
    <groupId>org.apache.wicket</groupId>
    <artifactId>wicket-core</artifactId>
    <version>10.13.0</version>
</dependency>
{% endhighlight%}

Or download and build the distribution yourself, or use our
convenience binary package you can find here:

 * Download: http://wicket.apache.org/start/wicket-10.x.html#manually

<!--more-->

Upgrading from earlier versions
-------------------------------

If you upgrade from 10.y.z this release is a drop in replacement. If
you come from a version prior to 10.0.0, please read our Wicket 10
migration guide found at

 * http://s.apache.org/wicket10migrate

Have fun!

— The Wicket team


========================================================================

### This Release

#### CHANGELOG for 10.13.0:
    
##### Bug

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

##### New Feature

 * [GH-1894] - Provide a BOM that manages only the Wicket modules
 * [GH-1926] - Provide wicket-bom on the wicket-10.x line

##### Task

 * [GH-1720] - Stage release candidates in apache/wicket without the rel/ tag, then protect rel/ tags
 * [GH-1844] - Style the reference guide like wicket.apache.org and restore syntax highlighting
 * [GH-1846] - Evaluate font licenses across Wicket repositories
 * [GH-1923] - Investigate intermittent CryptoMapperTest.pageInstanceDecryptMultipleCryptoMapper failure in CI
 * [GH-1931] - Style the wicket-10.x reference guide like wicket.apache.org
 * [GH-2041] - Release Wicket through Apache Trusted Releases (ATR)
