#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
command -v circleci >/dev/null || { echo 'Install official CircleCI CLI: https://circleci.com/docs/guides/toolkit/how-to-use-the-circleci-local-cli/' >&2; exit 127; }
circleci config validate .circleci/config.yml
