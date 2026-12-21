#!/bin/bash
# Regenerate java-time-zone-shim.jar from a pinned desugar_jdk_libs artifact.
# The shim only contains the java.time.zone classes that android.jar lacks, so
# R8 can resolve kotlinx-datetime's JvmTimeZone.toString() -> ZoneRulesProvider.getVersions()
# call without adding -dontwarn or downgrading the library. compileOnly keeps it
# out of the APK; runtime behavior is unchanged.
set -euo pipefail
VERSION="2.1.5"
CLASSES=(
  "java/time/zone/Ser.class"
  "java/time/zone/TzdbZoneRulesProvider.class"
  'java/time/zone/ZoneOffsetTransitionRule$1.class'
  'java/time/zone/ZoneRulesProvider$1.class'
  'java/time/zone/ZoneRulesProvider$TimeZoneRulesProvider.class'
  "java/time/zone/ZoneRulesProvider.class"
)
HERE="$(cd "$(dirname "$0")" && pwd)"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
JAR="$TMP/desugar.jar"
curl -fsSL --retry 3 \
  "https://dl.google.com/dl/android/maven2/com/android/tools/desugar_jdk_libs/$VERSION/desugar_jdk_libs-$VERSION.jar" \
  -o "$JAR"
cd "$TMP"
for c in "${CLASSES[@]}"; do unzip -q "$JAR" "$c"; done
jar cf "$HERE/java-time-zone-shim.jar" java
echo "regenerated $HERE/java-time-zone-shim.jar"
