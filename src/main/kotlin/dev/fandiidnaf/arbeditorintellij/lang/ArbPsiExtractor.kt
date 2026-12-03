package dev.fandiidnaf.arbeditorintellij.lang

import com.intellij.json.psi.JsonFile
import com.intellij.json.psi.JsonObject
import com.intellij.json.psi.JsonProperty
import com.intellij.json.psi.JsonStringLiteral
import com.intellij.openapi.util.TextRange
import dev.fandiidnaf.arbeditorintellij.core.ArbDocument
import dev.fandiidnaf.arbeditorintellij.core.ArbMessageEntry
import dev.fandiidnaf.arbeditorintellij.core.ArbMetadataDef
import dev.fandiidnaf.arbeditorintellij.core.ArbPlaceholderDef
import dev.fandiidnaf.arbeditorintellij.core.TextSpan

/**
 * Maps an IntelliJ [JsonFile] PSI tree into our pure-Kotlin [ArbDocument] model,
 * preserving exact document offsets for diagnostics and quick-fixes.
 */
object ArbPsiExtractor {

    data class ExtractedArbPsi(
        val document: ArbDocument,
        val rootObject: JsonObject?,
        val messageProperties: Map<String, JsonProperty>,
        val metadataProperties: Map<String, JsonProperty>
    )

    fun extract(jsonFile: JsonFile): ExtractedArbPsi {
        val rootObj = jsonFile.topLevelValue as? JsonObject
            ?: return ExtractedArbPsi(ArbDocument(locale = null), null, emptyMap(), emptyMap())

        var locale: String? = null
        val globals = linkedMapOf<String, TextSpan>()
        val messages = linkedMapOf<String, ArbMessageEntry>()
        val metadata = linkedMapOf<String, ArbMetadataDef>()
        val messageProps = linkedMapOf<String, JsonProperty>()
        val metaProps = linkedMapOf<String, JsonProperty>()

        for (prop in rootObj.propertyList) {
            val name = prop.name
            val keySpan = prop.nameElement.textRange.toSpan()
            when {
                name.startsWith("@@") -> {
                    globals[name] = keySpan
                    if (name == "@@locale") {
                        locale = (prop.value as? JsonStringLiteral)?.value
                    }
                }

                name.startsWith("@") -> {
                    val baseKey = name.removePrefix("@")
                    metaProps[baseKey] = prop
                    val metaObj = prop.value as? JsonObject
                    val description = (metaObj?.findProperty("description")?.value as? JsonStringLiteral)?.value
                    val placeholders = extractPlaceholders(metaObj)
                    metadata[baseKey] = ArbMetadataDef(
                        key = baseKey,
                        description = description,
                        placeholders = placeholders,
                        span = prop.nameElement.textRange.toSpan()
                    )
                }

                else -> {
                    messageProps[name] = prop
                    val strLit = prop.value as? JsonStringLiteral
                    if (strLit != null) {
                        val contentRange = contentRangeOf(strLit)
                        messages[name] = ArbMessageEntry(
                            key = name,
                            value = strLit.value,
                            keySpan = keySpan,
                            valueSpan = contentRange.toSpan()
                        )
                    }
                }
            }
        }

        val anchorSpan = rootObj.firstChild?.textRange?.toSpan() ?: rootObj.textRange.toSpan()
        return ExtractedArbPsi(
            document = ArbDocument(
                locale = locale,
                globalAttributes = globals,
                messages = messages,
                metadata = metadata,
                rootSpan = anchorSpan
            ),
            rootObject = rootObj,
            messageProperties = messageProps,
            metadataProperties = metaProps
        )
    }

    private fun extractPlaceholders(metaObj: JsonObject?): Map<String, ArbPlaceholderDef> {
        val placeholdersObj = metaObj?.findProperty("placeholders")?.value as? JsonObject
            ?: return emptyMap()
        val result = linkedMapOf<String, ArbPlaceholderDef>()
        for (pProp in placeholdersObj.propertyList) {
            val pObj = pProp.value as? JsonObject
            val formatLit = pObj?.findProperty("format")?.value as? JsonStringLiteral
            val optObj = pObj?.findProperty("optionalParameters")?.value as? JsonObject
            val optParams = linkedMapOf<String, TextSpan>()
            if (optObj != null) {
                for (optProp in optObj.propertyList) {
                    optParams[optProp.name] = optProp.nameElement.textRange.toSpan()
                }
            }
            val customDate = (pObj?.findProperty("isCustomDateFormat")?.value as? JsonStringLiteral)
                ?.value?.equals("true", ignoreCase = true) == true
            result[pProp.name] = ArbPlaceholderDef(
                name = pProp.name,
                type = (pObj?.findProperty("type")?.value as? JsonStringLiteral)?.value,
                format = formatLit?.value,
                example = (pObj?.findProperty("example")?.value as? JsonStringLiteral)?.value,
                span = pProp.nameElement.textRange.toSpan(),
                formatSpan = formatLit?.textRange?.toSpan(),
                optionalParameters = optParams,
                isCustomDateFormat = customDate
            )
        }
        return result
    }

    /**
     * Maps an offset span inside [JsonStringLiteral.getValue] (unescaped string)
     * back to the exact file [TextRange] inside the raw JSON string literal.
     * Falls back cleanly if the string contains JSON escapes (e.g. \n, \", \uXXXX).
     */
    fun mapUnescapedSpanToFileRange(literal: JsonStringLiteral, span: TextSpan): TextRange {
        val rawText = literal.text
        if (rawText.length < 2) return literal.textRange
        val literalStart = literal.textRange.startOffset
        val fragments = literal.textFragments
        if (fragments.isEmpty()) {
            val innerStart = (literalStart + 1 + span.start).coerceIn(literal.textRange.startOffset, literal.textRange.endOffset)
            val innerEnd = (literalStart + 1 + span.end).coerceIn(innerStart, literal.textRange.endOffset)
            return TextRange(innerStart, innerEnd)
        }

        var unescapedCursor = 0
        var mappedStart: Int? = null
        var mappedEnd: Int? = null

        for (pair in fragments) {
            val fragRange = pair.first // relative to literal.text
            val unescaped = pair.second
            val fragStartInDoc = literalStart + fragRange.startOffset
            val fragEndInDoc = literalStart + fragRange.endOffset
            val nextCursor = unescapedCursor + unescaped.length

            if (mappedStart == null && span.start in unescapedCursor..nextCursor) {
                val delta = span.start - unescapedCursor
                mappedStart = if (fragRange.length == unescaped.length) {
                    fragStartInDoc + delta
                } else {
                    fragStartInDoc
                }
            }
            if (mappedEnd == null && span.end in unescapedCursor..nextCursor) {
                val delta = span.end - unescapedCursor
                mappedEnd = if (fragRange.length == unescaped.length) {
                    fragStartInDoc + delta
                } else {
                    fragEndInDoc
                }
            }
            unescapedCursor = nextCursor
        }

        val start = (mappedStart ?: (literalStart + 1)).coerceIn(literal.textRange.startOffset, literal.textRange.endOffset)
        val end = (mappedEnd ?: (literal.textRange.endOffset - 1)).coerceIn(start, literal.textRange.endOffset)
        return TextRange(start, end)
    }

    private fun contentRangeOf(literal: JsonStringLiteral): TextRange {
        val r = literal.textRange
        return if (r.length >= 2) TextRange(r.startOffset + 1, r.endOffset - 1) else r
    }

    private fun TextRange.toSpan(): TextSpan = TextSpan(startOffset, endOffset)
}
