#!/usr/bin/env bash
set -uo pipefail

# Thin Antigravity Stop hook adapter. Always exits 0 and prints valid JSON.
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

if ! command -v python3 >/dev/null 2>&1; then
  printf '{"decision":"allow"}\n'
  exit 0
fi

python3 "${SCRIPT_DIR}/_stop_runner.py" antigravity || printf '{"decision":"allow"}\n'
exit 0
