#!/usr/bin/env bash
set -euo pipefail
export PATH="/c/ProgramData/chocolatey/bin:/c/Python312:/c/Python312/Scripts:$PATH"
if ! python -c 'import sys; assert sys.version_info >= (3,10)' 2>/dev/null; then
  choco install python312 -y --no-progress
fi
python scripts/circleci-run.py windows
