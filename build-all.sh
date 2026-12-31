#!/usr/bin/env bash
# Build every maintained Villager Full Trades module and copy the jars into dist/.
set -u
ROOT="$(cd "$(dirname "$0")" && pwd)"
JDK25="${VFT_JDK25:-/f/soft/unzip/jdk25/jdk-25.0.5.1+2}"
JDK8="${VFT_JDK8:-/d/soft/install/JDK8}"
JDK17="${VFT_JDK17:-/f/tools/jdk17/jdk-17.0.21.1+2}"
GRADLE4="${VFT_GRADLE4:-/f/tools/gradle-4.10.3/bin/gradle}"
GRADLE98="${VFT_GRADLE98:-/f/tools/gradle-9.8.0/bin/gradle}"
VERSION="1.7.0"
VERSION_26X="1.7.1"
mkdir -p "$ROOT/dist"

build_fabric() { # dir, dist-suffix, gradle-bin, version
  local dir="$1" name="$2" gradle="${3:-./gradlew}" ver="${4:-$VERSION}"
  echo "==> $name"
  (cd "$dir" && JAVA_HOME="$JDK25" "$gradle" clean build --console=plain -q) || { echo "FAILED: $name"; return 0; }
  cp "$dir/build/libs/villagerfulltrades-$ver.jar" "$ROOT/dist/villagerfulltrades-$ver-$name.jar"
}

# Full-feature Fabric builds (Gradle 9.7.1 wrapper)
build_fabric "$ROOT" "mc26.3" ./gradlew "$VERSION_26X"
for v in 26.2 26.1; do build_fabric "$ROOT/versions/$v" "mc$v" ./gradlew "$VERSION_26X"; done
for v in 1.21.11 1.21.1 1.21; do build_fabric "$ROOT/versions/$v" "mc$v"; done
# Core Fabric builds (Gradle 9.7.1 wrapper on JDK 25)
for v in 1.21.10 1.21.8 1.21.7 1.21.6 1.21.5 1.21.4 1.21.3 1.20.6 1.20.4 1.20.1 1.20 1.19.4 1.19.2 1.19 1.18.2 1.16.5; do
  build_fabric "$ROOT/versions/$v" "mc$v-core"
done
# 26.4.x core builds need Gradle 9.8 + Loom 1.19.7
for v in 26.4.1 26.4; do build_fabric "$ROOT/versions/$v" "mc$v" "$GRADLE98"; done

# Forge 1.12.2 / 1.7.10 via RetroFuturaGradle 2.0.4 (Gradle runs on JDK 25, compiles with JDK 8)
for v in 1.12.2 1.7.10; do
  echo "==> mc$v-core (Forge)"
  (cd "$ROOT/versions/$v" && JAVA_HOME="$JDK25" ./gradlew clean compileJava reobfJar --console=plain -q \
      -Porg.gradle.java.installations.paths="$JDK17,$JDK25,$JDK8") || { echo "FAILED: $v"; continue; }
  cp "$ROOT/versions/$v/build/libs/villagerfulltrades-$VERSION.jar" "$ROOT/dist/villagerfulltrades-$VERSION-mc$v-core.jar"
done

# Forge 1.8.8 / 1.8.9 via ForgeGradle 2.1 (Gradle 4.10.3 + JDK 8)
for v in 1.8.9 1.8.8; do
  echo "==> mc$v-core (Forge)"
  (cd "$ROOT/versions/$v" && JAVA_HOME="$JDK8" "$GRADLE4" clean build -x downloadClient -x downloadServer --no-daemon --console=plain -q) \
    || { echo "FAILED: $v"; continue; }
  cp "$ROOT/versions/$v/build/libs/villagerfulltrades-$VERSION.jar" "$ROOT/dist/villagerfulltrades-$VERSION-mc$v-core.jar"
done

echo "Done. 1.8.2 is still not built (legacy ForgeGradle 1.2 download URL is retired)."
