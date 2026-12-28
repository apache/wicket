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

# the npm packages are published last, once nothing else can be undone, so check before the first
# step that they can be: an npm account in @apache-wicket

npm_user=\$(npm whoami) || (echo "Log in to npm with an account that can publish to @apache-wicket: npm login" && exit 1)
npm org ls apache-wicket "\$npm_user" --json | grep -q "\"\$npm_user\"" || (echo "Unable to confirm that the npm account \$npm_user is a member of @apache-wicket" && exit 1)

# release the Maven artifacts to Maven Central, after this the release can't be retracted

MAVEN_OPTS="\${MAVEN_OPTS:+\$MAVEN_OPTS }$nexus_maven_opts" mvn $nexus_staging_plugin:rc-release -DstagingRepositoryId=$stagingrepoid -DnexusUrl=https://repository.apache.org -DserverId=apache.releases.https -Ddescription="Release vote has passed"

# publish the release tag and remove the build branch from the ASF git repo

git push origin refs/tags/$tag
git push origin --delete refs/heads/$branch

# Renumber the next development iteration $next_version:

git checkout $GIT_BRANCH
mvn release:update-versions --batch-mode
mvn versions:set versions:commit -DnewVersion=$next_version
node $npm_workspace/scripts/set-version.mjs $next_version $npm_example_locks
git add --all

echo "
Finish the release in ATR: publish it to downloads.apache.org, then choose
Announce, or Announce when ready while Maven Central doesn't have the artifacts
yet. ATR doesn't announce on its own.

  $atr_url/finish/wicket/$version

Once downloads.apache.org has the release, publish the npm packages of Wicket
Islands, exactly the tarballs the vote was on. This skips the packages that
were published already, so it can be run again:

  bash <(git show $branch:publish-npm-$version.sh)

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

# clean up staging maven repository
MAVEN_OPTS="\${MAVEN_OPTS:+\$MAVEN_OPTS }$nexus_maven_opts" mvn $nexus_staging_plugin:rc-drop -DstagingRepositoryId=$stagingrepoid -DnexusUrl=https://repository.apache.org -DserverId=apache.releases.https -Ddescription="Release vote has failed"

# clean up local repository, the build may have failed before a branch or tag existed
git checkout $GIT_BRANCH
git branch -D $branch || true
git tag -d $tag || true
git tag -d $rc_tag || true

# remove the build branch from the ASF git repo, $rc_tag stays so the next candidate gets a new number
git push origin --delete refs/heads/$branch || true


# clean up remaining release files
find . -name "*.releaseBackup" -exec rm {} +
rm -f release.properties

echo "
Cancel the vote in ATR if it is still open. The candidate returns to compose, and
the next run of release-atr.sh uploads its files as a new revision of $version:

  $atr_url/resolve/wicket/$version
"
EOF
echo "$script" > revert-$version.sh

	chmod +x revert-$version.sh
	git add revert-$version.sh
}

# Signs in to ATR with the personal access token, and keeps the API token for the calls that
# follow. ATR allows 10 sign-ins an hour, and an API token is valid for 30 minutes. The personal
# access token goes to curl on stdin, so it doesn't show up in the process list.
function atr_sign_in {
    local response
    response=$(printf '{"asfuid": "%s", "pat": "%s"}' "$ATR_USERNAME" "$ATR_TOKEN" \
        | curl --silent --show-error --fail-with-body --header "Content-Type: application/json" \
            --data @- "$atr_url/api/jwt/create") || { >&2 echo "$response"; return 1; }
    atr_jwt=$(echo "$response" | sed -n -e 's/.*"jwt" *: *"\([^"]*\)".*/\1/p' | grep .)
}

# Calls the ATR API at the path given first, signed in, with the remaining arguments for curl.
function atr_api {
    local path=$1 response
    shift
    response=$(curl --silent --show-error --fail-with-body \
        --header @<(printf 'Authorization: Bearer %s\n' "$atr_jwt") \
        "$@" "$atr_url/api/$path") || { >&2 echo "$response"; return 1; }
}

function read_atr_credentials {
    if [ -z "$ATR_USERNAME" ] ; then
        read -r -p "Your ASF id: " -e ATR_USERNAME
    fi
    if [ -z "$ATR_TOKEN" ] ; then
        read -r -s -p "Your ATR personal access token: " ATR_TOKEN
        echo
    fi
    atr_sign_in || fail "ATR refused to sign in $ATR_USERNAME, see its answer above.
Create a personal access token at $atr_url, and pass it in ATR_TOKEN or enter it
when asked. ATR allows 10 sign-ins an hour."
}

# Creates the release in ATR, or checks that the existing one is still being composed.
function atr_ensure_draft {
    local response status
    response=$(curl --silent --show-error --write-out '\n%{http_code}' \
        "$atr_url/api/release/get/wicket/$version") || return 1
    status=${response##*$'\n'}
    case $status in
        200)
            echo "$response" | grep -q '"phase": *"release_candidate_draft"' \
                || { >&2 echo "Apache Wicket $version is past compose in ATR: $atr_url/projects/wicket" ; return 1; }
            ;;
        404)
            printf '{"project": "wicket", "version": "%s"}' "$version" \
                | atr_api release/create --header "Content-Type: application/json" --data @-
            ;;
        *)
            >&2 echo "${response%$'\n'*}"
            return 1
            ;;
    esac
}

# Records the commit the archives are built from, which ATR needs to compare the source archives
# with git and to fill in the vote email.
function atr_record_commit {
    printf '{"project": "wicket", "version": "%s", "commit": "%s"}' "$version" "$1" \
        | atr_api release/commit --header "Content-Type: application/json" --data @-
}

# Records the closed Nexus staging repository of the candidate, which the vote email links to.
function atr_record_staging_repository {
    printf '{"project": "wicket", "version": "%s", "repositories": ["%s"]}' "$version" "$1" \
        | atr_api distribution/stage/repository --header "Content-Type: application/json" --data @-
}

# Uploads the file given to the release in ATR, under the path given second.
function atr_upload {
    echo "  $2"
    atr_api "release/store?project=wicket&version=$version&relpath=$2" \
        --header "Content-Type: application/octet-stream" --data-binary @"$1"
}

configure_release

read_atr_credentials

echo "Ensuring Apache Wicket $version is being composed in ATR"
atr_ensure_draft || fail "Unable to compose Apache Wicket $version in ATR, see $atr_url/compose/wicket/$version"

build_release

generate_promotion_script
generate_rollback_script

create_source_archives
cp CHANGELOG-$major_version.x target/dist || fail "Unable to copy CHANGELOG-$major_version.x"

create_binaries

create_npm_packages
generate_npm_publish_script "$(cd target/dist/npm && for file in * ; do
    echo "curl --fail --silent --show-error --remote-name https://downloads.apache.org/wicket/$version/npm/$file"
done)"

generate_signatures_from_release
generate_announce_email
generate_announce_md

verify_signatures

echo "
Check the results of ATR's checks on the release candidate, and start the vote
from:

    $atr_url/compose/wicket/$version

You can find the distribution in target/dist.


Failed release
--------------

To rollback a release due to a failed vote or some other complication use:

    $ ./revert-$version.sh

This will drop the Nexus staging repository and remove the build branch from
origin. The release candidate tag $rc_tag stays in origin, so the next attempt
becomes rc$(( rc_number + 1 )). Cancel the vote in ATR yourself:

    $atr_url/resolve/wicket/$version


Successful release
------------------

Congratulations on the successful release vote!

Resolve the vote in ATR first, which sends the result to the vote thread:

    $atr_url/resolve/wicket/$version

A Markdown file called wicket-$version-released.md has been generated. You can
use it to update the site with the release announcement.

To promote the release after a successful vote, run:

    $ ./promote-$version.sh

This will release the Nexus staging repository to Maven Central, push the
release tag $tag to origin and remove the build branch. Finish the release
in ATR afterwards: publish it, and choose Announce, or Announce when ready
while Maven Central doesn't have the artifacts yet. Then publish the npm
packages of Wicket Islands with publish-npm-$version.sh.

You can read this message at a later time using:

    $ cat release.txt

Happy voting!
" > release.txt

git add release.txt

stage_release_candidate

# the build took longer than the API token is valid
atr_sign_in || fail "ATR refused to sign in $ATR_USERNAME, see its answer above.
The candidate is staged in origin and Nexus, so don't run release-atr.sh again: upload
the files of target/dist on $atr_url/upload/wicket/$version instead, with
$(git rev-parse "$tag^{commit}") as the source commit, and record
https://repository.apache.org/content/repositories/$stagingrepoid on
$atr_url/distribution/stage/repository/wicket/$version."

echo "Recording the release commit in ATR"
release_commit=$(git rev-parse "$tag^{commit}")
atr_warnings=
atr_record_commit "$release_commit" || atr_warnings+="
WARNING: Unable to record the release commit in ATR. Enter $release_commit as the
source commit on $atr_url/upload/wicket/$version before you start the vote.
"

echo "Recording the staging repository in ATR"
staging_url=https://repository.apache.org/content/repositories/$stagingrepoid
atr_record_staging_repository "$staging_url" || atr_warnings+="
WARNING: Unable to record the staging repository in ATR, which the vote email links
to. Record $staging_url on
$atr_url/distribution/stage/repository/wicket/$version before you start the vote.
"

echo "Uploading the release candidate to ATR"
for file in target/dist/* target/dist/binaries/* target/dist/npm/* ; do
    [ -f "$file" ] || continue
    atr_upload "$file" "${file#target/dist/}" || fail "Unable to upload $file to ATR.

The candidate is staged in origin and Nexus, so don't run release-atr.sh again: that
would stage a new candidate. Upload the remaining files of target/dist on

    $atr_url/upload/wicket/$version
$atr_warnings"
done

cat release.txt
[ -z "$atr_warnings" ] || >&2 echo "$atr_warnings"
