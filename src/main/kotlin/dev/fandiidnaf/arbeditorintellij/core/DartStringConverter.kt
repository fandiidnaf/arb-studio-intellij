package dev.fandiidnaf.arbeditorintellij.core

data class ExtractedDartPlaceholder(
    val name: String,
    val expression: String
)

data class ConvertedDartString(
    val arbMessage: String,
    val placeholders: List<ExtractedDartPlaceholder>
)

/**
 * Pure-Kotlin converter from Dart string literal contents (supporting `$var`, `${expr}`, `\$`, and raw strings)
 * to ICU MessageFormat templates, ARB keys, and Flutter localization call expressions.
 */
object DartStringConverter {

    fun convert(rawLiteralText: String): ConvertedDartString {
        val (isRaw, inner) = unquoteDartString(rawLiteralText)
        if (isRaw) {
            return ConvertedDartString(arbMessage = inner, placeholders = emptyList())
        }

        val out = StringBuilder()
        val placeholders = mutableListOf<ExtractedDartPlaceholder>()
        val usedNames = linkedSetOf<String>()

        var i = 0
        while (i < inner.length) {
            val ch = inner[i]
            if (ch == '\\' && i + 1 < inner.length) {
                when (val next = inner[i + 1]) {
                    '$' -> {
                        out.append('$')
                        i += 2
                        continue
                    }
                    'n' -> {
                        out.append('\n')
                        i += 2
                        continue
                    }
                    't' -> {
                        out.append('\t')
                        i += 2
                        continue
                    }
                    'r' -> {
                        out.append('\r')
                        i += 2
                        continue
                    }
                    '\\', '\'', '"' -> {
                        out.append(next)
                        i += 2
                        continue
                    }
                }
            }

            if (ch == '$' && i + 1 < inner.length) {
                if (inner[i + 1] == '{') {
                    val closeIdx = findClosingBrace(inner, i + 2)
                    if (closeIdx != -1) {
                        val expr = inner.substring(i + 2, closeIdx).trim()
                        val pName = uniqueIdentifier(sanitizeExpressionToName(expr), usedNames)
                        placeholders += ExtractedDartPlaceholder(pName, expr)
                        out.append('{').append(pName).append('}')
                        i = closeIdx + 1
                        continue
                    }
                } else if (isIdentStart(inner[i + 1])) {
                    var j = i + 2
                    while (j < inner.length && isIdentPart(inner[j])) {
                        j++
                    }
                    val expr = inner.substring(i + 1, j)
                    val pName = uniqueIdentifier(expr, usedNames)
                    placeholders += ExtractedDartPlaceholder(pName, expr)
                    out.append('{').append(pName).append('}')
                    i = j
                    continue
                }
            }

            out.append(ch)
            i++
        }

        return ConvertedDartString(arbMessage = out.toString(), placeholders = placeholders)
    }

    fun suggestKey(arbMessage: String, existingKeys: Set<String> = emptySet()): String {
        val words = arbMessage
            .replace(Regex("\\{[^}]*\\}"), " ")
            .split(Regex("[^a-zA-Z0-9]+"))
            .filter { it.isNotBlank() }
            .take(4)

        val base = if (words.isEmpty()) {
            "localizedText"
        } else {
            words.mapIndexed { idx, word ->
                val lower = word.lowercase()
                if (idx == 0) lower else lower.replaceFirstChar { it.uppercaseChar() }
            }.joinToString("").let { candidate ->
                if (candidate.first().isDigit()) "text$candidate" else candidate
            }
        }

        if (base !in existingKeys) return base
        var n = 2
        while ("$base$n" in existingKeys) n++
        return "$base$n"
    }

    fun defaultCallTemplate(config: L10nConfig): String {
        val bang = if (!config.isFlutterIntl && config.nullableGetter) "!" else ""
        return "${config.outputClass}.of(context)$bang.{key}"
    }

    fun buildDartCall(
        config: L10nConfig,
        key: String,
        placeholders: List<ExtractedDartPlaceholder>,
        useNullAssertion: Boolean = !config.isFlutterIntl && config.nullableGetter,
        customCallTemplate: String? = null
    ): String {
        val args = placeholders.joinToString(", ") { it.expression }
        val tpl = customCallTemplate?.trim()?.takeIf { it.isNotEmpty() }
        if (tpl != null) {
            if ("{args}" in tpl) {
                val base = tpl.replace("{key}", key).replace("{args}", args)
                return if (placeholders.isEmpty()) base.replace("()", "") else base
            }
            val keyWithArgs = if (placeholders.isEmpty()) key else "$key($args)"
            return if ("{key}" in tpl) {
                tpl.replace("{key}", keyWithArgs)
            } else {
                val cleanPrefix = tpl.trimEnd('.')
                "$cleanPrefix.$keyWithArgs"
            }
        }

        val accessor = if (useNullAssertion) {
            "${config.outputClass}.of(context)!.$key"
        } else {
            "${config.outputClass}.of(context).$key"
        }
        if (placeholders.isEmpty()) return accessor
        return "$accessor($args)"
    }

    fun extractReceiverPrefix(callTemplate: String?): String? {
        val tpl = callTemplate?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val keyIdx = tpl.indexOf(".{key}")
        if (keyIdx > 0) return tpl.substring(0, keyIdx).trim()
        val bareIdx = tpl.indexOf("{key}")
        if (bareIdx > 0) return tpl.substring(0, bareIdx).trimEnd('.').trim()
        return tpl.trimEnd('.').trim().ifEmpty { null }
    }

    private fun unquoteDartString(raw: String): Pair<Boolean, String> {
        var s = raw.trim()
        val isRaw = s.startsWith("r") && s.length >= 3 && (s[1] == '\'' || s[1] == '"')
        if (isRaw) s = s.substring(1)
        return when {
            s.startsWith("\"\"\"") && s.endsWith("\"\"\"") && s.length >= 6 ->
                isRaw to s.substring(3, s.length - 3)
            s.startsWith("'''") && s.endsWith("'''") && s.length >= 6 ->
                isRaw to s.substring(3, s.length - 3)
            (s.startsWith("\"") && s.endsWith("\"")) || (s.startsWith("'") && s.endsWith("'")) && s.length >= 2 ->
                isRaw to s.substring(1, s.length - 1)
            else -> isRaw to s
        }
    }

    private fun findClosingBrace(s: String, start: Int): Int {
        var depth = 1
        var i = start
        while (i < s.length) {
            when (s[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return i
                }
            }
            i++
        }
        return -1
    }

    private fun sanitizeExpressionToName(expr: String): String {
        val parts = expr.split(Regex("[^a-zA-Z0-9]+")).filter { it.isNotBlank() }
        if (parts.isEmpty()) return "arg"
        val camel = parts.mapIndexed { idx, p ->
            if (idx == 0) p.replaceFirstChar { it.lowercaseChar() }
            else p.replaceFirstChar { it.uppercaseChar() }
        }.joinToString("")
        return if (camel.first().isDigit()) "arg$camel" else camel
    }

    private fun uniqueIdentifier(base: String, used: MutableSet<String>): String {
        if (used.add(base)) return base
        var idx = 2
        while (!used.add("$base$idx")) idx++
        return "$base$idx"
    }

    private fun isIdentStart(c: Char): Boolean = c.isLetter() || c == '_'
    private fun isIdentPart(c: Char): Boolean = c.isLetterOrDigit() || c == '_'
}
