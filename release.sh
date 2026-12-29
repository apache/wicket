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


source "$(dirname "$0")/release-common.sh"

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
# step that they can be: an npm account in @apache-wicket, and the tarballs the vote was on

npm_user=\$(npm whoami) || (echo "Log in to npm with an account that can publish to @apache-wicket: npm login" && exit 1)
npm org ls apache-wicket "\$npm_user" --json | grep -q "\"\$npm_user\"" || (echo "Unable to confirm that the npm account \$npm_user is a member of @apache-wicket" && exit 1)
npmdir=\$(mktemp -d)
svn export https://dist.apache.org/repos/dist/dev/wicket/$version/npm "\$npmdir/npm"
pushd "\$npmdir/npm"
sha512sum --check *.sha512
for tarball in *.tgz ; do
    gpg --verify "\$tarball.asc" "\$tarball"
done
popd
rm -rf "\$npmdir"

# release the Maven artifacts to Maven Central, after this the release can't be retracted

MAVEN_OPTS="\${MAVEN_OPTS:+\$MAVEN_OPTS }$nexus_maven_opts" mvn $nexus_staging_plugin:rc-release -DstagingRepositoryId=$stagingrepoid -DnexusUrl=https://repository.apache.org -DserverId=apache.releases.https -Ddescription="Release vote has passed"

# publish the release tag and remove the build branch from the ASF git repo

git push origin refs/tags/$tag
git push origin --delete refs/heads/$branch

# promote the source distribution by moving it from the staging area to the release area

svn mv https://dist.apache.org/repos/dist/dev/wicket/$version https://dist.apache.org/repos/dist/release/wicket -m "Upload release to the mirrors"

# Renumber the next development iteration $next_version:

git checkout $GIT_BRANCH
mvn release:update-versions --batch-mode
mvn versions:set versions:commit -DnewVersion=$next_version
node $npm_workspace/scripts/set-version.mjs $next_version $npm_example_locks
git add --all

# publish the npm packages of Wicket Islands, exactly the tarballs the vote was on

bash <(git show $branch:publish-npm-$version.sh) || echo "
Publishing the npm packages failed. The rest of the release is done: fix the
cause and publish them again with the command below, which skips the packages
that were published already.

  bash <(git show $branch:publish-npm-$version.sh)
"

echo "
Check the new versions and commit and push them to origin:

  git commit -m \"Start next development version\"
  git push

Remove the previous version of Wicket using this command:

  svn rm https://dist.apache.org/repos/dist/release/wicket/$previous_version -m \"Remove previous version from mirrors\"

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

# clean up staging dist area
svn rm https://dist.apache.org/repos/dist/dev/wicket/$version -m "Release vote has failed" || true


# clean up remaining release files
find . -name "*.releaseBackup" -exec rm {} +
rm -f release.properties

EOF
echo "$script" > revert-$version.sh

	chmod +x revert-$version.sh
	git add revert-$version.sh
}

function generate_release_vote_email {

    echo "Generating Vote email"

    echo "
This is a vote to release Apache Wicket $version

Please download the source distributions found in our staging area
linked below.

I have included the signatures for both the source archives. This vote
lasts for 72 hours minimum.

[ ] Yes, release Apache Wicket $version
[ ] No, don't release Apache Wicket $version, because ...

Distributions, changelog, keys and signatures can be found at:

    https://dist.apache.org/repos/dist/dev/wicket/$version

Staging repository:

    https://repository.apache.org/content/repositories/$stagingrepoid/

The npm packages of Wicket Islands are in the npm folder of the staging
area. After a successful vote, these tarballs are published to npm as
they are.

The binaries are available in the above link, as are a staging
repository for Maven. Typically the vote is on the source, but should
you find a problem with one of the binaries, please let me know, I can
re-roll them some way or the other.

Git repository data:

    Repository:  https://github.com/apache/wicket
    Branch:      $branch
    Tag:         $rc_tag
    Commit:      $(git rev-parse "$tag^{commit}")

" | tail -n+2 > release-vote.txt

    cat "$sigs" >> release-vote.txt
	git add release-vote.txt
}

configure_release
build_release

generate_promotion_script
generate_npm_publish_script "svn export --force https://dist.apache.org/repos/dist/release/wicket/$version/npm ."
generate_rollback_script

create_source_archives

create_binaries

create_npm_packages

echo "Uploading release to dist.apache.org"
pushd target/dist
svn mkdir https://dist.apache.org/repos/dist/dev/wicket/$version -m "Create $version release staging area"
svn co --force --depth=empty https://dist.apache.org/repos/dist/dev/wicket/$version .
cp ../../CHANGELOG* .
svn add *
svn commit -m "Upload wicket-$version to staging area"
popd

generate_signatures_from_release
generate_release_vote_email
generate_announce_email
generate_announce_md

verify_signatures

# Done with the tasks, now print out the next things the release manager
# needs to do

echo "
The release has been created. It is up to you to check if the release is up
to par, and perform the following commands yourself when you start the vote
to enable future development during the vote and after.

A vote email has been generated in release-vote.txt, you can copy/paste it using:

    cat release-vote.txt | pbcopy

You can find the distribution in target/dist.


Failed release
--------------

To rollback a release due to a failed vote or some other complication use:

    $ ./revert-$version.sh

This will clean up the artifacts from the staging areas, including Nexus,
dist.apache.org and the build branch in origin. The release candidate tag
$rc_tag stays in origin, so the next attempt becomes rc$(( rc_number + 1 )).


Successful release
------------------

Congratulations on the successful release vote!

Use the release-announce.txt as a starter for the release announcement:

    cat release-announce.txt | pbcopy

A Markdown file called wicket-$version-released.md has been also generated.
You can use it to update the site with the release announcement.

To promote the release after a successful vote, run:

    $ ./promote-$version.sh

This will promote the Nexus staging repository to Maven Central, and move
the release artifacts from the staging area to dist.apache.org. It will
also push the release tag $tag to origin and remove the build branch,
and, as its last step, publish the npm packages of Wicket Islands with
publish-npm-$version.sh

You can read this message at a later time using:

    $ cat release.txt

Happy voting!
" > release.txt

git add release.txt

stage_release_candidate

cat release.txt
