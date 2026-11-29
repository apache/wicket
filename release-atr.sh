#!/bin/bash
#  Licensed to the Apache Software Foundation (ASF) under one or more
#  contributor license agreements.  See the NOTICE file distributed with
#  this work for additional information regarding copyright ownership.
#  The ASF licenses this file to You under the Apache License, Version 2.0
#  (the "License"); you may not use this file except in compliance with
#  the License.  You may obtain a copy of the License at
#
#      http://www.apache.org/licenses/LICENSE-2.0
#
#  Unless required by applicable law or agreed to in writing, software
#  distributed under the License is distributed on an "AS IS" BASIS,
#  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
#  See the License for the specific language governing permissions and
#  limitations under the License.

# Builds a release candidate like release.sh, but stages the distribution in Apache Trusted
# Releases (https://releases.apache.org) instead of dist.apache.org. ATR runs the vote and
# publishes the release; Nexus and git are handled here.

source "$(dirname "$0")/release-common.sh"

atr_url=https://releases.apache.org

function generate_promotion_script {
    echo "Generating release promotion script 'promote-$version.sh'"
read -r -d '' script <<- EOF
#!/bin/bash
set -e
echo "Promoting release $version

Actions about to be performed:
------------------------------

\$(cat \$0 | tail -n +14)

------------------------------------------"

read -p "Press enter to continue or CTRL-C to abort"

# release the Maven artifacts to Maven Central, after this the release can't be retracted

mvn org.sonatype.plugins:nexus-staging-maven-plugin:1.6.7:rc-release -DstagingRepositoryId=$stagingrepoid -DnexusUrl=https://repository.apache.org -DserverId=apache.releases.https -Ddescription="Release vote has passed"

# publish the release tag and remove the build branch from the ASF git repo

git push origin refs/tags/$tag
git push origin --delete refs/heads/$branch

# Renumber the next development iteration $next_version:

git checkout $GIT_BRANCH
mvn release:update-versions --batch-mode
mvn versions:set versions:commit -DnewVersion=$next_version
git add --all

echo "
Finish the release in ATR. ATR publishes it to downloads.apache.org, and sends
the announcement once Maven Central has the artifacts:

  $atr_url/finish/wicket/$version

Check the new versions and commit and push them to origin:

  git commit -m \"Start next development version\"
  git push
"
EOF

echo "$script" > promote-$version.sh
    chmod +x promote-$version.sh
    git add promote-$version.sh
}

function generate_rollback_script {
	echo "Generating release rollback script 'revert-$version.sh'"
read -r -d '' script <<- EOF
#!/bin/bash
set -e
echo -n "Reverting release $version

Actions about to be performed:
------------------------------

\$(cat \$0 | tail -n +15)

------------------------------------------
Press enter to continue or CTRL-C to abort"

read

# clean up local repository
git checkout $GIT_BRANCH
git branch -D $branch
git tag -d $tag
git tag -d $rc_tag

# remove the build branch from the ASF git repo, $rc_tag stays so the next candidate gets a new number
git push origin --delete refs/heads/$branch

# clean up staging maven repository
mvn org.sonatype.plugins:nexus-staging-maven-plugin:LATEST:rc-drop -DstagingRepositoryId=$stagingrepoid -DnexusUrl=https://repository.apache.org -DserverId=apache.releases.https -Ddescription="Release vote has failed"

# clean up remaining release files
find . -name "*.releaseBackup" -exec rm {} +
rm -f release.properties

echo "
Cancel the vote in ATR if it is still open. The candidate returns to compose, and
the next run of release-atr.sh uploads its files as a new revision of $version:

  $atr_url/vote/wicket/$version
"
EOF
echo "$script" > revert-$version.sh

	chmod +x revert-$version.sh
	git add revert-$version.sh
}

function atr_maven {
    mvn --batch-mode --non-recursive org.apache.tooling:atr-maven-plugin:$1 -Datr.version=$version "${@:2}"
}

configure_release

echo "Ensuring Apache Wicket $version exists in ATR"
atr_maven check-composing -Datr.createVersion=true || fail "
Apache Wicket $version can't be composed in ATR, check $atr_url/compose/wicket/$version

If the error above is about credentials, create a personal access token at $atr_url
and add it to your Maven settings as a server:

    <server>
      <id>apache.atr</id>
      <username>your ASF id</username>
      <password>your personal access token</password>
    </server>
"

build_release

generate_promotion_script
generate_rollback_script

echo "Copy and sign the source archives built by the apache-release profile"
mkdir -p target/dist
for format in zip tar.gz ; do
    cp target/checkout/target/apache-wicket-$version-source-release.$format target/dist/apache-wicket-$version.$format \
        || fail "The source archive apache-wicket-$version-source-release.$format was not built"
    gpg --armor --detach-sign --use-agent --sign target/dist/apache-wicket-$version.$format
    (cd target/dist && sha512sum apache-wicket-$version.$format > apache-wicket-$version.$format.sha512)
done
cp CHANGELOG* target/dist

create_binaries

generate_signatures_from_release
generate_announce_email
generate_announce_md

verify_signatures

echo "
The release candidate has been uploaded to ATR. Check the results of ATR's checks
and start the vote from:

    $atr_url/compose/wicket/$version

You can find the distribution in target/dist.


Failed release
--------------

To rollback a release due to a failed vote or some other complication use:

    $ ./revert-$version.sh

This will drop the Nexus staging repository and remove the build branch from
origin. The release candidate tag $rc_tag stays in origin, so the next attempt
becomes rc$(( rc_number + 1 )). Cancel the vote in ATR yourself.


Successful release
------------------

Congratulations on the successful release vote!

A Markdown file called wicket-$version-released.md has been generated. You can
use it to update the site with the release announcement.

To promote the release after a successful vote, run:

    $ ./promote-$version.sh

This will release the Nexus staging repository to Maven Central, push the
release tag $tag to origin and remove the build branch. Finish the release
in ATR afterwards, which publishes it and sends the announcement.

You can read this message at a later time using:

    $ cat release.txt

Happy voting!
" > release.txt

git add release.txt

stage_release_candidate

dist=$(pwd)/target/dist

echo "Uploading the release candidate to ATR"
pushd target/checkout
atr_maven upload \
    -Datr.files=$(ls -d $dist/* | grep -v /binaries$ | paste -sd,) \
    || fail "Unable to upload the source archives to ATR"
atr_maven upload -Datr.directory=binaries \
    -Datr.files=$(ls -d $dist/binaries/* | paste -sd,) \
    || fail "Unable to upload the binary archives to ATR"
popd

cat release.txt
