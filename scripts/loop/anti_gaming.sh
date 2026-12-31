#!/usr/bin/env bash
set -euo pipefail

# anti_gaming.sh — Diff-scoped guard against lint/type suppressions,
# skipped tests, suspicious assertion deletions, and hardcoded secrets.
#
# Usage: bash scripts/loop/anti_gaming.sh [--mode fast|commit|full] [--staged]

MODE="commit"
FORCE_STAGED="0"

while [ $# -gt 0 ]; do
  case "$1" in
    --mode)
      MODE="${2:-commit}"
      shift 2
      ;;
    --staged)
      FORCE_STAGED="1"
      shift
      ;;
    *)
      echo "Unknown option: $1" >&2
      exit 2
      ;;
  esac
done

if ! git rev-parse --is-inside-work-tree >/dev/null 2>&1; then
  exit 0
fi

if ! command -v python3 >/dev/null 2>&1; then
  echo "[loop] WARN anti-gaming: python3 not found; skipping scan" >&2
  exit 0
fi

ALLOW_SUPPRESS="${LOOP_ALLOW_SUPPRESS:-0}"
ALLOW_TEST_REMOVAL="${LOOP_ALLOW_TEST_REMOVAL:-0}"
ALLOW_SECRET_FP="${LOOP_ALLOW_SECRET_FP:-0}"
STRICT_MODE="${LOOP_STRICT:-0}"

python3 - "$MODE" "$FORCE_STAGED" "$ALLOW_SUPPRESS" "$ALLOW_TEST_REMOVAL" "$ALLOW_SECRET_FP" "$STRICT_MODE" <<'PY'
import os
import re
import subprocess
import sys

mode = sys.argv[1]
force_staged = sys.argv[2] == "1"
allow_suppress = sys.argv[3] == "1"
allow_test_removal = sys.argv[4] == "1"
allow_secret_fp = sys.argv[5] == "1"
strict_mode = sys.argv[6] == "1"

def run_git(*args):
    res = subprocess.run(
        ["git", *args],
        stdout=subprocess.PIPE,
        stderr=subprocess.DEVNULL,
        text=True,
        errors="replace",
    )
    return res.returncode, res.stdout

def has_head():
    rc, _ = run_git("rev-parse", "--verify", "HEAD")
    return rc == 0

warnings = []
suppress_blocks = []
test_removal_blocks = []
secret_blocks = []

def resolve_commit(ref):
    rc, out = run_git("rev-parse", "--verify", f"{ref}^{{commit}}")
    return out.strip() if rc == 0 and out.strip() else None

def is_working_tree_dirty():
    if has_head():
        if run_git("diff", "HEAD", "--name-only")[1].strip():
            return True
    elif run_git("diff", "--cached", "--name-only")[1].strip():
        return True
    rc, untracked = run_git("ls-files", "--others", "--exclude-standard")
    return rc == 0 and bool(untracked.strip())

def get_diff():
    if force_staged:
        return run_git("diff", "--cached", "-U0", "--diff-filter=AM")[1], run_git("diff", "--cached", "--name-only", "--diff-filter=D")[1]
    if mode == "commit":
        staged_names = run_git("diff", "--cached", "--name-only")[1].strip()
        if staged_names:
            return run_git("diff", "--cached", "-U0", "--diff-filter=AM")[1], run_git("diff", "--cached", "--name-only", "--diff-filter=D")[1]
    if mode == "full":
        head_sha = resolve_commit("HEAD") or ""
        explicit_base = (
            os.environ.get("LOOP_BASE_SHA", "").strip()
            or os.environ.get("GITHUB_BASE_SHA", "").strip()
        )
        explicit_is_set = bool(explicit_base) and explicit_base != "0" * 40
        base_ref = None
        base_is_explicit = False
        if explicit_is_set:
            resolved = resolve_commit(explicit_base)
            if resolved:
                if resolved != head_sha:
                    base_ref = explicit_base
                    base_is_explicit = True
                else:
                    return "", ""
            else:
                warnings.append(f"explicit base SHA '{explicit_base[:12]}' is unreachable; trying fallback")
        if base_ref is None:
            gh_base = os.environ.get("GITHUB_BASE_REF", "").strip()
            candidates = []
            if gh_base:
                candidates.append(f"origin/{gh_base}")
            candidates.extend(["@{upstream}", "origin/main", "main"])
            for cand in candidates:
                resolved = resolve_commit(cand)
                if resolved and resolved != head_sha:
                    base_ref = cand
                    break
        if base_ref:
            diff_text = run_git("diff", "-U0", "--diff-filter=AM", f"{base_ref}...HEAD")[1]
            deleted = run_git("diff", "--name-only", "--diff-filter=D", f"{base_ref}...HEAD")[1]
            if base_is_explicit or diff_text.strip() or deleted.strip():
                return diff_text, deleted
        # No differing base ref (or non-explicit base had no diff): prefer dirty local working tree.
        if is_working_tree_dirty():
            if has_head():
                return run_git("diff", "HEAD", "-U0", "--diff-filter=AM")[1], run_git("diff", "HEAD", "--name-only", "--diff-filter=D")[1]
            return run_git("diff", "--cached", "-U0", "--diff-filter=AM")[1], run_git("diff", "--cached", "--name-only", "--diff-filter=D")[1]
        # Clean working tree with no usable base ref: fall back to HEAD~1 if present.
        if resolve_commit("HEAD~1"):
            warnings.append("no valid diff base found; falling back to HEAD~1...HEAD")
            return (
                run_git("diff", "-U0", "--diff-filter=AM", "HEAD~1...HEAD")[1],
                run_git("diff", "--name-only", "--diff-filter=D", "HEAD~1...HEAD")[1],
            )
        warnings.append("no usable diff base found in full mode; skipping diff scan")
        return "", ""
    # fast mode (or commit fallback without staged files)
    if has_head():
        return run_git("diff", "HEAD", "-U0", "--diff-filter=AM")[1], run_git("diff", "HEAD", "--name-only", "--diff-filter=D")[1]
    return run_git("diff", "--cached", "-U0", "--diff-filter=AM")[1], run_git("diff", "--cached", "--name-only", "--diff-filter=D")[1]

def get_untracked_files():
    if force_staged:
        return []
    if mode == "commit":
        staged_names = run_git("diff", "--cached", "--name-only")[1].strip()
        if staged_names:
            return []
    rc, out = run_git("ls-files", "--others", "--exclude-standard")
    if rc != 0:
        return []
    return [ln.strip() for ln in out.splitlines() if ln.strip()]

def is_self_path(path):
    return path.startswith("scripts/loop/")

def is_jvm_file(path):
    return path.endswith((".kt", ".java"))

def is_test_file(path):
    return (path.endswith("Test.kt") or path.endswith("Test.java") or "/src/test/" in f"/{path}") and is_jvm_file(path)

suppress_re = re.compile(r"@Suppress(?:Warnings)?\b")
skip_test_re = re.compile(r"@(?:Ignore|Disabled)\b")
assert_re = re.compile(r"\b(?:assert[A-Z]\w*|fail)\s*\(")
secret_patterns = [
    ("private key header", re.compile(r"-----BEGIN (?:RSA |EC |DSA |OPENSSH |PGP )?PRIVATE KEY-----")),
    ("GitHub token", re.compile(r"\b(?:ghp|gho|ghu|ghs|ghr)_[A-Za-z0-9]{30,}\b|\bgithub_pat_[A-Za-z0-9_]{30,}\b")),
    ("AWS access key", re.compile(r"\bAKIA[0-9A-Z]{16}\b")),
    ("Slack token", re.compile(r"\bxox[baprs]-[A-Za-z0-9-]{10,}\b")),
    ("hardcoded Marketplace/publish token", re.compile(r"(?:JETBRAINS_MARKETPLACE_TOKEN|PUBLISH_TOKEN)\s*[:=]\s*['\"][A-Za-z0-9._-]{16,}['\"]")),
]

def record_test_removal(msg):
    if allow_test_removal:
        warnings.append(f"{msg} (allowed via LOOP_ALLOW_TEST_REMOVAL=1)")
    elif mode == "fast":
        warnings.append(msg)
    else:
        test_removal_blocks.append(msg)

def record_lint_suppress(msg):
    if strict_mode and mode != "fast":
        if allow_suppress:
            warnings.append(f"{msg} (allowed via LOOP_ALLOW_SUPPRESS=1)")
        else:
            suppress_blocks.append(msg)
    else:
        warnings.append(msg)

def record_secret(msg):
    if allow_secret_fp:
        warnings.append(f"LOUD WARNING: {msg} (bypassed via LOOP_ALLOW_SECRET_FP=1)")
    elif mode == "fast":
        warnings.append(msg)
    else:
        secret_blocks.append(msg)

diff_text, deleted_files_raw = get_diff()

for path in deleted_files_raw.splitlines():
    path = path.strip()
    if not path or is_self_path(path):
        continue
    if is_test_file(path):
        record_test_removal(f"deleted test file: {path}")

current_file = None
current_line = 0
assert_delta = {}
hunk_re = re.compile(r"^@@ -\d+(?:,\d+)? \+(\d+)(?:,\d+)? @@")

def scan_added_line(path, lineno, content):
    if is_self_path(path):
        return
    if is_jvm_file(path):
        stripped = content.strip()
        if not stripped.startswith(("//", "*", "/*")):
            if suppress_re.search(content):
                record_lint_suppress(f"{path}:{lineno}: added suppression ({stripped[:90]})")
            if skip_test_re.search(content):
                record_test_removal(f"{path}:{lineno}: added disabled/ignored test ({stripped[:90]})")
    if is_test_file(path) and assert_re.search(content):
        assert_delta[path] = assert_delta.get(path, 0) + 1
    for label, pat in secret_patterns:
        if pat.search(content):
            record_secret(f"{path}:{lineno}: possible {label}")

for raw_line in diff_text.splitlines():
    if raw_line.startswith("+++ b/"):
        current_file = raw_line[6:].strip()
        current_line = 0
        continue
    if raw_line.startswith("+++ "):
        current_file = None
        continue
    if raw_line.startswith("--- ") or raw_line.startswith("diff --git") or raw_line.startswith("index "):
        continue
    m = hunk_re.match(raw_line)
    if m:
        current_line = int(m.group(1))
        continue
    if current_file is None:
        continue
    if raw_line.startswith("+"):
        scan_added_line(current_file, current_line, raw_line[1:])
        current_line += 1
    elif raw_line.startswith("-"):
        removed = raw_line[1:]
        if not is_self_path(current_file) and is_test_file(current_file) and assert_re.search(removed):
            assert_delta[current_file] = assert_delta.get(current_file, 0) - 1

for path in get_untracked_files():
    if is_self_path(path) or not os.path.isfile(path):
        continue
    if not (is_jvm_file(path) or path.endswith((".kts", ".xml", ".json", ".yml", ".yaml", ".properties", ".sh"))):
        continue
    try:
        if os.path.getsize(path) > 512_000:
            continue
        with open(path, "r", encoding="utf-8", errors="replace") as f:
            for idx, line in enumerate(f, start=1):
                scan_added_line(path, idx, line.rstrip("\r\n"))
    except OSError:
        continue

for path, delta in sorted(assert_delta.items()):
    if delta <= -3:
        record_test_removal(f"{path}: net deletion of {-delta} assertion lines")

for w in warnings:
    print(f"[loop] WARN anti-gaming: {w}")

blocks = secret_blocks + suppress_blocks + test_removal_blocks
if blocks:
    for b in blocks:
        print(f"[loop] BLOCK anti-gaming: {b}")
    if secret_blocks:
        print("[loop] Hint: remove hardcoded secrets (never disabled by LOOP_ALLOW_SUPPRESS or LOOP_ALLOW_TEST_REMOVAL). Last resort for verified false positives: LOOP_ALLOW_SECRET_FP=1.")
    if suppress_blocks:
        print("[loop] Hint: remove lint/type suppression, or re-run with LOOP_ALLOW_SUPPRESS=1 if intentional.")
    if test_removal_blocks:
        print("[loop] Hint: remove skipped tests / restore assertions, or re-run with LOOP_ALLOW_TEST_REMOVAL=1 for deliberate test refactors.")
    sys.exit(1)

if warnings:
    print(f"[loop] PASS anti-gaming ({len(warnings)} warning(s))")
else:
    print("[loop] PASS anti-gaming")
PY
