#!/usr/bin/env bash
# Package an application image built natively on Arch Linux.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
VERSION=$(sed -n 's/^[[:space:]]*versionName = "\([^"]*\)".*/\1/p' "$ROOT/composeApp/build.gradle.kts")
[[ "$VERSION" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]
APP="$ROOT/composeApp/build/compose/binaries/main/app/PatternForge"
OUT="$ROOT/composeApp/build/arch"
WORK="$OUT/work"
test -x "$APP/bin/PatternForge" || { echo 'Run :composeApp:createDistributable first' >&2; exit 1; }
grep -Fxq "pkgver=$VERSION" "$ROOT/packaging/arch/PKGBUILD"
mkdir -p "$OUT"
rm -rf -- "$WORK"
mkdir -p "$WORK"
tar -C "$(dirname "$APP")" -czf "$WORK/PatternForge-$VERSION-linux-x86_64.tar.gz" PatternForge
cp "$ROOT/packaging/arch/PKGBUILD" "$WORK/"
cp "$ROOT/packaging/linux/"{patternforge.desktop,patternforge.png,patternforge-launcher} "$WORK/"
# Replace the source placeholders with actual checksums in the staged recipe.
(
  cd "$WORK"
  sums=$(sha256sum "PatternForge-$VERSION-linux-x86_64.tar.gz" patternforge.desktop patternforge.png patternforge-launcher | awk '{printf "\047%s\047 ", $1}')
  sed -i "s/^sha256sums=.*/sha256sums=($sums)/" PKGBUILD
)
if [[ "${1:-}" == --stage-only ]]; then exit 0; fi
# makepkg must run inside Arch, as a non-root build user.
[[ -f /etc/arch-release ]] || { echo 'Use scripts/build-arch.sh for an Arch container build' >&2; exit 1; }
[[ $(id -u) != 0 ]] || { echo 'makepkg must run as a non-root user' >&2; exit 1; }
(cd "$WORK" && makepkg --nodeps --noconfirm --cleanbuild)
shopt -s nullglob
packages=("$WORK"/*.pkg.tar.zst)
[[ ${#packages[@]} -eq 1 ]]
mkdir -p "$OUT/dist"
rm -f -- "$OUT/dist/"*.pkg.tar.zst "$OUT/dist/"PatternForge-*-x86_64.AppImage
cp "${packages[0]}" "$OUT/dist/"
(cd "$OUT/dist" && sha256sum ./*.pkg.tar.zst > Arch-SHA256SUMS.txt)
