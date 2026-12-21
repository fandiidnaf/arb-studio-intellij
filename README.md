# ARB Studio for IntelliJ IDEA & Android Studio

A native Kotlin plugin for working with Flutter `.arb` (Application Resource Bundle) localization files, ICU MessageFormat messages, and `l10n.yaml` configuration.

Compatible with **Android Studio** and **IntelliJ IDEA** `2024.2+`.

## Screenshots

### Visual Table Editor (`Text | Split | Table`)
![Visual Table Editor](docs/screenshots/table-editor.png)

### Extract String to ARB
![Extract String to ARB](docs/screenshots/extract-string.png)

### ICU Autocomplete & Quick Documentation
![ICU Docs & Validation](docs/screenshots/icu-docs.png)

## What It Does

- **Visual Table Editor (`Text | Split | Table`)**: Edit translations across all locales side-by-side with immediate disk auto-save (supporting Undo/Redo), filter missing or broken keys, manage placeholders, sync keys from your primary template, and import/export CSV.
- **ICU Validation & Quick-Fixes**: Checks placeholders, `plural`, `select`, `selectordinal`, and `format`/`optionalParameters` rules on your `template-arb-file`, with one-click fixes for missing metadata and locale keys.
- **Extract String to ARB**: Convert Dart strings and `$interpolations` from Flutter code directly into ARB entries with real-time duplicate/identifier validation, alphabetical auto-import, and background generation (`flutter gen-l10n`, `fvm flutter gen-l10n`, etc.).
- **Smart Completion & Quick Docs**: Autocomplete and inline documentation for `@metadata`, Dart types/formats, ICU patterns (`arb-plural`, `arb-select`), `l10n.yaml`, and `arb_editor.yaml`.
- **Dart Navigation**: `Cmd+Click` between Dart calls and ARB keys, plus gutter icons that open usage results in the Find tool window.

## Project Configuration (`arb_editor.yaml`)

ARB Studio reads `l10n.yaml` (and `pubspec.yaml` for `flutter_intl`) automatically. If your project uses a custom localization helper or CLI wrapper such as FVM, create an optional `arb_editor.yaml` next to `pubspec.yaml`:

```yaml
call_template: "context.l10n.{key}"
import_uri: "package:my_app/l10n/l10n_ext.dart"
gen_l10n_command: "fvm flutter gen-l10n"
auto_run_gen_l10n: true
add_stub_entries: false
```

Project defaults can also be overridden under **Settings > Tools > ARB Studio**.

## Installation

- **JetBrains Marketplace**: Search for **ARB Studio** in **Settings > Plugins > Marketplace**.
- **Manual / GitHub Releases**: Download `arb-studio-intellij-1.0.2.zip` from [Releases](https://github.com/fandiidnaf/arb-studio-intellij/releases) and install via **Settings > Plugins > ⚙️ > Install Plugin from Disk...**.

## Development

Requires **JDK 25** (automatically resolved via Gradle toolchains); bytecode and API compatibility remain pinned to **Java 21** for IDE `2024.2+` support.

```bash
./gradlew test          # Run unit & platform tests
./gradlew verifyPlugin  # Check JetBrains Marketplace API compatibility
./gradlew buildPlugin   # Build build/distributions/arb-studio-intellij-1.0.2.zip
```

## License

Apache License 2.0 — see [LICENSE](LICENSE) and [NOTICE](LICENSE).
