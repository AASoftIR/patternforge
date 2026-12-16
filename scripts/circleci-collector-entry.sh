#!/usr/bin/env bash
set -euo pipefail
if ! command -v python3 >/dev/null; then sudo apt-get update && sudo apt-get install -y python3; fi
python3 scripts/circleci-run.py collect
