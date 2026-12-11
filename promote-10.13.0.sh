#!/bin/bash
set -e
echo "Promoting release 10.13.0

Actions about to be performed:
------------------------------

$(cat $0 | tail -n +14)

------------------------------------------"

read -p "Press enter to continue or CTRL-C to abort"

# release the Maven artifacts to Maven Central, after this the release can't be retracted

MAVEN_OPTS="${MAVEN_OPTS:+$MAVEN_OPTS }--add-opens java.base/java.util=ALL-UNNAMED --add-opens java.base/java.lang=ALL-UNNAMED --add-opens java.base/java.lang.reflect=ALL-UNNAMED --add-opens java.base/java.text=ALL-UNNAMED" mvn org.sonatype.plugins:nexus-staging-maven-plugin:1.7.0:rc-release -DstagingRepositoryId=orgapachewicket-1287 -DnexusUrl=https://repository.apache.org -DserverId=apache.releases.https -Ddescription="Release vote has passed"

# publish the release tag and remove the build branch from the ASF git repo

git push origin refs/tags/rel/wicket-10.13.0
git push origin --delete refs/heads/build/wicket-10.13.0

# Renumber the next development iteration 10.14.0-SNAPSHOT:

git checkout wicket-10.x
mvn release:update-versions --batch-mode
mvn versions:set versions:commit -DnewVersion=10.14.0-SNAPSHOT
git add --all

echo "
Finish the release in ATR: publish it to downloads.apache.org, then choose
Announce, or Announce when ready while Maven Central doesn't have the artifacts
yet. ATR doesn't announce on its own.

  https://releases.apache.org/finish/wicket/10.13.0

Check the new versions and commit and push them to origin:

  git commit -m \"Start next development version\"
  git push
"
