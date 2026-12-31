#!/usr/bin/env bash
set -euo pipefail

# verify.sh — Single agent-agnostic verification entrypoint for arb-editor-intellij.
# Modes: fast | commit | full | status

MODE="${1:-fast}"
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

if git rev-parse --show-toplevel >/dev/null 2>&1; then
  REPO_ROOT="$(git rev-parse --show-toplevel)"
else
  REPO_ROOT="$(cd "${SCRIPT_DIR}/../.." && pwd)"
fi

cd "$REPO_ROOT"

if [ "${LOOP_SKIP:-0}" = "1" ]; then
  echo "[loop] skipped via LOOP_SKIP=1 (mode=${MODE})"
  exit 0
fi

has_head() {
  git rev-parse --verify HEAD >/dev/null 2>&1
}

changed_working_files() {
  if ! git rev-parse --is-inside-work-tree >/dev/null 2>&1; then
    return 0
  fi
  {
    if has_head; then
      git diff --name-only --diff-filter=ACMR HEAD 2>/dev/null || true
    else
      git diff --name-only --cached --diff-filter=ACMR 2>/dev/null || true
    fi
    git ls-files --others --exclude-standard 2>/dev/null || true
  } | sort -u
}

changed_staged_files() {
  if ! git rev-parse --is-inside-work-tree >/dev/null 2>&1; then
    return 0
  fi
  git diff --cached --name-only --diff-filter=ACMRD 2>/dev/null | sort -u || true
}

is_code_file() {
  case "$1" in
    *.kt|*.java|build.gradle.kts|settings.gradle.kts|gradle.properties|gradlew|gradle/*)
      return 0
      ;;
    *)
      return 1
      ;;
  esac
}

is_core_or_build_file() {
  case "$1" in
    src/main/kotlin/dev/fandiidnaf/arbeditorintellij/core/*|\
    src/test/kotlin/dev/fandiidnaf/arbeditorintellij/core/*|\
    build.gradle.kts|settings.gradle.kts|gradle.properties|gradle/wrapper/*)
      return 0
      ;;
    *)
      return 1
      ;;
  esac
}

is_resource_file() {
  case "$1" in
    src/main/resources/*.xml|src/main/resources/**/*.xml|\
    src/main/resources/*.json|src/main/resources/**/*.json|\
    .agents/hooks.json|.claude/settings.json)
      return 0
      ;;
    *)
      return 1
      ;;
  esac
}

is_relevant_file() {
  is_code_file "$1" || is_resource_file "$1"
}

validate_xml_json_files() {
  local files=()
  for f in "$@"; do
    if [ -f "$f" ] && is_resource_file "$f"; then
      files+=("$f")
    fi
  done
  if [ "${#files[@]}" -eq 0 ]; then
    return 0
  fi
  if ! command -v python3 >/dev/null 2>&1; then
    echo "[loop] WARN resource-syntax: python3 not found; skipping XML/JSON validation"
    return 0
  fi
  python3 - "${files[@]}" <<'PY'
import json
import sys
import xml.etree.ElementTree as ET

errors = []
for path in sys.argv[1:]:
    try:
        if path.endswith(".json"):
            with open(path, "r", encoding="utf-8") as f:
                json.load(f)
        elif path.endswith(".xml"):
            ET.parse(path)
    except Exception as exc:
        errors.append(f"{path}: {exc}")

if errors:
    print("[loop] FAIL resource-syntax")
    for err in errors:
        print(f"  {err}")
    sys.exit(1)

print(f"[loop] PASS resource-syntax ({len(sys.argv) - 1} file(s))")
PY
}

ensure_gradlew() {
  if [ ! -x "./gradlew" ]; then
    echo "[loop] FAIL: ./gradlew not found or not executable in ${REPO_ROOT}" >&2
    exit 1
  fi
}

emit_review_reminder() {
  local scope="${1:-working}"
  if ! git rev-parse --is-inside-work-tree >/dev/null 2>&1; then
    return 0
  fi
  if ! command -v python3 >/dev/null 2>&1; then
    return 0
  fi
  python3 - "$scope" <<'PY'
import os
import subprocess
import sys

scope = sys.argv[1]
LINE_THRESHOLD = int(os.environ.get("LOOP_REVIEW_LINES", "80"))
FILE_THRESHOLD = int(os.environ.get("LOOP_REVIEW_FILES", "3"))
HIGH_RISK_PREFIXES = (
    "src/main/kotlin/dev/fandiidnaf/arbeditorintellij/project/ArbFileWriter.kt",
    "src/main/kotlin/dev/fandiidnaf/arbeditorintellij/project/FlutterGenL10nRunner.kt",
    "src/main/kotlin/dev/fandiidnaf/arbeditorintellij/core/IcuMessageParser.kt",
    "src/main/kotlin/dev/fandiidnaf/arbeditorintellij/core/ArbCrossFileValidator.kt",
    "src/main/kotlin/dev/fandiidnaf/arbeditorintellij/settings/",
)

def run_git(*args):
    res = subprocess.run(
        ["git", *args],
        stdout=subprocess.PIPE,
        stderr=subprocess.DEVNULL,
        text=True,
        errors="replace",
    )
    return res.returncode, res.stdout

def is_logic_file(path):
    if not path.endswith((".kt", ".java")):
        return False
    if path.startswith("src/test/") or path.endswith(("Test.kt", "Test.java")):
        return False
    return True

def is_high_risk(path):
    return any(path == p or (p.endswith("/") and path.startswith(p)) for p in HIGH_RISK_PREFIXES)

has_head = run_git("rev-parse", "--verify", "HEAD")[0] == 0
if scope == "staged":
    numstat = run_git("diff", "--cached", "--numstat")[1]
    untracked = []
else:
    if has_head:
        numstat = run_git("diff", "HEAD", "--numstat")[1]
    else:
        numstat = run_git("diff", "--cached", "--numstat")[1]
    rc, raw_untracked = run_git("ls-files", "--others", "--exclude-standard")
    untracked = [ln.strip() for ln in raw_untracked.splitlines() if ln.strip()] if rc == 0 else []

logic_files = set()
risky_files = set()
total_lines = 0

for line in numstat.splitlines():
    parts = line.split("\t")
    if len(parts) < 3:
        continue
    added_s, deleted_s, path = parts[0], parts[1], parts[2].strip()
    if not is_logic_file(path):
        continue
    logic_files.add(path)
    if is_high_risk(path):
        risky_files.add(path)
    if added_s.isdigit():
        total_lines += int(added_s)
    if deleted_s.isdigit():
        total_lines += int(deleted_s)

for path in untracked:
    if not is_logic_file(path) or not os.path.isfile(path):
        continue
    logic_files.add(path)
    if is_high_risk(path):
        risky_files.add(path)
    try:
        with open(path, "r", encoding="utf-8", errors="ignore") as f:
            total_lines += sum(1 for _ in f)
    except OSError:
        pass

reasons = []
if risky_files:
    names = ", ".join(os.path.basename(p) for p in sorted(risky_files)[:3])
    reasons.append(f"high-risk path(s): {names}")
if total_lines >= LINE_THRESHOLD:
    reasons.append(f"{total_lines} logic lines changed (>= {LINE_THRESHOLD})")
if len(logic_files) >= FILE_THRESHOLD:
    reasons.append(f"{len(logic_files)} logic files changed (>= {FILE_THRESHOLD})")

if reasons:
    print(f"[loop] review recommended: {'; '.join(reasons)} — run fresh-context review using scripts/loop/review-prompt.md")
PY
}

run_fast() {
  local all_changed=()
  while IFS= read -r line; do
    [ -n "$line" ] && all_changed+=("$line")
  done < <(changed_working_files)

  local relevant=()
  local need_compile=0
  local need_core_tests=0
  for f in "${all_changed[@]+"${all_changed[@]}"}"; do
    if is_relevant_file "$f"; then
      relevant+=("$f")
    fi
    if is_code_file "$f"; then
      need_compile=1
    fi
    if is_core_or_build_file "$f"; then
      need_core_tests=1
    fi
  done

  if [ "${#relevant[@]}" -eq 0 ]; then
    exit 0
  fi

  validate_xml_json_files "${relevant[@]}"

  if [ "$need_compile" -eq 1 ]; then
    ensure_gradlew
    bash "${SCRIPT_DIR}/compact.sh" "compile" -- \
      ./gradlew compileKotlin compileTestKotlin --console=plain
  fi

  if [ "$need_core_tests" -eq 1 ]; then
    ensure_gradlew
    bash "${SCRIPT_DIR}/compact.sh" "core-tests" -- \
      ./gradlew test --tests "dev.fandiidnaf.arbeditorintellij.core.*" --console=plain
  fi

  bash "${SCRIPT_DIR}/anti_gaming.sh" --mode fast
  emit_review_reminder working
}

run_commit() {
  local use_staged=0
  local files=()
  while IFS= read -r line; do
    [ -n "$line" ] && files+=("$line")
  done < <(changed_staged_files)

  if [ "${#files[@]}" -gt 0 ]; then
    use_staged=1
  else
    while IFS= read -r line; do
      [ -n "$line" ] && files+=("$line")
    done < <(changed_working_files)
  fi

  local relevant=()
  local need_tests=0
  for f in "${files[@]+"${files[@]}"}"; do
    if is_relevant_file "$f"; then
      relevant+=("$f")
    fi
    if is_code_file "$f"; then
      need_tests=1
    fi
    case "$f" in
      src/main/resources/*)
        need_tests=1
        ;;
    esac
  done

  if [ "${#relevant[@]}" -eq 0 ]; then
    echo "[loop] PASS commit (no relevant files changed)"
    exit 0
  fi

  if [ "$use_staged" -eq 1 ]; then
    bash "${SCRIPT_DIR}/anti_gaming.sh" --mode commit --staged
  else
    bash "${SCRIPT_DIR}/anti_gaming.sh" --mode commit
  fi

  validate_xml_json_files "${relevant[@]}"

  if [ "$need_tests" -eq 1 ]; then
    ensure_gradlew
    bash "${SCRIPT_DIR}/compact.sh" "test" -- \
      ./gradlew test --console=plain
  fi

  if [ "$use_staged" -eq 1 ]; then
    emit_review_reminder staged
  else
    emit_review_reminder working
  fi
}

run_full() {
  bash "${SCRIPT_DIR}/anti_gaming.sh" --mode full

  local resources=()
  while IFS= read -r line; do
    [ -n "$line" ] && resources+=("$line")
  done < <(find src/main/resources -type f \( -name '*.xml' -o -name '*.json' \) 2>/dev/null | sort || true)
  for extra in .agents/hooks.json .claude/settings.json; do
    [ -f "$extra" ] && resources+=("$extra")
  done
  if [ "${#resources[@]}" -gt 0 ]; then
    validate_xml_json_files "${resources[@]}"
  fi

  ensure_gradlew
  bash "${SCRIPT_DIR}/compact.sh" "test+buildPlugin" -- \
    ./gradlew test buildPlugin --console=plain
}

run_status() {
  echo "=== Loop Engineering Status ==="
  echo "Repo root: ${REPO_ROOT}"
  echo "Tier: Standard (reusing existing tools only)"
  echo ""
  echo "Tools:"
  for t in git bash python3 jq java shellcheck ktlint detekt; do
    if command -v "$t" >/dev/null 2>&1; then
      echo "  + $t ($(command -v "$t"))"
    else
      echo "  - $t (not installed)"
    fi
  done
  [ -x "./gradlew" ] && echo "  + ./gradlew (executable)" || echo "  - ./gradlew (missing or not executable)"
  echo ""
  echo "Git hooks:"
  echo "  core.hooksPath: $(git config --local --get core.hooksPath 2>/dev/null || echo '(unset — run: git config core.hooksPath .githooks)')"
  for h in .githooks/pre-commit .githooks/pre-push; do
    [ -x "$h" ] && echo "  + $h" || echo "  - $h"
  done
  echo ""
  echo "Adapters:"
  for a in .agents/hooks.json .claude/settings.json .github/workflows/ci.yml; do
    [ -f "$a" ] && echo "  + $a" || echo "  - $a"
  done
  echo ""
  echo "Overrides (strictly separated):"
  echo "  LOOP_SKIP=${LOOP_SKIP:-0}"
  echo "  LOOP_VERBOSE=${LOOP_VERBOSE:-0}"
  echo "  LOOP_ALLOW_SUPPRESS=${LOOP_ALLOW_SUPPRESS:-0}"
  echo "  LOOP_ALLOW_TEST_REMOVAL=${LOOP_ALLOW_TEST_REMOVAL:-0}"
  echo "  LOOP_ALLOW_SECRET_FP=${LOOP_ALLOW_SECRET_FP:-0}"
  echo "  LOOP_STRICT=${LOOP_STRICT:-0}"
  echo "  LOOP_MAX_ATTEMPTS=${LOOP_MAX_ATTEMPTS:-3}"
  echo "  LOOP_REVIEW_LINES=${LOOP_REVIEW_LINES:-80}"
  echo "  LOOP_REVIEW_FILES=${LOOP_REVIEW_FILES:-3}"
  echo ""
  local state_dir="${TMPDIR:-/tmp}/loop-state"
  if [ -d "$state_dir" ]; then
    echo "Retry state files (${state_dir}):"
    ls -la "$state_dir" | tail -n +2 || true
  else
    echo "Retry state files: (none)"
  fi
}

case "$MODE" in
  fast) run_fast ;;
  commit) run_commit ;;
  full) run_full ;;
  status) run_status ;;
  *)
    echo "Usage: $0 [fast|commit|full|status]" >&2
    exit 2
    ;;
esac
