package dev.fandiidnaf.arbeditorintellij.core

enum class YamlValueKind {
    STRING,
    BOOLEAN,
    PATH,
    ARB_FILE,
    STRING_LIST
}

data class YamlOptionDocSpec(
    val key: String,
    val valueKind: YamlValueKind,
    val defaultValue: String,
    val summary: String,
    val example: String,
    val notes: String = ""
)

/**
 * Official catalog of `l10n.yaml` options for `flutter gen-l10n` and `arb_editor.yaml` plugin options.
 */
object L10nYamlCatalog {

    val L10N_YAML_OPTIONS: List<YamlOptionDocSpec> = listOf(
        YamlOptionDocSpec(
            key = "arb-dir",
            valueKind = YamlValueKind.PATH,
            defaultValue = "lib/l10n",
            summary = "Directory containing the input `.arb` localization files.",
            example = "arb-dir: lib/l10n"
        ),
        YamlOptionDocSpec(
            key = "template-arb-file",
            valueKind = YamlValueKind.ARB_FILE,
            defaultValue = "app_en.arb",
            summary = "Primary template `.arb` file defining all resource keys, descriptions, and placeholder types.",
            example = "template-arb-file: app_en.arb",
            notes = "Only this file is required to declare `@key.placeholders` metadata."
        ),
        YamlOptionDocSpec(
            key = "output-localization-file",
            valueKind = YamlValueKind.STRING,
            defaultValue = "app_localizations.dart",
            summary = "Filename of the main generated Dart localizations entry file.",
            example = "output-localization-file: app_localizations.dart"
        ),
        YamlOptionDocSpec(
            key = "output-class",
            valueKind = YamlValueKind.STRING,
            defaultValue = "AppLocalizations",
            summary = "Class name of the generated Dart localizations class.",
            example = "output-class: AppLocalizations"
        ),
        YamlOptionDocSpec(
            key = "output-dir",
            valueKind = YamlValueKind.PATH,
            defaultValue = "(same as arb-dir when synthetic-package is false)",
            summary = "Directory where generated Dart localization files are written (typically under `lib/`).",
            example = "output-dir: lib/l10n/generated",
            notes = "Recommended in modern Flutter alongside `synthetic-package: false`."
        ),
        YamlOptionDocSpec(
            key = "synthetic-package",
            valueKind = YamlValueKind.BOOLEAN,
            defaultValue = "true (deprecated in newer Flutter)",
            summary = "Whether `flutter gen-l10n` outputs into `package:flutter_gen` or directly into `output-dir` / `arb-dir`.",
            example = "synthetic-package: false",
            notes = "Set to `false` to commit/import generated Dart files directly from `lib/`."
        ),
        YamlOptionDocSpec(
            key = "nullable-getter",
            valueKind = YamlValueKind.BOOLEAN,
            defaultValue = "true",
            summary = "Controls whether `AppLocalizations.of(context)` returns a nullable (`AppLocalizations?`) or non-nullable (`AppLocalizations`) value.",
            example = "nullable-getter: false",
            notes = "Setting `false` removes the need for `!` (`AppLocalizations.of(context).key`)."
        ),
        YamlOptionDocSpec(
            key = "use-escaping",
            valueKind = YamlValueKind.BOOLEAN,
            defaultValue = "false",
            summary = "Enables ICU single-quote escaping (`'{literal}'` and `''`) inside `.arb` message strings.",
            example = "use-escaping: true"
        ),
        YamlOptionDocSpec(
            key = "preferred-supported-locales",
            valueKind = YamlValueKind.STRING_LIST,
            defaultValue = "[]",
            summary = "Ordered list of preferred locales placed first in `supportedLocales`.",
            example = "preferred-supported-locales:\n  - id\n  - en"
        ),
        YamlOptionDocSpec(
            key = "untranslated-messages-file",
            valueKind = YamlValueKind.PATH,
            defaultValue = "none",
            summary = "JSON output path listing untranslated keys per locale when running `flutter gen-l10n`.",
            example = "untranslated-messages-file: desiredFileName.txt"
        ),
        YamlOptionDocSpec(
            key = "header",
            valueKind = YamlValueKind.STRING,
            defaultValue = "none",
            summary = "Inline header comment prepended to generated Dart localization files.",
            example = "header: \"// GENERATED CODE - DO NOT MODIFY\""
        ),
        YamlOptionDocSpec(
            key = "header-file",
            valueKind = YamlValueKind.PATH,
            defaultValue = "none",
            summary = "Path to a file whose content is prepended as a header to generated Dart files.",
            example = "header-file: header.txt"
        ),
        YamlOptionDocSpec(
            key = "use-deferred-loading",
            valueKind = YamlValueKind.BOOLEAN,
            defaultValue = "false",
            summary = "Generates deferred imports for each locale (useful on Flutter Web to reduce initial bundle size).",
            example = "use-deferred-loading: true"
        ),
        YamlOptionDocSpec(
            key = "gen-inputs-and-outputs-list",
            valueKind = YamlValueKind.PATH,
            defaultValue = "none",
            summary = "Directory to write `gen_l10n_inputs_and_outputs.json` for build-system tracking.",
            example = "gen-inputs-and-outputs-list: build/"
        ),
        YamlOptionDocSpec(
            key = "project-dir",
            valueKind = YamlValueKind.PATH,
            defaultValue = ".",
            summary = "Root directory containing `pubspec.yaml` when invoking `gen-l10n` from a different path.",
            example = "project-dir: ."
        ),
        YamlOptionDocSpec(
            key = "format",
            valueKind = YamlValueKind.BOOLEAN,
            defaultValue = "true",
            summary = "Runs `dart format` on the generated localization files.",
            example = "format: true"
        ),
        YamlOptionDocSpec(
            key = "suppress-warnings",
            valueKind = YamlValueKind.BOOLEAN,
            defaultValue = "false",
            summary = "Suppresses `gen-l10n` warnings during code generation.",
            example = "suppress-warnings: false"
        ),
        YamlOptionDocSpec(
            key = "use-named-parameters",
            valueKind = YamlValueKind.BOOLEAN,
            defaultValue = "false",
            summary = "Generates placeholder arguments as Dart named parameters (`key(name: value)`) instead of positional.",
            example = "use-named-parameters: false"
        ),
        YamlOptionDocSpec(
            key = "required-resource-attributes",
            valueKind = YamlValueKind.BOOLEAN,
            defaultValue = "false",
            summary = "Requires every key in the template `.arb` to have an `@key` metadata object with `description`.",
            example = "required-resource-attributes: true"
        ),
        YamlOptionDocSpec(
            key = "relax-syntax",
            valueKind = YamlValueKind.BOOLEAN,
            defaultValue = "false",
            summary = "Relaxes strict syntax parsing for legacy `.arb` messages during `flutter gen-l10n`.",
            example = "relax-syntax: false"
        )
    )

    val ARB_EDITOR_YAML_OPTIONS: List<YamlOptionDocSpec> = listOf(
        YamlOptionDocSpec(
            key = "call_template",
            valueKind = YamlValueKind.STRING,
            defaultValue = "AppLocalizations.of(context).{key}",
            summary = "Custom Dart expression template used when extracting strings to ARB (and recognized by Cmd+Click / Find Usages).",
            example = "call_template: \"context.l10n.{key}\"",
            notes = "Supports any Dart syntax: `context.l10n.{key}`, `ref.watch(l10nProvider).{key}`, `L10n.current.{key}`, etc. Arguments are appended automatically as `{key}(arg1, arg2)`."
        ),
        YamlOptionDocSpec(
            key = "import_uri",
            valueKind = YamlValueKind.STRING,
            defaultValue = "(auto-resolved from l10n.yaml)",
            summary = "Custom Dart import URI inserted alphabetically when extracting strings (e.g. your BuildContext extension file).",
            example = "import_uri: \"package:my_app/l10n/l10n_ext.dart\""
        ),
        YamlOptionDocSpec(
            key = "auto_run_gen_l10n",
            valueKind = YamlValueKind.BOOLEAN,
            defaultValue = "true",
            summary = "Automatically runs the localization generation command in the background after extracting a string to ARB.",
            example = "auto_run_gen_l10n: true"
        ),
        YamlOptionDocSpec(
            key = "gen_l10n_command",
            valueKind = YamlValueKind.STRING,
            defaultValue = "flutter gen-l10n",
            summary = "Full CLI command executed in the package root to regenerate localization files (e.g. for FVM or custom scripts).",
            example = "gen_l10n_command: \"fvm flutter gen-l10n\"",
            notes = "Executed via your login shell so tools like `fvm`, `flutter`, `make`, or `melos` on your shell PATH work out of the box."
        ),
        YamlOptionDocSpec(
            key = "add_stub_entries",
            valueKind = YamlValueKind.BOOLEAN,
            defaultValue = "false",
            summary = "Default state for adding stub entries (initialized with template text) to all non-template locale ARB files when extracting or adding a key.",
            example = "add_stub_entries: true",
            notes = "Initializes the 'Add stub entry to all locale files' checkbox in Extract String to ARB and Add ARB Key dialogs."
        ),
        YamlOptionDocSpec(
            key = "receiver_patterns",
            valueKind = YamlValueKind.STRING_LIST,
            defaultValue = "[]",
            summary = "Additional Dart receiver expressions recognized by Cmd+Click Go-to-Definition and Find Usages.",
            example = "receiver_patterns:\n  - context.l10n\n  - context.tr"
        )
    )

    private val L10N_MAP = L10N_YAML_OPTIONS.associateBy { it.key }
    private val ARB_EDITOR_MAP = ARB_EDITOR_YAML_OPTIONS.associateBy { it.key }

    fun findL10nOption(key: String?): YamlOptionDocSpec? = key?.let { L10N_MAP[it] }
    fun findArbEditorOption(key: String?): YamlOptionDocSpec? = key?.let { ARB_EDITOR_MAP[it] }
}
