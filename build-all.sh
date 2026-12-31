#!/usr/bin/env bash
# Build every maintained Villager Full Trades module and copy the jars into dist/.
set -u
ROOT="$(cd "$(dirname "$0")" && pwd)"
JDK25="${VFT_JDK25:-/f/soft/unzip/jdk25/jdk-25.0.5.1+2}"
JDK8="${VFT_JDK8:-/d/soft/install/JDK8}"
GRADLE4="${VFT_GRADLE4:-/f/tools/gradle-4.10.3/bin/gradle}"
VERSION="1.5.0"
mkdir -p "$ROOT/dist"

build_fabric() {
  local dir="$1" name="$2"
  echo "==> $name"
  (cd "$dir" && JAVA_HOME="$JDK25" ./gradlew clean build --console=plain -q) || { echo "FAILED: $name"; return 1; }
  cp "$dir/build/libs/villagerfulltrades-$VERSION.jar" "$ROOT/dist/villagerfulltrades-$VERSION-$name.jar"
}

build_fabric "$ROOT" "mc26.3"
build_fabric "$ROOT/versions/26.2" "mc26.2"
build_fabric "$ROOT/versions/26.1" "mc26.1"
build_fabric "$ROOT/versions/1.21.11" "mc1.21.11"
build_fabric "$ROOT/versions/1.21.1" "mc1.21.1"
build_fabric "$ROOT/versions/1.20.4" "mc1.20.4-core"
build_fabric "$ROOT/versions/1.20.1" "mc1.20.1-core"
build_fabric "$ROOT/versions/1.16.5" "mc1.16.5-core"

echo "==> mc1.12.2-core"
(cd "$ROOT/versions/1.12.2" && JAVA_HOME="$JDK25" ./gradlew clean compileJava reobfJar --console=plain -q) && \
  cp "$ROOT/versions/1.12.2/build/libs/villagerfulltrades-$VERSION.jar" "$ROOT/dist/villagerfulltrades-$VERSION-mc1.12.2-core.jar"

echo "==> mc1.8.9-core"
(cd "$ROOT/versions/1.8.9" && JAVA_HOME="$JDK8" "$GRADLE4" clean build --no-daemon --console=plain -q) && \
  cp "$ROOT/versions/1.8.9/build/libs/villagerfulltrades-$VERSION.jar" "$ROOT/dist/villagerfulltrades-$VERSION-mc1.8.9-core.jar"

echo "Done. 1.8.2 is not built (legacy ForgeGradle 1.2 download URL is retired)."
