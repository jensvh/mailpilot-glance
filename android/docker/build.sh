#!/usr/bin/env bash
# Runs Gradle on a private copy of android/ and copies the results back to android/out/.
#
# Why a copy: Gradle on a Windows bind mount is slow and its file locks are unreliable. The copy
# lives in a named volume (/work), so incremental builds survive between runs.
#
#   docker run --rm -v "<repo>:/src" -v glance-gradle:/root/.gradle -v glance-work:/work \
#     glance-android glance-build :app:testDebugUnitTest
set -euo pipefail
slot="${GLANCE_SLOT:-main}"
mkdir -p /work/src
rsync -a --delete \
  --exclude '/android/out/' --exclude 'build/' --exclude '.gradle/' --exclude '.kotlin/' --exclude '.idea/' \
  --exclude '.git/' --exclude 'screens/' \
  /src/ /work/src/
cd /work/src/android
if [ ! -f gradlew ]; then gradle --console=plain wrapper --gradle-version 8.14.1; fi
chmod +x ./gradlew
status=0
./gradlew --console=plain "$@" || status=$?

out="/src/android/out/${slot}"
rm -rf "$out" && mkdir -p "$out"
[ -d app/build/reports ] && cp -r app/build/reports "$out/" || true
[ -d app/build/test-results ] && cp -r app/build/test-results "$out/" || true
[ -d app/build/outputs/apk ] && cp -r app/build/outputs/apk "$out/apk" || true
[ -d app/build/outputs/mapping ] && cp -r app/build/outputs/mapping "$out/mapping" || true
[ -d app/build/outputs/roborazzi ] && cp -r app/build/outputs/roborazzi "$out/screens" || true
# A new wrapper is copied back once, so it can be committed.
if [ ! -f /src/android/gradlew ]; then
  cp gradlew gradlew.bat /src/android/ && mkdir -p /src/android/gradle/wrapper \
    && cp gradle/wrapper/gradle-wrapper.jar gradle/wrapper/gradle-wrapper.properties /src/android/gradle/wrapper/
fi
exit $status
