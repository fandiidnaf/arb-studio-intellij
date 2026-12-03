# ARB Editor for Android Studio & IntelliJ IDEA

Native Kotlin IntelliJ Platform plugin providing rich `.arb` (Application Resource Bundle) editing support for Flutter & Dart projects, inspired by [`google/arb-editor`](https://github.com/google/arb-editor).

## Phase 1 Features (Implemented)
- **ARB File Type & JSON Schema**: Dedicated `.arb` file recognition, icon, and JSON schema validation for `@@locale`, `@metadata`, `placeholders`, `type`, `format`, and `optionalParameters`.
- **Custom Kotlin ICU MessageFormat Parser**:
  - Validates `{placeholder}`, typed formats (`number`, `date`, `time`, `spellout`, `ordinal`, `duration`), and `plural` / `select` / `selectordinal` branches.
  - Detects missing `other` clauses, invalid plural categories, unclosed braces, and empty branches with exact character-offset highlighting.
- **Metadata Consistency & Quick-Fixes**:
  - Flags undefined or unused placeholders between message text and `@key.placeholders`.
  - Flags orphan `@key` metadata and invalid Dart identifier key names.
  - One-click quick-fixes: declare missing placeholder, add `@key` metadata, remove orphan metadata, create missing key, or suppress warning codes.
- **Cross-File Sync**:
  - Auto-discovers template ARB via `l10n.yaml` (`template-arb-file`), `pubspec.yaml` (`flutter_intl`), or fallback (`intl_en.arb`, `*_en.arb`, `@@locale: "en"`), with manual overrides in **Settings > Tools > ARB Editor**.
  - Reports missing keys, extra keys, and mismatched placeholders against the template file, with a quick-fix to import missing keys.
- **Completion & Snippets**:
  - Context-aware autocomplete for placeholders, `@metadata` keys, Dart types, and ICU formats.
  - Live templates: `arb-msg`, `arb-arg`, `arb-plural`, `arb-select`.

## Phase 2 & Phase 5 Features (Visual Table Editor Pro)
- **Split & Table View (`Text | Split | Table`)**:
  - Native `TextEditorWithPreview` switcher in the top-right corner of every `.arb` editor, plus quick `Table View` / `Split View` buttons in the `l10n.yaml` context banner.
  - Multi-language `JBTable` grid showing Key, `@description`, and all sibling locale `.arb` files side-by-side with `<missing>` and ICU/placeholder issue highlights & tooltips.
  - Search filter plus **Missing only** and **Issues only** toggles.
  - Full management actions: **Add Key...**, **Edit Placeholders...** (`type`, `format`, `example`), **Rename Key...**, **Delete Key**, **+ Add Locale...**, **Sync Missing Keys**, and **Configure l10n.yaml...**.
  - **CSV Export / Import** (RFC 4180 UTF-8 with BOM for Excel/Google Sheets).

## Phase 3, Phase 4 & Phase 7 Features (Dart Integration, `l10n.yaml` Tooling & Auto-Generation)
- **Extract String to ARB (`Option+Enter` / `Alt+Enter`)**:
  - Converts Dart string literals and `$var` / `${expr}` interpolations into ICU `{placeholder}` messages and writes `@metadata` to template `.arb`.
  - Respects `nullable-getter` in `l10n.yaml` (`AppLocalizations.of(context).key` vs `!.key`), or uses any custom expression configured via `arb_editor.yaml` / Settings (`context.l10n.{key}`, `ref.watch(l10nProvider).{key}`, etc.).
  - Alphabetically auto-imports the generated localizations or custom extension file if not already imported.
  - Saves `.arb` files to disk before running the configured localization generation command (`flutter gen-l10n` by default, or overridden via `gen_l10n_command` in `arb_editor.yaml` / Settings, e.g. `fvm flutter gen-l10n`), then synchronously refreshes VFS and restarts the analyzer.
  - Real-time key validation across key dialogs (`Extract String to ARB`, `Add ARB Key`, `Rename ARB Key`) immediately flags empty, invalid Dart identifier, or duplicate template keys before clicking OK; `add_stub_entries` can be defaulted via `arb_editor.yaml` or Settings.
- **Full `l10n.yaml` & `arb_editor.yaml` Support**: Autocomplete, Quick Documentation popups, unknown-key inspection, and an informative context banner with one-click `Run flutter gen-l10n`.
- **Find Usages Gutter Icon & Key Navigation**: Clicking the `.arb` gutter icon opens the bottom **Find** tool window listing all Dart usages; `Cmd+Click` on `.arb` keys navigates between translations, `@metadata`, and template files instead of jumping to `arb.schema.json`.
- **Primary Template Rules (`l10n.yaml`) & Smart `@key` Completion**: Enforces `@key.placeholders` only on `template-arb-file`, shows an informative context banner, and autocompletes missing `@key` metadata blocks and generic Tab-stop Flutter ICU `select` (`x0`/`x1`/`other`), `plural` (`=0`, `=1`, `=2`, `zero`..`other`), and `selectordinal` patterns.
- **Type-Aware `format`, `optionalParameters` & Side Documentation Popups**: Filters `format` strictly by placeholder `type` (`NumberFormat` vs `DateFormat`), filters `optionalParameters` by `format`, validates `type`/`format`/`optionalParameters` mismatches with Quick-Fixes, and displays Quick Documentation popups with bold target types, ARB examples, and generated Dart `intl` code.

## Development

```bash
# Run all unit and IntelliJ Platform fixture tests
./gradlew test

# Build installable plugin zip
./gradlew buildPlugin
```
