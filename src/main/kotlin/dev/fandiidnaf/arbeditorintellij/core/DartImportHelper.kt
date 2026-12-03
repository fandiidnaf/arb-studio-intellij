package dev.fandiidnaf.arbeditorintellij.core

/**
 * Pure-Kotlin helper for resolving Dart localization import URIs and sorting Dart import directives
 * according to Dart's `directives_ordering` convention (`dart:` -> `package:flutter/` -> `package:` -> relative).
 */
object DartImportHelper {

    fun resolveImportUri(
        config: L10nConfig,
        pubspecName: String?,
        customImportUri: String?,
        generatedFileExistsOnDisk: Boolean = false
    ): String {
        val override = customImportUri?.trim()?.takeIf { it.isNotEmpty() }
        if (override != null) return override

        val fileName = config.outputLocalizationFile.trim().ifEmpty { "app_localizations.dart" }
        val nonSynthetic = !config.syntheticPackage || config.outputDir != null || generatedFileExistsOnDisk
        if (nonSynthetic) {
            val targetDir = (config.outputDir ?: config.arbDir)
                .trim()
                .replace('\\', '/')
                .removePrefix("./")
                .trimEnd('/')
            val relUnderLib = when {
                targetDir == "lib" -> fileName
                targetDir.startsWith("lib/") -> "${targetDir.removePrefix("lib/")}/$fileName"
                else -> "$targetDir/$fileName"
            }
            if (!pubspecName.isNullOrBlank()) {
                return "package:$pubspecName/$relUnderLib"
            }
            return relUnderLib
        }

        if (config.isFlutterIntl) {
            return if (!pubspecName.isNullOrBlank()) {
                "package:$pubspecName/generated/l10n.dart"
            } else {
                "generated/l10n.dart"
            }
        }

        return "package:flutter_gen/gen_l10n/$fileName"
    }

    fun normalizeUriForComparison(uri: String): String =
        uri.trim().removeSurrounding("'").removeSurrounding("\"")

    fun compareImportUris(aRaw: String, bRaw: String): Int {
        val a = normalizeUriForComparison(aRaw)
        val b = normalizeUriForComparison(bRaw)
        val groupCmp = importGroupRank(a).compareTo(importGroupRank(b))
        if (groupCmp != 0) return groupCmp
        return a.compareTo(b, ignoreCase = false)
    }

    /**
     * Returns the 0-based index in [existingUris] before which [newUri] should be inserted
     * to maintain alphabetical Dart `directives_ordering`. Returns `null` if already imported.
     */
    fun computeInsertionIndex(existingUris: List<String>, newUri: String): Int? {
        val normalizedNew = normalizeUriForComparison(newUri)
        if (existingUris.any { normalizeUriForComparison(it) == normalizedNew }) {
            return null
        }
        val idx = existingUris.indexOfFirst { existing ->
            compareImportUris(normalizedNew, existing) < 0
        }
        return if (idx == -1) existingUris.size else idx
    }

    private fun importGroupRank(uri: String): Int = when {
        uri.startsWith("dart:") -> 0
        uri.startsWith("package:flutter/") -> 1
        uri.startsWith("package:") -> 2
        else -> 3
    }
}
