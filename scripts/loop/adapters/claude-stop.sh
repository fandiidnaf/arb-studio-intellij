#!/usr/bin/env bash
set -uo pipefail

# Thin Claude Code Stop hook adapter.
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

if ! command -v python3 >/dev/null 2>&1; then
  exit 0
fi

python3 "${SCRIPT_DIR}/_stop_runner.py" claude || true
exit 0
