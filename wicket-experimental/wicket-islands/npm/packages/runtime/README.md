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

# @apache-wicket/islands

The framework-neutral client-side runtime of Wicket Islands. It mounts the island modules of a page, carries their calls to the server and applies the updates the server answers with. Applications use it through a framework adapter, such as `@apache-wicket/islands-angular`, `@apache-wicket/islands-react` or `@apache-wicket/islands-svelte`.

Wicket Islands embeds components of JavaScript frameworks in pages of
[Apache Wicket](https://wicket.apache.org), as client-side peers of Wicket components. It is
experimental: its API may still change between Wicket releases.

The packages are released with Wicket and have its version. Use the version of the
`wicket-islands` module the server runs, for this package and the other Wicket Islands packages
alike.

The Wicket Islands chapter of the
[Wicket reference guide](https://nightlies.apache.org/wicket/guide/12.x/single.html) describes
how to set up a frontend project and how to write islands.

## License

[Apache License, Version 2.0](https://www.apache.org/licenses/LICENSE-2.0)
