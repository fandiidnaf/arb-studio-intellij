#!/usr/bin/env python3
"""Shared circuit-breaker runner for AI-harness Stop hooks."""

import hashlib
import json
import os
import re
import subprocess
import sys
import tempfile


def emit_antigravity(decision: str, reason: str = "") -> None:
    if decision == "continue":
        print(json.dumps({"decision": "continue", "reason": reason}))
    else:
        print(json.dumps({"decision": "allow"}))


def emit_claude(decision: str, reason: str = "") -> None:
    if decision == "block":
        print(json.dumps({"decision": "block", "reason": reason}))


def read_payload() -> dict:
    raw = sys.stdin.read().strip()
    if not raw:
        return {}
    try:
        data = json.loads(raw)
        return data if isinstance(data, dict) else {}
    except json.JSONDecodeError:
        return {}


def parse_max_attempts() -> int:
    raw = os.environ.get("LOOP_MAX_ATTEMPTS", "3").strip()
    try:
        val = int(raw)
        return val if val >= 1 else 3
    except ValueError:
        return 3


def resolve_repo_root(cwd: str) -> str:
    candidate = cwd if cwd and os.path.isdir(cwd) else os.getcwd()
    try:
        res = subprocess.run(
            ["git", "-C", candidate, "rev-parse", "--show-toplevel"],
            stdout=subprocess.PIPE,
            stderr=subprocess.DEVNULL,
            text=True,
            timeout=5,
        )
        if res.returncode == 0 and res.stdout.strip():
            return res.stdout.strip()
    except (OSError, subprocess.SubprocessError):
        pass
    return candidate


def state_file_path(repo_root: str, session_id: str) -> str:
    repo_hash = hashlib.sha256(repo_root.encode("utf-8")).hexdigest()[:12]
    safe_session = re.sub(r"[^A-Za-z0-9._-]", "_", session_id or "default")[:64]
    state_dir = os.path.join(tempfile.gettempdir(), "loop-state")
    os.makedirs(state_dir, exist_ok=True)
    return os.path.join(state_dir, f"{repo_hash}-{safe_session}.json")


def load_state(path: str) -> dict:
    try:
        with open(path, "r", encoding="utf-8") as f:
            data = json.load(f)
            if isinstance(data, dict):
                return data
    except (OSError, json.JSONDecodeError):
        pass
    return {"attempts": 0, "escalated": False}


def save_state(path: str, attempts: int, escalated: bool) -> None:
    try:
        with open(path, "w", encoding="utf-8") as f:
            json.dump({"attempts": attempts, "escalated": escalated}, f)
    except OSError:
        pass


def reset_state(path: str) -> None:
    try:
        if os.path.exists(path):
            os.remove(path)
    except OSError:
        pass


def main() -> int:
    harness = sys.argv[1] if len(sys.argv) > 1 else "antigravity"
    allow = lambda: emit_antigravity("allow") if harness == "antigravity" else None
    retry = (
        (lambda msg: emit_antigravity("continue", msg))
        if harness == "antigravity"
        else (lambda msg: emit_claude("block", msg))
    )

    if os.environ.get("LOOP_SKIP", "0") == "1":
        sys.stderr.write("[loop] skipped via LOOP_SKIP=1\n")
        allow()
        return 0

    payload = read_payload()

    if harness == "antigravity":
        term_reason = payload.get("terminationReason")
        if term_reason and term_reason != "NO_TOOL_CALL":
            allow()
            return 0
        if payload.get("fullyIdle") is False:
            allow()
            return 0
        continuation_active = bool(payload.get("continuationActive", False))
        session_id = str(payload.get("conversationId") or "default")
        cwd = str(payload.get("cwd") or "")
    else:
        continuation_active = bool(payload.get("stop_hook_active", False))
        session_id = str(payload.get("session_id") or "default")
        cwd = str(payload.get("cwd") or "")

    repo_root = resolve_repo_root(cwd)
    verify_script = os.path.join(repo_root, "scripts", "loop", "verify.sh")
    if not os.path.isfile(verify_script):
        allow()
        return 0

    max_attempts = parse_max_attempts()
    st_path = state_file_path(repo_root, session_id)
    state = load_state(st_path)

    prev_attempts = int(state.get("attempts", 0)) if continuation_active else 0
    if continuation_active and (state.get("escalated") or prev_attempts >= max_attempts):
        sys.stderr.write(
            f"[loop] ESCALATION: max_attempts ({max_attempts}) already reached for this turn. "
            "Allowing stop; please inspect the failing verification output manually.\n"
        )
        allow()
        return 0

    try:
        res = subprocess.run(
            ["bash", verify_script, "fast"],
            cwd=repo_root,
            stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT,
            text=True,
            errors="replace",
            timeout=110,
        )
    except subprocess.TimeoutExpired:
        attempts = prev_attempts + 1
        msg = f"[loop] verify.sh fast timed out after 110s (attempt {attempts}/{max_attempts})."
        if attempts >= max_attempts:
            save_state(st_path, attempts, True)
            sys.stderr.write(f"[loop] ESCALATION: {msg} Allowing stop.\n")
            allow()
        else:
            save_state(st_path, attempts, False)
            retry(msg)
        return 0
    except OSError as exc:
        sys.stderr.write(f"[loop] failed to run verify.sh: {exc}\n")
        allow()
        return 0

    if res.returncode == 0:
        reset_state(st_path)
        allow()
        return 0

    output = (res.stdout or "").strip()
    if len(output) > 3500:
        output = "... (truncated) ...\n" + output[-3500:]

    attempts = prev_attempts + 1
    if attempts >= max_attempts:
        save_state(st_path, attempts, True)
        sys.stderr.write(
            f"[loop] ESCALATION: Verification still failing after {attempts}/{max_attempts} attempt(s). "
            "Allowing stop so the user can review.\n"
            f"{output}\n"
        )
        allow()
        return 0

    save_state(st_path, attempts, False)
    reason = (
        f"Loop verification failed (attempt {attempts}/{max_attempts}). "
        f"Fix the failing check(s) below and re-verify before stopping:\n\n{output}"
    )
    retry(reason)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
