#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
VERSION="${1:-$(sed -n 's/^[[:space:]]*versionName = "\([^" ]*\)".*/\1/p' "$ROOT/composeApp/build.gradle.kts")}"
APP="$ROOT/composeApp/build/compose/binaries/main/app/PatternForge"
OUT="$ROOT/composeApp/build/portable"

test -x "$APP/bin/PatternForge" || { echo "Run :composeApp:createDistributable first" >&2; exit 1; }
test -f "$ROOT/packaging/linux/patternforge.png" || { echo "Missing application icon" >&2; exit 1; }

mkdir -p "$OUT"
tar -C "$(dirname "$APP")" -czf "$OUT/PatternForge-${VERSION}-linux-x86_64.tar.gz" PatternForge

# The portable tarball is the fallback for distributions that do not support AppImage/FUSE.
# The AppDir below uses the same bundled runtime, avoiding a host JDK requirement.
APPDIR="$OUT/PatternForge.AppDir"
# Recreate generated staging on each run. `cp -a "$APP" "$APPDIR/usr/PatternForge"`
# would otherwise nest a second PatternForge directory in an existing AppDir,
# silently doubling its content and potentially launching stale binaries.
if [[ -d "$APPDIR" ]]; then
  [[ "$APPDIR" == "$ROOT/composeApp/build/portable/PatternForge.AppDir" ]] || exit 1
  rm -r -- "$APPDIR"
fi
mkdir -p "$APPDIR/usr"
cp -a "$APP" "$APPDIR/usr/PatternForge"
cp "$ROOT/packaging/linux/AppRun" "$APPDIR/AppRun"
cp "$ROOT/packaging/linux/patternforge.desktop" "$APPDIR/patternforge.desktop"
cp "$ROOT/packaging/linux/patternforge.png" "$APPDIR/patternforge.png"
chmod +x "$APPDIR/AppRun"

if [[ -n "${APPIMAGETOOL_PATH:-}" ]]; then
  ARCH=x86_64 VERSION="$VERSION" "$APPIMAGETOOL_PATH" "$APPDIR" "$OUT/PatternForge-${VERSION}-x86_64.AppImage"
fi

# Stage inputs for an Arch PKGBUILD. makepkg is run on an Arch runner/container.
ARCHWORK="$OUT/archwork"
mkdir -p "$ARCHWORK"
cp "$OUT/PatternForge-${VERSION}-linux-x86_64.tar.gz" "$ARCHWORK/"
cp "$ROOT/packaging/arch/PKGBUILD" "$ARCHWORK/PKGBUILD"
cp "$ROOT/packaging/linux/patternforge.desktop" "$ARCHWORK/"
cp "$ROOT/packaging/linux/patternforge.png" "$ARCHWORK/"
cp "$ROOT/packaging/linux/patternforge-launcher" "$ARCHWORK/"
printf 'Portable Linux bundle and Arch build inputs ready: %s\n' "$OUT"
