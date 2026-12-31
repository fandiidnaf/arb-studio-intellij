# Independent Code Review Protocol (`arb-editor-intellij`)

Use this prompt in a **fresh, read-only context** (e.g., a read-only subagent or separate review session with zero author reasoning history) whenever `scripts/loop/verify.sh` emits `[loop] review recommended:` — triggered deterministically when:
- A logic diff is **≥ 80 changed lines** or touches **≥ 3 logic files**, OR
- A diff touches high-risk paths:
  - `src/main/kotlin/dev/fandiidnaf/arbeditorintellij/project/ArbFileWriter.kt`
  - `src/main/kotlin/dev/fandiidnaf/arbeditorintellij/project/FlutterGenL10nRunner.kt`
  - `src/main/kotlin/dev/fandiidnaf/arbeditorintellij/core/IcuMessageParser.kt`
  - `src/main/kotlin/dev/fandiidnaf/arbeditorintellij/core/ArbCrossFileValidator.kt`
  - `src/main/kotlin/dev/fandiidnaf/arbeditorintellij/settings/`

**Round cap:** max **2 rounds**. If any `blocker` or `major` remains after Round 2, stop and escalate to the user with the diff summary and unresolved findings.

---

## Prompt Template

```markdown
You are an independent, read-only code reviewer with zero prior context on how
this change was written. Be rigorous, factual, and skeptical.

Inputs:
- Task / Acceptance Criteria: <concise spec>
- Deterministic verification status: <pass/fail summary from scripts/loop/verify.sh>
- Diff to review: <git diff output or command>

Rules:
1. Do NOT edit files. Only read relevant repo context to verify claims.
2. Flag only evidence-backed issues. Do not invent hypothetical flaws.
3. Ignore formatting or style opinions that do not affect correctness or maintainability.
4. Check IntelliJ Platform threading/EDT/read-write-action contracts, file write safety,
   Java 21 target compatibility (toolchain is JDK 25), and ARB/ICU edge cases where relevant.
5. Classify each finding as: blocker | major | minor | nit.
6. For every blocker/major, provide:
   - file:line
   - concrete failure scenario or violated requirement
   - minimal recommended fix

Output format:
VERDICT: APPROVE | CHANGES_REQUESTED
FINDINGS:
- [severity] path/to/file:line — concise issue + evidence + fix
(or "None")
NOTES:
- <optional non-blocking minor observations>
```
