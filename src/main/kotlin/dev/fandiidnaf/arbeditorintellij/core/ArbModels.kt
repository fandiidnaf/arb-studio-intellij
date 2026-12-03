package dev.fandiidnaf.arbeditorintellij.core

/**
 * Character offset range (0-based, end-exclusive).
 */
data class TextSpan(val start: Int, val end: Int) {
    init {
        require(start >= 0 && end >= start) { "Invalid TextSpan($start, $end)" }
    }

    val length: Int get() = end - start

    fun shift(offset: Int): TextSpan = TextSpan(start + offset, end + offset)
}

enum class DiagnosticSeverity {
    ERROR,
    WARNING,
    INFO
}

enum class ArbDiagnosticCode {
    ICU_SYNTAX_ERROR,
    ICU_UNKNOWN_FORMAT_TYPE,
    ICU_MISSING_OTHER_CLAUSE,
    ICU_INVALID_PLURAL_CATEGORY,
    ICU_EMPTY_BRANCH,
    MISSING_METADATA_FOR_KEY,
    ORPHAN_METADATA,
    UNDEFINED_PLACEHOLDER,
    UNUSED_PLACEHOLDER,
    INVALID_KEY_NAME,
    MISSING_KEY_IN_LOCALE,
    EXTRA_KEY_IN_LOCALE,
    MISMATCHED_PLACEHOLDERS_IN_LOCALE,
    INCOMPATIBLE_PLACEHOLDER_FORMAT,
    UNKNOWN_PLACEHOLDER_FORMAT,
    UNSUPPORTED_OPTIONAL_PARAMETER
}

data class ArbDiagnostic(
    val code: ArbDiagnosticCode,
    val severity: DiagnosticSeverity,
    val message: String,
    val span: TextSpan,
    val relatedKey: String? = null,
    val placeholderName: String? = null,
    val secondaryValue: String? = null
)

data class ArbPlaceholderDef(
    val name: String,
    val type: String? = null,
    val format: String? = null,
    val example: String? = null,
    val span: TextSpan,
    val formatSpan: TextSpan? = null,
    val optionalParameters: Map<String, TextSpan> = emptyMap(),
    val isCustomDateFormat: Boolean = false
)

data class ArbMetadataDef(
    val key: String,
    val description: String? = null,
    val placeholders: Map<String, ArbPlaceholderDef> = emptyMap(),
    val span: TextSpan
)

data class ArbMessageEntry(
    val key: String,
    val value: String,
    val keySpan: TextSpan,
    val valueSpan: TextSpan
)

data class ArbDocument(
    val locale: String?,
    val globalAttributes: Map<String, TextSpan> = emptyMap(),
    val messages: Map<String, ArbMessageEntry> = emptyMap(),
    val metadata: Map<String, ArbMetadataDef> = emptyMap(),
    val rootSpan: TextSpan = TextSpan(0, 0)
)

enum class ConfigSource {
    MANUAL_SETTINGS,
    L10N_YAML,
    FLUTTER_INTL_PUBSPEC,
    FALLBACK_DISCOVERY
}

data class L10nConfig(
    val arbDir: String = "lib/l10n",
    val templateArbFile: String = "app_en.arb",
    val outputClass: String = "AppLocalizations",
    val outputLocalizationFile: String = "app_localizations.dart",
    val outputDir: String? = null,
    val useEscaping: Boolean = false,
    val syntheticPackage: Boolean = true,
    val nullableGetter: Boolean = true,
    val requiredResourceAttributes: Boolean = false,
    val isFlutterIntl: Boolean = false,
    val source: ConfigSource = ConfigSource.FALLBACK_DISCOVERY
)

data class ArbEditorConfig(
    val callTemplate: String? = null,
    val importUri: String? = null,
    val autoRunGenL10n: Boolean = true,
    val genL10nCommand: String? = null,
    val addStubEntries: Boolean = false,
    val receiverPatterns: List<String> = emptyList()
)
