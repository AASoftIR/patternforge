#!/usr/bin/env bash
# Build the native Arch package using an Arch Linux container on hosted CI.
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
# makepkg must not run as root; match the host UID/GID for output ownership.
docker run --rm -e "PF_UID=$(id -u)" -e "PF_GID=$(id -g)" -v "$WORK:/work" -w /work archlinux:base-devel bash -euc '
  [[ "$PF_UID" != 0 ]] || { echo "Host build user must be non-root" >&2; exit 1; }
  group=$(getent group "$PF_GID" | cut -d: -f1 || true)
  if [[ -z "$group" ]]; then groupadd -g "$PF_GID" pfbuild; group=pfbuild; fi
  user=$(getent passwd "$PF_UID" | cut -d: -f1 || true)
  if [[ -z "$user" ]]; then useradd -m -u "$PF_UID" -g "$group" pfbuild; user=pfbuild; fi
  runuser -u "$user" -- makepkg --nodeps --noconfirm --cleanbuild
'
shopt -s nullglob
packages=("$WORK"/*.pkg.tar.zst)
[[ ${#packages[@]} -eq 1 ]]
mkdir -p "$OUT/dist"
rm -f -- "$OUT/dist/"*.pkg.tar.zst
cp "${packages[0]}" "$OUT/dist/"
(cd "$OUT/dist" && sha256sum ./*.pkg.tar.zst > Arch-SHA256SUMS.txt)
