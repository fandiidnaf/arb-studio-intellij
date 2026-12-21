# Security Policy

## Supported Versions

Only the latest `1.0.x` release line receives security updates.

| Version | Supported |
| ------- | --------- |
| `1.0.x` (latest: `1.0.2`) | :white_check_mark: |
| `< 1.0.0` | :x: |

## Reporting a Vulnerability

Please **do not** report security vulnerabilities through public GitHub issues or pull requests.

Use one of the following private channels:

1. **GitHub Private Vulnerability Reporting (preferred):**
   [Create a private security advisory](https://github.com/fandiidnaf/arb-studio-intellij/security/advisories/new)
2. **Email:**
   Send details to **fandigit7@gmail.com** with the subject line `[SECURITY] ARB Studio: <short summary>`.

To help investigate quickly, please include:
- A clear description of the vulnerability and potential impact
- Affected plugin version and IDE/Android Studio version (with OS)
- Minimal steps to reproduce or a proof of concept (sample `.arb` / `l10n.yaml` / `arb_editor.yaml` if relevant)
- Any suggested remediation, if known

## Response Process

- **Initial acknowledgment:** within **3 business days**.
- **Triage & fix:** addressed on a **best-effort** basis, prioritized by severity and real-world impact.
- **Disclosure:** please keep reports confidential until a fix is released or coordinated disclosure is agreed upon. Credit can be included in the release notes if you wish.

## Scope

In scope:
- ARB Studio plugin code (`.arb`, ICU MessageFormat, `l10n.yaml`, and `arb_editor.yaml` parsing/handling)
- Command execution handling for configured `gen-l10n` commands
- Build, packaging, and CI/release workflow security for this repository

Out of scope:
- Vulnerabilities solely in upstream IntelliJ Platform, Android Studio, JetBrains Runtime, Flutter/Dart SDK, or Gradle
- Arbitrary commands explicitly configured by the user in their own `arb_editor.yaml` or IDE settings
