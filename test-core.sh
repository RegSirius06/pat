#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
rm -rf build/core-classes build/core-test-classes
mkdir -p build/core-classes build/core-test-classes
javac --release 21 -encoding UTF-8 -d build/core-classes src/main/java/pat/*.java
javac --release 21 -encoding UTF-8 -cp build/core-classes -d build/core-test-classes src/test/java/pat/*.java
for test in PatPresentationTests PatTests PatAssetsTests PatV2Tests PatValidationTests PatMotionTests PatRigTests PatVisualPlayerTests PatVisualTests PatObjectsTests PatAssemblyTests PatReleaseTests PatSceneTests PatIntegrationTests PatLayoutTests PatDocumentationTests; do
  java -Djava.awt.headless=true -cp build/core-classes:build/core-test-classes "pat.$test"
done
jar --create --file build/pat-core.jar --main-class pat.PatCli -C build/core-classes . -C . LICENSE -C . NOTICE
java -Djava.awt.headless=true -jar build/pat-core.jar validate src/main/resources src/test/resources
