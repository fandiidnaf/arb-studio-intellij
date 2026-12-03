package dev.fandiidnaf.arbeditorintellij.core

data class ArbValidationOptions(
    val isTemplateFile: Boolean = true,
    val requireMetadataForKeys: Boolean = false,
    val checkUnusedPlaceholders: Boolean = true,
    val checkKeyNaming: Boolean = true,
    val suppressedCodes: Set<ArbDiagnosticCode> = emptySet()
)

data class ArbSingleFileValidationResult(
    val diagnostics: List<ArbDiagnostic>,
    val parsedMessages: Map<String, IcuParseResult>
)

/**
 * Validates a single ARB document: key naming, @metadata consistency, ICU syntax,
 * and placeholder alignment between message strings and @key.placeholders.
 */
object ArbValidator {

    private val DART_IDENTIFIER_REGEX = Regex("^[a-zA-Z_][a-zA-Z0-9_]*$")

    private val DART_KEYWORDS = setOf(
        "abstract", "as", "assert", "async", "await", "base", "break", "case", "catch",
        "class", "const", "continue", "covariant", "default", "deferred", "do", "dynamic",
        "else", "enum", "export", "extends", "extension", "external", "factory", "false",
        "final", "finally", "for", "Function", "get", "hide", "if", "implements", "import",
        "in", "interface", "is", "late", "library", "mixin", "new", "null", "of", "on",
        "operator", "part", "required", "rethrow", "return", "sealed", "set", "show",
        "static", "super", "switch", "sync", "this", "throw", "true", "try", "typedef",
        "var", "void", "when", "with", "while", "yield"
    )

    fun isValidDartIdentifier(key: String): Boolean =
        DART_IDENTIFIER_REGEX.matches(key) && key !in DART_KEYWORDS

    /**
     * Validates an ARB key typed by the user in a creation or rename dialog.
     * Returns a user-facing error message, or null when valid.
     */
    fun validateKeyInput(
        rawKey: String,
        existingKeys: Set<String>,
        templateFileName: String = "template ARB file",
        originalKey: String? = null
    ): String? {
        val key = rawKey.trim()
        if (key.isEmpty()) {
            return "ARB key cannot be empty"
        }
        if (!isValidDartIdentifier(key)) {
            return "ARB key '$key' must be a valid Dart identifier (letters, digits, underscores; cannot start with a digit or be a Dart keyword)"
        }
        if (key != originalKey && key in existingKeys) {
            return "Key '$key' already exists in $templateFileName"
        }
        return null
    }

    fun validate(
        document: ArbDocument,
        options: ArbValidationOptions = ArbValidationOptions()
    ): ArbSingleFileValidationResult {
        val diagnostics = mutableListOf<ArbDiagnostic>()
        val parsedMessages = linkedMapOf<String, IcuParseResult>()

        // 1. Orphan metadata checks (@key without key)
        for ((metaKey, metaDef) in document.metadata) {
            if (metaKey !in document.messages) {
                diagnostics += ArbDiagnostic(
                    code = ArbDiagnosticCode.ORPHAN_METADATA,
                    severity = DiagnosticSeverity.WARNING,
                    message = "Metadata '@$metaKey' does not have a corresponding '$metaKey' message key",
                    span = metaDef.span,
                    relatedKey = metaKey
                )
            }
        }

        // 2. Message entries, ICU syntax, and placeholder consistency
        for ((key, entry) in document.messages) {
            if (options.checkKeyNaming && !isValidDartIdentifier(key)) {
                diagnostics += ArbDiagnostic(
                    code = ArbDiagnosticCode.INVALID_KEY_NAME,
                    severity = DiagnosticSeverity.ERROR,
                    message = "ARB key '$key' is not a valid Dart identifier",
                    span = entry.keySpan,
                    relatedKey = key
                )
            }

            val icuResult = IcuMessageParser(entry.value).parse()
            parsedMessages[key] = icuResult
            for (icuDiag in icuResult.diagnostics) {
                // Shift relative to valueSpan.start (caller accounts for JSON string opening quote if needed)
                diagnostics += icuDiag.copy(
                    span = icuDiag.span.shift(entry.valueSpan.start),
                    relatedKey = key
                )
            }

            if (!options.isTemplateFile) {
                // Non-template locale files (e.g. app_en.arb when template-arb-file is app_id.arb)
                // inherit @key metadata & placeholder declarations from the primary template file.
                continue
            }

            val meta = document.metadata[key]
            if (meta == null) {
                if (options.requireMetadataForKeys) {
                    diagnostics += ArbDiagnostic(
                        code = ArbDiagnosticCode.MISSING_METADATA_FOR_KEY,
                        severity = DiagnosticSeverity.WARNING,
                        message = "Missing '@$key' metadata entry for key '$key'",
                        span = entry.keySpan,
                        relatedKey = key
                    )
                }
                if (icuResult.placeholders.isNotEmpty()) {
                    for (placeholder in icuResult.placeholders) {
                        val pSpan = findPlaceholderSpan(icuResult.nodes, placeholder)
                            ?.shift(entry.valueSpan.start)
                            ?: entry.valueSpan
                        diagnostics += ArbDiagnostic(
                            code = ArbDiagnosticCode.UNDEFINED_PLACEHOLDER,
                            severity = DiagnosticSeverity.WARNING,
                            message = "Placeholder '{$placeholder}' is not declared in '@$key.placeholders'",
                            span = pSpan,
                            relatedKey = key,
                            placeholderName = placeholder
                        )
                    }
                }
                continue
            }

            // Placeholder alignment when metadata exists
            val declared = meta.placeholders.keys
            for (used in icuResult.placeholders) {
                if (used !in declared) {
                    val pSpan = findPlaceholderSpan(icuResult.nodes, used)
                        ?.shift(entry.valueSpan.start)
                        ?: entry.valueSpan
                    diagnostics += ArbDiagnostic(
                        code = ArbDiagnosticCode.UNDEFINED_PLACEHOLDER,
                        severity = DiagnosticSeverity.WARNING,
                        message = "Placeholder '{$used}' is not declared in '@$key.placeholders'",
                        span = pSpan,
                        relatedKey = key,
                        placeholderName = used
                    )
                }
            }

            if (options.checkUnusedPlaceholders) {
                for ((declaredName, def) in meta.placeholders) {
                    if (declaredName !in icuResult.placeholders) {
                        diagnostics += ArbDiagnostic(
                            code = ArbDiagnosticCode.UNUSED_PLACEHOLDER,
                            severity = DiagnosticSeverity.WARNING,
                            message = "Placeholder '$declaredName' in '@$key.placeholders' is unused in '$key'",
                            span = def.span,
                            relatedKey = key,
                            placeholderName = declaredName
                        )
                    }
                }
            }

            for ((declaredName, def) in meta.placeholders) {
                validatePlaceholderFormatAndParams(key, declaredName, def, diagnostics)
            }
        }

        val filtered = if (options.suppressedCodes.isEmpty()) {
            diagnostics
        } else {
            diagnostics.filterNot { it.code in options.suppressedCodes }
        }

        return ArbSingleFileValidationResult(filtered, parsedMessages)
    }

    private fun validatePlaceholderFormatAndParams(
        key: String,
        placeholderName: String,
        def: ArbPlaceholderDef,
        diagnostics: MutableList<ArbDiagnostic>
    ) {
        val fmt = def.format
        if (fmt != null && !def.isCustomDateFormat) {
            val spec = FlutterFormatCatalog.findFormatSpec(fmt)
            if (spec == null) {
                diagnostics += ArbDiagnostic(
                    code = ArbDiagnosticCode.UNKNOWN_PLACEHOLDER_FORMAT,
                    severity = DiagnosticSeverity.WARNING,
                    message = "Unknown gen-l10n format '$fmt' for placeholder '$placeholderName'",
                    span = def.formatSpan ?: def.span,
                    relatedKey = key,
                    placeholderName = placeholderName
                )
            } else if (!FlutterFormatCatalog.isFormatCompatibleWithType(def.type, fmt)) {
                val expectedTypes = spec.compatibleTypes.joinToString("/")
                diagnostics += ArbDiagnostic(
                    code = ArbDiagnosticCode.INCOMPATIBLE_PLACEHOLDER_FORMAT,
                    severity = DiagnosticSeverity.WARNING,
                    message = "Format '$fmt' requires type $expectedTypes (current type: '${def.type}')",
                    span = def.formatSpan ?: def.span,
                    relatedKey = key,
                    placeholderName = placeholderName,
                    secondaryValue = spec.compatibleTypes.firstOrNull()
                )
            }
        }

        for ((paramName, paramSpan) in def.optionalParameters) {
            if (fmt.isNullOrBlank()) {
                diagnostics += ArbDiagnostic(
                    code = ArbDiagnosticCode.UNSUPPORTED_OPTIONAL_PARAMETER,
                    severity = DiagnosticSeverity.WARNING,
                    message = "optionalParameters '$paramName' has no effect without a numeric 'format'",
                    span = paramSpan,
                    relatedKey = key,
                    placeholderName = placeholderName,
                    secondaryValue = paramName
                )
            } else if (!FlutterFormatCatalog.isOptionalParamSupported(def.type, fmt, paramName)) {
                diagnostics += ArbDiagnostic(
                    code = ArbDiagnosticCode.UNSUPPORTED_OPTIONAL_PARAMETER,
                    severity = DiagnosticSeverity.WARNING,
                    message = "optionalParameters '$paramName' is not supported by format '$fmt' (type '${def.type ?: "unspecified"}')",
                    span = paramSpan,
                    relatedKey = key,
                    placeholderName = placeholderName,
                    secondaryValue = paramName
                )
            }
        }
    }

    private fun findPlaceholderSpan(nodes: List<IcuAstNode>, name: String): TextSpan? {
        for (node in nodes) {
            when (node) {
                is IcuPlaceholderNode -> if (node.name == name) return node.nameSpan
                is IcuBranchingNode -> {
                    if (node.name == name) return node.nameSpan
                    for (branch in node.branches) {
                        val nested = findPlaceholderSpan(branch.nodes, name)
                        if (nested != null) return nested
                    }
                }
                else -> Unit
            }
        }
        return null
    }
}
