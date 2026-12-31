#!/usr/bin/env bash
set -euo pipefail

# compact.sh — Run a command capturing output and emit compact actionable failures.
# Usage: bash scripts/loop/compact.sh <label> -- <command...>

MAX_LINES="${LOOP_COMPACT_MAX_LINES:-80}"
MAX_BYTES="${LOOP_COMPACT_MAX_BYTES:-4096}"

if [ $# -lt 3 ]; then
  echo "Usage: $0 <label> -- <command...>" >&2
  exit 2
fi

LABEL="$1"
shift
if [ "$1" != "--" ]; then
  echo "Usage: $0 <label> -- <command...>" >&2
  exit 2
fi
shift

if [ "${LOOP_VERBOSE:-0}" = "1" ]; then
  echo "[loop] RUN ${LABEL} (verbose)"
  "$@"
  STATUS=$?
  if [ "$STATUS" -eq 0 ]; then
    echo "[loop] PASS ${LABEL}"
  else
    echo "[loop] FAIL ${LABEL} (exit ${STATUS})"
  fi
  exit "$STATUS"
fi

LOG_FILE="$(mktemp "${TMPDIR:-/tmp}/loop-${LABEL//[^a-zA-Z0-9._-]/_}.XXXXXX")"
set +e
"$@" >"$LOG_FILE" 2>&1
STATUS=$?
set -e

if [ "$STATUS" -eq 0 ]; then
  rm -f "$LOG_FILE"
  echo "[loop] PASS ${LABEL}"
  exit 0
fi

echo "[loop] FAIL ${LABEL} (exit ${STATUS})"

if command -v python3 >/dev/null 2>&1; then
  python3 - "$LOG_FILE" "$MAX_LINES" "$MAX_BYTES" <<'PY'
import re
import sys

log_path = sys.argv[1]
max_lines = int(sys.argv[2])
max_bytes = int(sys.argv[3])

ansi_re = re.compile(r"\x1b\[[0-9;]*[A-Za-z]")
skip_re = re.compile(
    r"^(?:"
    r"> Task .* (?:UP-TO-DATE|FROM-CACHE|NO-SOURCE|SKIPPED)\s*$|"
    r"Downloading https?://|"
    r"Calculating task graph|"
    r"Configuration cache entry|"
    r"Reusing configuration cache|"
    r"Daemon will be stopped|"
    r"Starting a Gradle Daemon|"
    r"Deprecated Gradle features were used|"
    r"For more on this, please refer to|"
    r"You can use '--warning-mode all'|"
    r"Run with --(?:stacktrace|info|debug|scan)|"
    r"Get more help at https://help\.gradle\.org|"
    r"\* Try:\s*$"
    r")"
)
priority_re = re.compile(
    r"(?:^e:\s|^w:\s|ERROR|FAILURE:|FAIL\b|FAILED\b|Exception|AssertionError|Expected:|Actual:|Caused by:|What went wrong:|>\s+Execution failed|tests? completed,\s*\d+\s*failed|BUILD FAILED|\.kt:\d+|\.java:\d+|\.xml:\d+|\.json:\d+)",
    re.IGNORECASE,
)

with open(log_path, "r", encoding="utf-8", errors="replace") as f:
    raw_lines = [ansi_re.sub("", line.rstrip("\r\n")) for line in f]

cleaned = [ln for ln in raw_lines if ln.strip() and not skip_re.match(ln)]
if not cleaned:
    cleaned = [ln for ln in raw_lines if ln.strip()]

selected = []
if len(cleaned) <= max_lines:
    selected = cleaned
else:
    interesting = []
    for idx, ln in enumerate(cleaned):
        if priority_re.search(ln):
            start = max(0, idx - 1)
            end = min(len(cleaned), idx + 2)
            for j in range(start, end):
                interesting.append((j, cleaned[j]))
    dedup = {}
    for j, ln in interesting:
        dedup[j] = ln
    ordered = [dedup[k] for k in sorted(dedup.keys())]
    if ordered:
        tail = cleaned[-min(15, len(cleaned)):]
        seen = set(ordered[-15:])
        for ln in tail:
            if ln not in seen:
                ordered.append(ln)
        if len(ordered) > max_lines:
            head_n = max_lines - 20
            selected = ordered[:head_n] + ["... (output truncated) ..."] + ordered[-19:]
        else:
            selected = ordered
    else:
        selected = cleaned[-max_lines:]

text = "\n".join(selected)
if len(text.encode("utf-8")) > max_bytes:
    encoded = text.encode("utf-8")
    text = encoded[-max_bytes:].decode("utf-8", errors="ignore")
    nl = text.find("\n")
    if nl != -1:
        text = "... (truncated) ...\n" + text[nl + 1:]

print(text)
PY
else
  tail -n "$MAX_LINES" "$LOG_FILE"
fi

echo "Full log: ${LOG_FILE}"
exit "$STATUS"
