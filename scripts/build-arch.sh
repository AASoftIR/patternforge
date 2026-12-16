#!/usr/bin/env bash
# Build both the Compose desktop app and the pacman package in Arch Linux.
# On GitHub-hosted Linux, Ubuntu is only the Docker host, not the compiler environment.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"
if [[ -f /etc/arch-release ]]; then
  [[ $(id -u) != 0 ]] || { echo 'Run native Arch builds as a normal user' >&2; exit 1; }
  echo 'Building Compose and makepkg on Arch Linux'
  cat /etc/os-release
  gradle --no-daemon --stacktrace :composeApp:compileKotlinDesktop :composeApp:desktopTest :composeApp:createDistributable
  bash scripts/package-arch.sh
  if [[ -n "${APPIMAGETOOL_PATH:-}" ]]; then
    [[ -x "$APPIMAGETOOL_PATH" ]] || { echo "Invalid APPIMAGETOOL_PATH" >&2; exit 1; }
    bash scripts/package-linux-portable.sh
    version=$(sed -n 's/^[[:space:]]*versionName = "\([^" ]*\)".*/\1/p' composeApp/build.gradle.kts)
    cp "composeApp/build/portable/PatternForge-$version-x86_64.AppImage" composeApp/build/arch/dist/
    (cd composeApp/build/arch/dist && sha256sum "./patternforge-bin-$version-1-x86_64.pkg.tar.zst" "./PatternForge-$version-x86_64.AppImage" > Arch-SHA256SUMS.txt)
  fi
  exit 0
fi
if [[ ${1:-} == --native ]]; then echo 'Native build requires Arch Linux' >&2; exit 1; fi
command -v docker >/dev/null || { echo 'Install Docker or run on Arch Linux directly' >&2; exit 1; }
# Reuse the already provisioned SDK and exact Gradle distribution, not the host JDK.
SDK="$(realpath "${ANDROID_HOME:-${ANDROID_SDK_ROOT:?Configure Android SDK}}")"
GRADLE_BIN="$(readlink -f "$(command -v gradle)")"
GRADLE_DIST="$(dirname "$(dirname "$GRADLE_BIN")")"
[[ -x "$GRADLE_DIST/bin/gradle" && -d "$SDK/platforms/android-35" ]] || { echo 'Missing Gradle distribution or Android API 35' >&2; exit 1; }
[[ $(id -u) != 0 ]] || { echo 'The checkout must belong to a non-root build user' >&2; exit 1; }
docker run --rm \
  --mount "type=bind,src=$ROOT,dst=/workspace" \
  --mount "type=bind,src=$GRADLE_DIST,dst=/opt/gradle,readonly" \
  --mount "type=bind,src=$SDK,dst=/opt/android-sdk" \
  -e "PF_UID=$(id -u)" -e "PF_GID=$(id -g)" \
  -w /workspace archlinux:base-devel bash -euc '
    pacman -Syu --noconfirm --needed jdk17-openjdk git ca-certificates fontconfig freetype2 libx11 libxext libxi libxrender libxtst alsa-lib mesa
    group=$(getent group "$PF_GID" | cut -d: -f1 || true)
    if [[ -z "$group" ]]; then groupadd -g "$PF_GID" pfbuild; group=pfbuild; fi
    user=$(getent passwd "$PF_UID" | cut -d: -f1 || true)
    if [[ -z "$user" ]]; then useradd -m -u "$PF_UID" -g "$group" pfbuild; user=pfbuild; fi
    install -d -m 700 -o "$PF_UID" -g "$PF_GID" /tmp/pf-home
    runuser -u "$user" -- env HOME=/tmp/pf-home GRADLE_USER_HOME=/tmp/pf-home/.gradle \
      JAVA_HOME=/usr/lib/jvm/java-17-openjdk ANDROID_HOME=/opt/android-sdk ANDROID_SDK_ROOT=/opt/android-sdk \
      PATH=/usr/lib/jvm/java-17-openjdk/bin:/opt/gradle/bin:/usr/local/sbin:/usr/local/bin:/usr/bin \
      bash scripts/build-arch.sh --native
  '
