#!/usr/bin/env bash
set -euo pipefail
# Tooling and app compilation run on native Arch, not an Ubuntu container.
[[ -f /etc/arch-release ]]
if [[ $(id -u) == 0 ]]; then
  id pfbuild >/dev/null 2>&1 || useradd -m pfbuild
  chown pfbuild:pfbuild "$PWD"
  find "$PWD" -mindepth 1 -maxdepth 1 ! -name 'pf-circle-*' -exec chown -R pfbuild:pfbuild {} +
  chown -R pfbuild:pfbuild "$PF_TOOL_DIR"
  exec runuser -u pfbuild -- env HOME=/home/pfbuild GRADLE_USER_HOME=/home/pfbuild/.gradle PATH="$PATH" JAVA_HOME="$JAVA_HOME" ANDROID_HOME="$ANDROID_HOME" ANDROID_SDK_ROOT="$ANDROID_SDK_ROOT" bash scripts/build-arch.sh --native
fi
bash scripts/build-arch.sh --native
