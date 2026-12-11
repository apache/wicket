#!/bin/bash
set -e
echo -n "Reverting release 10.13.0

Actions about to be performed:
------------------------------

$(cat $0 | tail -n +15)

------------------------------------------
Press enter to continue or CTRL-C to abort"

read

# clean up staging maven repository
MAVEN_OPTS="${MAVEN_OPTS:+$MAVEN_OPTS }--add-opens java.base/java.util=ALL-UNNAMED --add-opens java.base/java.lang=ALL-UNNAMED --add-opens java.base/java.lang.reflect=ALL-UNNAMED --add-opens java.base/java.text=ALL-UNNAMED" mvn org.sonatype.plugins:nexus-staging-maven-plugin:1.7.0:rc-drop -DstagingRepositoryId=orgapachewicket-1287 -DnexusUrl=https://repository.apache.org -DserverId=apache.releases.https -Ddescription="Release vote has failed"

# clean up local repository, the build may have failed before a branch or tag existed
git checkout wicket-10.x
git branch -D build/wicket-10.13.0 || true
git tag -d rel/wicket-10.13.0 || true
git tag -d rc/wicket-10.13.0-rc1 || true

# remove the build branch from the ASF git repo, rc/wicket-10.13.0-rc1 stays so the next candidate gets a new number
git push origin --delete refs/heads/build/wicket-10.13.0 || true


# clean up remaining release files
find . -name "*.releaseBackup" -exec rm {} +
rm -f release.properties

echo "
Cancel the vote in ATR if it is still open. The candidate returns to compose, and
the next run of release-atr.sh uploads its files as a new revision of 10.13.0:

  https://releases.apache.org/resolve/wicket/10.13.0
"
