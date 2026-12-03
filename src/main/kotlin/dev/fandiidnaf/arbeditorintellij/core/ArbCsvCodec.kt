package dev.fandiidnaf.arbeditorintellij.core

data class ArbCsvImportRow(
    val key: String,
    val description: String?,
    val translationsByFileName: Map<String, String>
)

data class ArbCsvImportResult(
    val localeFileColumns: List<String>,
    val rows: List<ArbCsvImportRow>,
    val warnings: List<String>
)

/**
 * Pure-Kotlin RFC 4180 CSV codec (UTF-8 with BOM for Excel compatibility)
 * used to export and import multi-language ARB translation tables.
 */
object ArbCsvCodec {

    const val UTF8_BOM = "\uFEFF"

    fun export(
        localeFiles: List<Pair<String, String>>, // (fileId, fileName)
        rows: List<ArbTableRow>,
        includeBom: Boolean = true
    ): String {
        val sb = StringBuilder()
        if (includeBom) sb.append(UTF8_BOM)

        val headers = listOf("Key", "Description") + localeFiles.map { it.second }
        appendCsvRecord(sb, headers)

        for (row in rows) {
            val fields = mutableListOf(row.key, row.description)
            for ((fileId, _) in localeFiles) {
                fields += row.valuesByFileId[fileId].orEmpty()
            }
            appendCsvRecord(sb, fields)
        }
        return sb.toString()
    }

    fun parse(csvContent: String): ArbCsvImportResult {
        val clean = csvContent.removePrefix(UTF8_BOM)
        val records = parseRfc4180(clean)
        if (records.isEmpty()) {
            return ArbCsvImportResult(emptyList(), emptyList(), listOf("CSV file is empty"))
        }

        val header = records.first().map { it.trim() }
        if (header.isEmpty() || !header[0].equals("Key", ignoreCase = true)) {
            return ArbCsvImportResult(
                emptyList(),
                emptyList(),
                listOf("Expected first column header to be 'Key', found '${header.firstOrNull().orEmpty()}'")
            )
        }

        val hasDescriptionCol = header.size >= 2 && header[1].equals("Description", ignoreCase = true)
        val localeStartIdx = if (hasDescriptionCol) 2 else 1
        val localeColumns = header.drop(localeStartIdx).filter { it.isNotEmpty() }
        val warnings = mutableListOf<String>()
        val parsedRows = mutableListOf<ArbCsvImportRow>()

        for (lineIdx in 1 until records.size) {
            val record = records[lineIdx]
            if (record.all { it.isBlank() }) continue
            val key = record.getOrNull(0)?.trim().orEmpty()
            if (key.isEmpty()) {
                warnings += "Skipped row ${lineIdx + 1}: empty key"
                continue
            }
            val desc = if (hasDescriptionCol) record.getOrNull(1) else null
            val translations = linkedMapOf<String, String>()
            for ((colOffset, fileName) in localeColumns.withIndex()) {
                val cellValue = record.getOrNull(localeStartIdx + colOffset) ?: ""
                if (cellValue.isNotEmpty()) {
                    translations[fileName] = cellValue
                }
            }
            parsedRows += ArbCsvImportRow(key, desc, translations)
        }

        return ArbCsvImportResult(localeColumns, parsedRows, warnings)
    }

    private fun appendCsvRecord(sb: StringBuilder, fields: List<String>) {
        fields.forEachIndexed { idx, field ->
            if (idx > 0) sb.append(',')
            sb.append(escapeCsvField(field))
        }
        sb.append("\r\n")
    }

    private fun escapeCsvField(value: String): String {
        val needsQuotes = value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        if (!needsQuotes) return value
        return "\"${value.replace("\"", "\"\"")}\""
    }

    private fun parseRfc4180(input: String): List<List<String>> {
        val records = mutableListOf<List<String>>()
        var currentRecord = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0

        while (i < input.length) {
            val ch = input[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < input.length && input[i + 1] == '"') {
                        field.append('"')
                        i += 2
                    } else {
                        inQuotes = false
                        i++
                    }
                } else {
                    field.append(ch)
                    i++
                }
            } else {
                when (ch) {
                    '"' -> {
                        inQuotes = true
                        i++
                    }
                    ',' -> {
                        currentRecord += field.toString()
                        field.clear()
                        i++
                    }
                    '\r' -> {
                        if (i + 1 < input.length && input[i + 1] == '\n') i++
                        currentRecord += field.toString()
                        field.clear()
                        records += currentRecord
                        currentRecord = mutableListOf()
                        i++
                    }
                    '\n' -> {
                        currentRecord += field.toString()
                        field.clear()
                        records += currentRecord
                        currentRecord = mutableListOf()
                        i++
                    }
                    else -> {
                        field.append(ch)
                        i++
                    }
                }
            }
        }

        if (field.isNotEmpty() || currentRecord.isNotEmpty()) {
            currentRecord += field.toString()
            records += currentRecord
        }
        return records
    }
}
