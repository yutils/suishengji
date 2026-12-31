#!/usr/bin/env bash
# Builds unit-tested release APKs + AAB and stages them into dist/.
# Note: does not commit or push anything to GitHub.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

# AGP 9.5+ / Gradle 9.9+ requires JDK 25 for the daemon toolchain
if [ -x "$LOCALAPPDATA/Programs/Android Studio/jbr/bin/java.exe" ]; then
    export JAVA_HOME="$LOCALAPPDATA/Programs/Android Studio/jbr"
fi

python scripts/verify-model-assets.py || python3 scripts/verify-model-assets.py

./gradlew.bat :app:testStoreDebugUnitTest :app:assembleStoreRelease :app:assemblePureRelease :app:bundleStoreRelease

mkdir -p dist
# Clean previous staged artifacts
rm -f dist/*.apk dist/*.aab dist/SHA256SUMS.txt

python scripts/stage-dist.py
python scripts/hash-dist.py
echo "Artifacts staged into $ROOT/dist"
