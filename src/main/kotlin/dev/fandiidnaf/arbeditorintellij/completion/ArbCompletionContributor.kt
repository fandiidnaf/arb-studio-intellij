package dev.fandiidnaf.arbeditorintellij.completion

import com.intellij.codeInsight.completion.CompletionContributor
import com.intellij.codeInsight.completion.CompletionParameters
import com.intellij.codeInsight.completion.CompletionProvider
import com.intellij.codeInsight.completion.CompletionResultSet
import com.intellij.codeInsight.completion.CompletionType
import com.intellij.codeInsight.completion.InsertHandler
import com.intellij.codeInsight.completion.InsertionContext
import com.intellij.codeInsight.completion.PrioritizedLookupElement
import com.intellij.codeInsight.lookup.LookupElement
import com.intellij.codeInsight.lookup.LookupElementBuilder
import com.intellij.codeInsight.template.TemplateManager
import com.intellij.codeInsight.template.impl.ConstantNode
import com.intellij.json.psi.JsonFile
import com.intellij.json.psi.JsonObject
import com.intellij.json.psi.JsonProperty
import com.intellij.json.psi.JsonStringLiteral
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.patterns.PlatformPatterns
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.codeStyle.CodeStyleManager
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.util.ProcessingContext
import dev.fandiidnaf.arbeditorintellij.core.FlutterFormatCatalog
import dev.fandiidnaf.arbeditorintellij.core.IcuBranchKind
import dev.fandiidnaf.arbeditorintellij.core.IcuBranchingNode
import dev.fandiidnaf.arbeditorintellij.core.IcuMessageParser
import dev.fandiidnaf.arbeditorintellij.documentation.ArbDocTopic
import dev.fandiidnaf.arbeditorintellij.lang.ArbFileType
import dev.fandiidnaf.arbeditorintellij.lang.ArbIcons
import dev.fandiidnaf.arbeditorintellij.project.ArbProjectService

/**
 * Provides context-aware completions inside ARB files:
 * - Smart `@key` metadata block suggestions for undocumented keys in the primary template ARB
 * - Generic Tab-stop ICU templates (`select`, `plural`, `selectordinal`) & plural/select branch selectors
 * - Type-filtered `format` & format-filtered `optionalParameters` completions with Quick Documentation popups
 */
class ArbCompletionContributor : CompletionContributor() {

    init {
        extend(
            CompletionType.BASIC,
            PlatformPatterns.psiElement().inside(JsonObject::class.java),
            object : CompletionProvider<CompletionParameters>() {
                override fun addCompletions(
                    parameters: CompletionParameters,
                    context: ProcessingContext,
                    result: CompletionResultSet
                ) {
                    val psiFile = parameters.position.containingFile as? JsonFile ?: return
                    val originalVf = parameters.originalFile.virtualFile
                    if (!ArbFileType.isArbFile(originalVf)) return

                    val literal = PsiTreeUtil.getParentOfType(parameters.position, JsonStringLiteral::class.java, false)
                    if (literal != null) {
                        handleInsideStringLiteral(psiFile, originalVf, literal, parameters.offset, result)
                    } else {
                        handleOutsideStringInObject(psiFile, originalVf, parameters, result)
                    }
                }
            }
        )
    }

    private fun handleOutsideStringInObject(
        file: JsonFile,
        originalVf: VirtualFile?,
        parameters: CompletionParameters,
        result: CompletionResultSet
    ) {
        val rootObj = file.topLevelValue as? JsonObject ?: return
        val parentObj = PsiTreeUtil.getParentOfType(parameters.position, JsonObject::class.java, false) ?: return
        if (parentObj !== rootObj) return

        val parentProp = PsiTreeUtil.getParentOfType(parameters.position, JsonProperty::class.java, false)
        if (parentProp != null && parentProp.nameElement !== parameters.position) return

        suggestMissingMetadataBlocks(file, originalVf, rootObj, parameters.offset, insideQuotes = false, result)
    }

    private fun handleInsideStringLiteral(
        file: JsonFile,
        originalVf: VirtualFile?,
        literal: JsonStringLiteral,
        offset: Int,
        result: CompletionResultSet
    ) {
        val rootObj = file.topLevelValue as? JsonObject ?: return
        val parent = literal.parent

        val enclosingObj = PsiTreeUtil.getParentOfType(literal, JsonObject::class.java)
        if (parent === rootObj || (parent !is JsonProperty && enclosingObj === rootObj)) {
            suggestMissingMetadataBlocks(file, originalVf, rootObj, offset, insideQuotes = true, result)
            return
        }

        // Typing a new key inside a nested object before `:` is typed (e.g. `"optionalParameters": { "<caret>" }`)
        if (parent !is JsonProperty && enclosingObj != null) {
            suggestNestedObjectKeys(rootObj, enclosingObj, result)
            return
        }

        val prop = parent as? JsonProperty ?: return
        val isTopLevel = prop.parent === rootObj

        if (isTopLevel && prop.nameElement === literal) {
            if (prop.name.startsWith("@") || literal.text.startsWith("\"@")) {
                suggestMissingMetadataBlocks(file, originalVf, rootObj, offset, insideQuotes = true, result)
            }
            return
        }

        if (isTopLevel && prop.value === literal && !prop.name.startsWith("@")) {
            suggestIcuInsideMessage(prop, literal, offset, result)
            return
        }

        if (prop.nameElement === literal) {
            val parentObj = prop.parent as? JsonObject ?: return
            suggestNestedObjectKeys(rootObj, parentObj, result)
            return
        }

        if (prop.value === literal) {
            val placeholderObj = prop.parent as? JsonObject
            when (prop.name) {
                "type" -> {
                    for (spec in FlutterFormatCatalog.PLACEHOLDER_TYPES) {
                        result.addElement(
                            LookupElementBuilder.create(ArbDocTopic.TypeTopic(spec.name), spec.name)
                                .withTypeText("Dart ${spec.name}", true)
                                .withTailText("  (${spec.outputPreview})", true)
                                .withIcon(ArbIcons.FILE)
                        )
                    }
                }

                "format" -> {
                    val siblingType = (placeholderObj?.findProperty("type")?.value as? JsonStringLiteral)?.value
                    val specs = FlutterFormatCatalog.formatsForType(siblingType)
                    for (spec in specs) {
                        result.addElement(
                            LookupElementBuilder.create(ArbDocTopic.FormatTopic(spec.name), spec.name)
                                .withTypeText("Type: ${spec.compatibleTypes.joinToString("/")}", true)
                                .withTailText("  (${spec.outputExample})", true)
                                .withIcon(ArbIcons.FILE)
                        )
                    }
                }
            }
        }
    }

    private fun suggestNestedObjectKeys(
        rootObj: JsonObject,
        parentObj: JsonObject,
        result: CompletionResultSet
    ) {
        val grandProp = parentObj.parent as? JsonProperty
        when {
            grandProp?.name?.startsWith("@") == true && !grandProp.name.startsWith("@@") -> {
                addKeys(result, METADATA_KEYS, "ARB metadata")
            }

            grandProp?.name == "placeholders" -> {
                val metaProp = grandProp.parent?.parent as? JsonProperty
                val baseKey = metaProp?.name?.removePrefix("@")
                val msgLit = baseKey?.let { rootObj.findProperty(it)?.value as? JsonStringLiteral }
                if (msgLit != null) {
                    val used = IcuMessageParser(msgLit.value).parse().placeholders
                    addKeys(result, used.toList(), "Used in '$baseKey'")
                }
            }

            (grandProp?.parent as? JsonObject)?.parent.let { it is JsonProperty && it.name == "placeholders" } -> {
                for (field in PLACEHOLDER_FIELDS) {
                    val element = if (field == "optionalParameters") {
                        LookupElementBuilder.create(ArbDocTopic.OptionalParametersBlockTopic, field)
                            .withTypeText("NumberFormat args (affects Dart code)", true)
                            .withIcon(ArbIcons.FILE)
                    } else {
                        LookupElementBuilder.create(field)
                            .withTypeText("Placeholder field", true)
                    }
                    result.addElement(element)
                }
            }

            grandProp?.name == "optionalParameters" -> {
                val placeholderObj = grandProp.parent as? JsonObject
                val siblingType = (placeholderObj?.findProperty("type")?.value as? JsonStringLiteral)?.value
                val siblingFormat = (placeholderObj?.findProperty("format")?.value as? JsonStringLiteral)?.value
                val specs = FlutterFormatCatalog.optionalParamsFor(siblingType, siblingFormat)
                for (spec in specs) {
                    result.addElement(
                        LookupElementBuilder.create(ArbDocTopic.OptionalParameterTopic(spec.name), spec.name)
                            .withTypeText("${spec.valueType} — ${spec.summary.take(36)}...", true)
                            .withIcon(ArbIcons.FILE)
                    )
                }
            }
        }
    }

    private fun suggestMissingMetadataBlocks(
        file: JsonFile,
        originalVf: VirtualFile?,
        rootObj: JsonObject,
        offset: Int,
        insideQuotes: Boolean,
        result: CompletionResultSet
    ) {
        if (originalVf != null) {
            val ctx = ArbProjectService.getInstance(file.project).resolveContextFor(originalVf)
            if (ctx.templateFile != null && ctx.templateFile != originalVf) return
        }

        val props = rootObj.propertyList
        val existingMetadata = props
            .filter { it.name.startsWith("@") && !it.name.startsWith("@@") }
            .map { it.name.removePrefix("@") }
            .toSet()

        val undocumented = props.filter { !it.name.startsWith("@") && it.name !in existingMetadata }
        if (undocumented.isEmpty()) return

        val nearestAboveKey = undocumented
            .filter { it.textRange.endOffset <= offset }
            .maxByOrNull { it.textRange.endOffset }
            ?.name

        val matcherResult = if (insideQuotes) {
            val lit = PsiTreeUtil.getParentOfType(file.findElementAt((offset - 1).coerceAtLeast(0)), JsonStringLiteral::class.java, false)
            val typed = lit?.text?.let { raw ->
                val rel = (offset - lit.textRange.startOffset).coerceIn(1, raw.length)
                raw.substring(1, rel)
            }.orEmpty()
            result.withPrefixMatcher(typed)
        } else {
            val docText = file.viewProvider.document?.charsSequence
            val typed = if (docText != null && offset > 0) {
                var start = offset
                while (start > 0 && (docText[start - 1].isLetterOrDigit() || docText[start - 1] in charArrayOf('@', '_'))) {
                    start--
                }
                docText.subSequence(start, offset).toString()
            } else {
                ""
            }
            result.withPrefixMatcher(typed)
        }

        for (msgProp in undocumented) {
            val key = msgProp.name
            val msgText = (msgProp.value as? JsonStringLiteral)?.value.orEmpty()
            val parsed = IcuMessageParser(msgText).parse()
            val tail = if (parsed.placeholders.isEmpty()) {
                "Add metadata block"
            } else {
                "Add metadata (${parsed.placeholders.joinToString(", ")})"
            }

            val element = LookupElementBuilder.create("@$key")
                .withIcon(ArbIcons.FILE)
                .withTypeText(tail, true)
                .withInsertHandler(MetadataBlockInsertHandler(key, msgText, parsed.placeholders.toList(), insideQuotes))

            val priority = if (key == nearestAboveKey) 200.0 else 50.0
            matcherResult.addElement(PrioritizedLookupElement.withPriority(element, priority))
        }
    }

    private fun suggestIcuInsideMessage(
        msgProp: JsonProperty,
        literal: JsonStringLiteral,
        offset: Int,
        result: CompletionResultSet
    ) {
        val rootObj = msgProp.parent as? JsonObject ?: return
        val metaObj = rootObj.findProperty("@${msgProp.name}")?.value as? JsonObject
        val placeholdersObj = metaObj?.findProperty("placeholders")?.value as? JsonObject

        val relOffset = (offset - literal.textRange.startOffset).coerceAtLeast(0)
        val prefixBeforeCursor = literal.text.substring(0, relOffset.coerceAtMost(literal.text.length))
        val lastOpen = prefixBeforeCursor.lastIndexOf('{')
        val lastClose = prefixBeforeCursor.lastIndexOf('}')
        val insideBraces = lastOpen > lastClose

        val customResult = if (insideBraces) {
            val afterBrace = prefixBeforeCursor.substring(lastOpen + 1)
            val afterComma = afterBrace.substringAfterLast(',', afterBrace).trimStart()
            result.withPrefixMatcher(afterComma)
        } else {
            result
        }

        if (placeholdersObj != null) {
            for (pProp in placeholdersObj.propertyList) {
                val pObj = pProp.value as? JsonObject
                val typeStr = (pObj?.findProperty("type")?.value as? JsonStringLiteral)?.value ?: "Object"
                val insertText = if (insideBraces) pProp.name else "{${pProp.name}}"
                customResult.addElement(
                    PrioritizedLookupElement.withPriority(
                        LookupElementBuilder.create(ArbDocTopic.TypeTopic(typeStr), insertText)
                            .withPresentableText("{${pProp.name}}")
                            .withTypeText(typeStr, true)
                            .withIcon(ArbIcons.FILE),
                        100.0
                    )
                )
            }
        }

        val activeBraceContent = if (insideBraces) prefixBeforeCursor.substring(lastOpen + 1) else ""
        if (insideBraces && ',' in activeBraceContent) {
            val lower = activeBraceContent.lowercase()
            when {
                "plural" in lower || "selectordinal" in lower -> {
                    for (selector in PLURAL_BRANCH_SELECTORS) {
                        customResult.addElement(
                            LookupElementBuilder.create(ArbDocTopic.PluralCategoryTopic(selector), selector)
                                .withTypeText("ICU plural selector", true)
                                .withInsertHandler(BranchSelectorInsertHandler(selector))
                        )
                    }
                }
                "select" in lower -> {
                    for (selector in SELECT_BRANCH_SELECTORS) {
                        customResult.addElement(
                            LookupElementBuilder.create(ArbDocTopic.IcuSnippetTopic("icu-select"), selector)
                                .withTypeText("ICU select branch", true)
                                .withInsertHandler(BranchSelectorInsertHandler(selector))
                        )
                    }
                }
                else -> {
                    addKeys(customResult, ICU_ARG_TYPES, "ICU format type")
                }
            }
        } else if (!insideBraces) {
            for (templateDef in ICU_TAB_TEMPLATES) {
                customResult.addElement(
                    LookupElementBuilder.create(ArbDocTopic.IcuSnippetTopic(templateDef.docKey), templateDef.lookup)
                        .withPresentableText(templateDef.label)
                        .withTypeText(templateDef.tail, true)
                        .withIcon(ArbIcons.FILE)
                        .withInsertHandler(IcuTabTemplateInsertHandler(templateDef))
                )
            }
        }
    }

    private fun addKeys(result: CompletionResultSet, keys: List<String>, tail: String) {
        for (k in keys) {
            result.addElement(
                LookupElementBuilder.create(k)
                    .withTypeText(tail, true)
            )
        }
    }

    private data class IcuTabTemplateDef(
        val docKey: String,
        val lookup: String,
        val label: String,
        val tail: String,
        val pattern: String,
        val variables: List<Pair<String, String>>
    )

    private class IcuTabTemplateInsertHandler(
        private val def: IcuTabTemplateDef
    ) : InsertHandler<LookupElement> {
        override fun handleInsert(context: InsertionContext, item: LookupElement) {
            val document = context.document
            document.deleteString(context.startOffset, context.tailOffset)
            PsiDocumentManager.getInstance(context.project).commitDocument(document)

            val manager = TemplateManager.getInstance(context.project)
            val template = manager.createTemplate("", "").apply {
                isToReformat = false
            }
            var cursor = 0
            val pattern = def.pattern
            while (cursor < pattern.length) {
                val dollarStart = pattern.indexOf('$', cursor)
                if (dollarStart == -1) {
                    template.addTextSegment(pattern.substring(cursor))
                    break
                }
                if (dollarStart > cursor) {
                    template.addTextSegment(pattern.substring(cursor, dollarStart))
                }
                val dollarEnd = pattern.indexOf('$', dollarStart + 1)
                if (dollarEnd == -1) {
                    template.addTextSegment(pattern.substring(dollarStart))
                    break
                }
                val varName = pattern.substring(dollarStart + 1, dollarEnd)
                val defaultVal = def.variables.firstOrNull { it.first == varName }?.second ?: varName
                template.addVariable(varName, ConstantNode(defaultVal), ConstantNode(defaultVal), true)
                cursor = dollarEnd + 1
            }

            context.editor.caretModel.moveToOffset(context.startOffset)
            manager.startTemplate(context.editor, template)
        }
    }

    private class BranchSelectorInsertHandler(private val selector: String) : InsertHandler<LookupElement> {
        override fun handleInsert(context: InsertionContext, item: LookupElement) {
            if (selector.endsWith("{}")) {
                val caretOffset = context.tailOffset - 1
                context.editor.caretModel.moveToOffset(caretOffset)
            }
        }
    }

    private class MetadataBlockInsertHandler(
        private val key: String,
        private val messageText: String,
        private val placeholders: List<String>,
        private val insideQuotes: Boolean
    ) : InsertHandler<LookupElement> {
        override fun handleInsert(context: InsertionContext, item: LookupElement) {
            val document = context.document
            val parsed = IcuMessageParser(messageText).parse()

            val placeholdersBlock = if (placeholders.isEmpty()) {
                ""
            } else {
                val items = placeholders.joinToString(",\n") { p ->
                    val isBranchInt = parsed.nodes.any {
                        it is IcuBranchingNode && it.name == p &&
                            (it.kind == IcuBranchKind.PLURAL || it.kind == IcuBranchKind.SELECT_ORDINAL)
                    }
                    val pType = if (isBranchInt) "int" else "String"
                    """    "$p": {
      "type": "$pType"
    }"""
                }
                """,
  "placeholders": {
$items
  }"""
            }

            val bodyJson = """{
  "description": ""$placeholdersBlock
}"""
            val replacement = if (insideQuotes) {
                "@$key\": $bodyJson"
            } else {
                "\"@$key\": $bodyJson"
            }

            val start = context.startOffset
            var end = context.tailOffset
            if (insideQuotes && end < document.textLength && document.charsSequence[end] == '"') {
                end++
            }
            document.replaceString(start, end, replacement)
            PsiDocumentManager.getInstance(context.project).commitDocument(document)

            CodeStyleManager.getInstance(context.project).reformat(context.file)

            val descNeedle = "\"description\": \""
            val idx = document.charsSequence.indexOf(descNeedle, startIndex = start)
            if (idx != -1) {
                context.editor.caretModel.moveToOffset(idx + descNeedle.length)
            }
        }
    }

    companion object {
        private val METADATA_KEYS = listOf("description", "placeholders", "type", "context")
        private val PLACEHOLDER_FIELDS = listOf("type", "format", "example", "description", "optionalParameters", "isCustomDateFormat")
        private val ICU_ARG_TYPES = listOf(
            "select, x0{value0} x1{value1} other{otherValue}",
            "plural, =0{none} =1{one} =2{two} other{items}",
            "selectordinal, one{#st} two{#nd} few{#rd} other{#th}",
            "number, currency",
            "number, decimalPattern",
            "date, yMd",
            "time, jm"
        )
        private val PLURAL_BRANCH_SELECTORS = listOf(
            "=0{}", "=1{}", "=2{}", "=3{}", "zero{}", "one{}", "two{}", "few{}", "many{}", "other{}", "offset:1"
        )
        private val SELECT_BRANCH_SELECTORS = listOf(
            "x0{}", "x1{}", "other{}"
        )
        private val ICU_TAB_TEMPLATES = listOf(
            IcuTabTemplateDef(
                docKey = "icu-select",
                lookup = "icu-select",
                label = "icu-select  ({arg, select, x0{...} x1{...} other{...}})",
                tail = "Generic select (Tab stops)",
                pattern = "{\$ARG\$, select, \$X0\${\$VAL0\$} \$X1\${\$VAL1\$} other{\$OTHER\$}}",
                variables = listOf(
                    "ARG" to "arg",
                    "X0" to "x0",
                    "VAL0" to "value0",
                    "X1" to "x1",
                    "VAL1" to "value1",
                    "OTHER" to "otherValue"
                )
            ),
            IcuTabTemplateDef(
                docKey = "icu-plural",
                lookup = "icu-plural",
                label = "icu-plural  ({count, plural, =0{...} =1{...} =2{...} other{...}})",
                tail = "Generic plural (Tab stops)",
                pattern = "{\$ARG\$, plural, =0{\$ZERO\$} =1{\$ONE\$} =2{\$TWO\$} other{{\$ARG\$} \$OTHER\$}}",
                variables = listOf(
                    "ARG" to "count",
                    "ZERO" to "none",
                    "ONE" to "one",
                    "TWO" to "two",
                    "OTHER" to "items"
                )
            ),
            IcuTabTemplateDef(
                docKey = "icu-selectordinal",
                lookup = "icu-selectordinal",
                label = "icu-selectordinal  ({place, selectordinal, one{#st} ...})",
                tail = "Generic ordinal (Tab stops)",
                pattern = "{\$ARG\$, selectordinal, one{#\$ST\$} two{#\$ND\$} few{#\$RD\$} other{#\$TH\$}}",
                variables = listOf(
                    "ARG" to "place",
                    "ST" to "st",
                    "ND" to "nd",
                    "RD" to "rd",
                    "TH" to "th"
                )
            )
        )
    }
}
