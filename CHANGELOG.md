# Changelog

All notable changes to **ARB Studio** are documented in this file.

## [1.0.2] - 2026-12-15

### Security & Maintenance
- **Gradle 9.9.4-all Upgrade (`GHSA-586q-8676-p43g`):** Upgraded the Gradle wrapper to `9.9.4-all` with SHA-256 verification to remediate `GHSA-586q-8676-p43g` and `GHSA-882j-w269-vr32`.
- **Toolchain Update:** Updated Kotlin Gradle plugin to `2.5.0`.

## [1.0.1] - 2026-12-12

### Fixed
- **Immediate Disk Persistence in Table & Split View:** All `.arb` mutations performed via `ArbFileWriter` (add key, inline translation/description edit, edit placeholders metadata, rename key, delete key, sync missing keys, and CSV import) now immediately save the modified `.arb` documents to disk via `FileDocumentManager.saveDocument` while preserving IDE Undo/Redo (`WriteCommandAction`).
- **Table Editing & Reload Sync:** Active inline cell edits are automatically committed before executing toolbar actions, row selection is preserved across table reloads, and `PsiDocumentManager.commitAllDocuments()` runs on reload so uncommitted Text-pane edits in Split View appear immediately.

## [1.0.0] - 2026-12-03

### Added
- **Visual Table Editor (`Text | Split | Table`):** Multi-locale side-by-side editing, missing/issues filters, placeholder metadata editor, template key sync, locale file creation, and UTF-8 CSV import/export.
- **ICU MessageFormat Validation & Quick-Fixes:** Live checks for placeholders, `plural`, `select`, `selectordinal`, `format`/`optionalParameters` compatibility, and cross-file locale diffs with one-click fixes.
- **Dart Integration:** Extract String to ARB intention with real-time key validation, interpolation mapping, alphabetical auto-import, custom accessors (`arb_editor.yaml`), `Cmd+Click` navigation between Dart and ARB, gutter Find Usages markers, and background `gen-l10n` execution.
- **Smart Completion, Live Templates & Quick Docs:** Context-aware autocomplete and inline documentation for ARB metadata, ICU patterns, `l10n.yaml`, and `arb_editor.yaml`.
