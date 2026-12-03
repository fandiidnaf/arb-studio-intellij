package dev.fandiidnaf.arbeditorintellij.core

data class ArbLocaleSnapshot(
    val fileId: String,
    val displayName: String,
    val isTemplate: Boolean,
    val document: ArbDocument,
    val diagnostics: List<ArbDiagnostic> = emptyList()
)

data class ArbTableRow(
    val key: String,
    val description: String,
    val valuesByFileId: Map<String, String?>,
    val isMissingInAnyLocale: Boolean,
    val hasIssues: Boolean,
    val cellIssuesByFileId: Map<String, List<String>> = emptyMap()
)

data class ArbTableFilter(
    val query: String = "",
    val onlyMissing: Boolean = false,
    val onlyIssues: Boolean = false
)

/**
 * Pure-Kotlin builder and filter engine for the multi-language ARB Table Editor.
 */
object ArbTableModelBuilder {

    fun buildRows(
        snapshots: List<ArbLocaleSnapshot>,
        validationOptions: ArbValidationOptions = ArbValidationOptions()
    ): List<ArbTableRow> {
        if (snapshots.isEmpty()) return emptyList()

        val template = snapshots.firstOrNull { it.isTemplate } ?: snapshots.first()

        // Preserve template key order first, then append extra keys from other locales
        val allKeys = linkedSetOf<String>()
        allKeys.addAll(template.document.messages.keys)
        for (snap in snapshots) {
            allKeys.addAll(snap.document.messages.keys)
        }

        // Precompute diagnostics per (fileId, key)
        val issuesByFileAndKey = hashMapOf<String, MutableMap<String, MutableList<String>>>()
        for (snap in snapshots) {
            val fileIssues = issuesByFileAndKey.getOrPut(snap.fileId) { hashMapOf() }
            val single = ArbValidator.validate(
                snap.document,
                validationOptions.copy(isTemplateFile = snap.isTemplate)
            )
            for (diag in single.diagnostics) {
                val k = diag.relatedKey ?: continue
                fileIssues.getOrPut(k) { mutableListOf() }.add(diag.message)
            }
            if (!snap.isTemplate) {
                val cross = ArbCrossFileValidator.validateAgainstTemplate(
                    template = template.document,
                    target = snap.document,
                    templateFileName = template.displayName,
                    targetAnchorSpan = snap.document.rootSpan
                )
                for (diag in cross) {
                    if (diag.code == ArbDiagnosticCode.MISSING_KEY_IN_LOCALE) continue
                    val k = diag.relatedKey ?: continue
                    fileIssues.getOrPut(k) { mutableListOf() }.add(diag.message)
                }
            }
        }

        return allKeys.map { key ->
            val description = template.document.metadata[key]?.description
                ?: snapshots.firstNotNullOfOrNull { it.document.metadata[key]?.description }
                ?: ""

            val values = linkedMapOf<String, String?>()
            val cellIssues = linkedMapOf<String, List<String>>()
            var missingAny = false
            var hasIssues = false

            for (snap in snapshots) {
                val msg = snap.document.messages[key]?.value
                values[snap.fileId] = msg
                if (msg == null) {
                    missingAny = true
                }
                val issues = issuesByFileAndKey[snap.fileId]?.get(key).orEmpty()
                if (issues.isNotEmpty()) {
                    hasIssues = true
                    cellIssues[snap.fileId] = issues
                }
            }

            ArbTableRow(
                key = key,
                description = description,
                valuesByFileId = values,
                isMissingInAnyLocale = missingAny,
                hasIssues = hasIssues,
                cellIssuesByFileId = cellIssues
            )
        }
    }

    fun filterRows(rows: List<ArbTableRow>, filter: ArbTableFilter): List<ArbTableRow> {
        val q = filter.query.trim().lowercase()
        return rows.filter { row ->
            if (filter.onlyMissing && !row.isMissingInAnyLocale) return@filter false
            if (filter.onlyIssues && !row.hasIssues) return@filter false
            if (q.isEmpty()) return@filter true

            row.key.lowercase().contains(q) ||
                row.description.lowercase().contains(q) ||
                row.valuesByFileId.values.any { it?.lowercase()?.contains(q) == true }
        }
    }
}
