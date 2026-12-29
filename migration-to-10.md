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
# Migration to Wicket 10

The main topic in Wicket 10 is the migration from Javax APIs to Jakarta APIs.

As a result Wicket upgraded its dependency of Spring Framework to 6.x which also led to requirement to use Java 17 for building and running Wicket applications.

## Automatic migration

Apache Wicket 10 provides automatic migration based on [OpenRewrite](https://docs.openrewrite.org/) ([WICKET-7029](https://issues.apache.org/jira/browse/WICKET-7029)). The recipe `org.apache.wicket.MigrateToWicket10`, in the `wicket-migration` module, makes the mechanical changes. Run it on your project:

```text
mvn -U org.openrewrite.maven:rewrite-maven-plugin:run \
  -Drewrite.recipeArtifactCoordinates=org.apache.wicket:wicket-migration:10.13.0 \
  -Drewrite.activeRecipes=org.apache.wicket.MigrateToWicket10
```

The recipe:

- moves the project to Java 17, with the `UpgradeToJava17` recipe of OpenRewrite;
- moves the project from the `javax` APIs to Jakarta, with the `JavaxMigrationToJakarta` recipe of OpenRewrite;
- changes the version of the `org.apache.wicket` dependencies to 10;
- adds `org.apache.wicket:wicket-tester` when the project uses `org.apache.wicket.util.tester`;
- moves `PushHeaderItem` to `org.apache.wicket.markup.head.http2` and removes the `wicket-http2` dependencies;
- moves `wicket-metrics` to the groupId `org.apache.wicket.experimental.wicket10`.

The recipe `org.apache.wicket.BestPractices` runs `MigrateToWicket10` and also replaces anonymous implementations of a functional interface, such as `IModel`, with lambdas. To have that done in the same run, activate it instead with `-Drewrite.activeRecipes=org.apache.wicket.BestPractices`.

## **Changes**

#### WicketTester and related classes have been extracted to wicket-tester Maven module [WICKET-7072](https://issues.apache.org/jira/browse/WICKET-7072)

TL;DR: Add *org.apache.wicket:wicket-tester* as a test dependency to your project and fix the imports in your project.

Until now WicketTester class was a member of the wicket-core module. But it depends on JUnit to do its job and this caused problems in JPMS (Java 9+ modules) because JPMS does not support optional dependencies like Maven/Gradle do. For this reason WicketTester and the other \*\*Tester classes have been extracted to a new Maven/JPMS module - ***wicket-tester***. Same is valid for WebSocketTester - it has been moved to ***wicket-web-socket-tester*** module,

#### wicket-http2 module have been merged to wicket-core module [WICKET-6887](https://issues.apache.org/jira/browse/WICKET-6887)

Since Wicket 10.0 requires Servlet 5.0+ the HTTP2 PushBuilder abstraction has been moved from wicket-experimental/wicket-http2/wicket-http2-servlet4 and wicket-http2-core to wicket-core module.

PushHeaderItem class has been moved to package *org.apache.wicket.markup.head.http2*.

#### Render MarkupContainer class name as an attribute [WICKET-6890](https://issues.apache.org/jira/browse/WICKET-6890)

When org.apache.wicket.settings.DebugSettings#isOutputMarkupContainerClassName() returns *true* then the MarkupContainer class name should be rendered as an attribute of the component tag instead of as an HTML comment because an HTML comment may break a CSS rule, e.g. by appearing between two sibling HTML elements.

For example:

With CSS rule like *p + p {color: red;}* then the text color of any paragraph that follows another paragraph will be red. But if an HTML comment appears between them then the rule won't apply.

#### ApplicationContextMock extends AbstractApplicationContext [WICKET-6893](https://issues.apache.org/jira/browse/WICKET-6893)

`ApplicationContextMock` now extends Spring's `AbstractApplicationContext`, so check a subclass of your own against the methods it inherits from there.

## **Dependencies**

#### Wicket 10 requires Java 17

#### Wicket 10 requires Servlet 5+

I.e. Jakarta APIs

#### Spring Framework to 6.x [WICKET-6940](https://issues.apache.org/jira/browse/WICKET-6940)

#### Guice to 7.x

Upgrade Guice to 7.0.0 [WICKET-7053](https://issues.apache.org/jira/browse/WICKET-7053)

#### Commons Fileupload to 2.x [WICKET-6915](https://issues.apache.org/jira/browse/WICKET-6915)

#### wicket-ioc no longer brings in cglib [WICKET-6913](https://issues.apache.org/jira/browse/WICKET-6913)

Wicket creates its injection proxies with ByteBuddy instead of cglib. `wicket-ioc`, and through it `wicket-spring` and `wicket-guice`, no longer depends on `cglib:cglib`: if your application uses cglib itself, declare it as a dependency of your own. The system property `wicket.ioc.useByteBuddy` no longer has any effect and can be removed.
