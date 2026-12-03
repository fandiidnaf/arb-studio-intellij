package dev.fandiidnaf.arbeditorintellij.core

/**
 * Compares a non-template locale ARB file against the project's template ARB file
 * to detect missing keys, extra keys, and placeholder mismatches.
 */
object ArbCrossFileValidator {

    fun validateAgainstTemplate(
        template: ArbDocument,
        target: ArbDocument,
        templateFileName: String,
        targetAnchorSpan: TextSpan
    ): List<ArbDiagnostic> {
        val diagnostics = mutableListOf<ArbDiagnostic>()

        val missingKeys = template.messages.keys.filter { it !in target.messages }
        if (missingKeys.isNotEmpty()) {
            val preview = missingKeys.take(3).joinToString(", ")
            val suffix = if (missingKeys.size > 3) " (+${missingKeys.size - 3} more)" else ""
            diagnostics += ArbDiagnostic(
                code = ArbDiagnosticCode.MISSING_KEY_IN_LOCALE,
                severity = DiagnosticSeverity.WARNING,
                message = "Missing ${missingKeys.size} translation key(s) from '$templateFileName': $preview$suffix",
                span = targetAnchorSpan,
                relatedKey = missingKeys.first()
            )
        }

        for ((key, entry) in target.messages) {
            val templateEntry = template.messages[key]
            if (templateEntry == null) {
                diagnostics += ArbDiagnostic(
                    code = ArbDiagnosticCode.EXTRA_KEY_IN_LOCALE,
                    severity = DiagnosticSeverity.WARNING,
                    message = "Key '$key' does not exist in template '$templateFileName'",
                    span = entry.keySpan,
                    relatedKey = key
                )
                continue
            }

            val templatePlaceholders = IcuMessageParser(templateEntry.value).parse().placeholders
            val targetPlaceholders = IcuMessageParser(entry.value).parse().placeholders

            val missingInTarget = templatePlaceholders - targetPlaceholders
            if (missingInTarget.isNotEmpty()) {
                diagnostics += ArbDiagnostic(
                    code = ArbDiagnosticCode.MISMATCHED_PLACEHOLDERS_IN_LOCALE,
                    severity = DiagnosticSeverity.WARNING,
                    message = "Missing placeholder(s) ${missingInTarget.joinToString(", ") { "{$it}" }} expected by '$templateFileName'",
                    span = entry.valueSpan,
                    relatedKey = key
                )
            }

            val extraInTarget = targetPlaceholders - templatePlaceholders
            if (extraInTarget.isNotEmpty()) {
                diagnostics += ArbDiagnostic(
                    code = ArbDiagnosticCode.MISMATCHED_PLACEHOLDERS_IN_LOCALE,
                    severity = DiagnosticSeverity.WARNING,
                    message = "Unexpected placeholder(s) ${extraInTarget.joinToString(", ") { "{$it}" }} not present in '$templateFileName'",
                    span = entry.valueSpan,
                    relatedKey = key
                )
            }
        }

        return diagnostics
    }
}
