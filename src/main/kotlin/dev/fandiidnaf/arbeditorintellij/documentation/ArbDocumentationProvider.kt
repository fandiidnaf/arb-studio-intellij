package dev.fandiidnaf.arbeditorintellij.documentation

import com.intellij.json.psi.JsonObject
import com.intellij.json.psi.JsonProperty
import com.intellij.json.psi.JsonStringLiteral
import com.intellij.lang.documentation.AbstractDocumentationProvider
import com.intellij.openapi.util.text.StringUtil
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiManager
import com.intellij.psi.impl.FakePsiElement
import com.intellij.psi.util.PsiTreeUtil
import dev.fandiidnaf.arbeditorintellij.core.FlutterFormatCatalog
import dev.fandiidnaf.arbeditorintellij.lang.ArbFileType

sealed interface ArbDocTopic {
    data class TypeTopic(val typeName: String) : ArbDocTopic
    data class FormatTopic(val formatName: String) : ArbDocTopic
    data object OptionalParametersBlockTopic : ArbDocTopic
    data class OptionalParameterTopic(val paramName: String) : ArbDocTopic
    data class IcuSnippetTopic(val snippetKey: String) : ArbDocTopic
    data class PluralCategoryTopic(val category: String) : ArbDocTopic
}

class ArbDocFakeElement(
    private val parentElem: PsiElement,
    val topic: ArbDocTopic
) : FakePsiElement() {
    override fun getParent(): PsiElement = parentElem
    override fun getManager(): PsiManager = parentElem.manager
    override fun isValid(): Boolean = parentElem.isValid
}

/**
 * Provides Quick Documentation popups both alongside Code Completion (`Ctrl+Space` + auto-doc / `F1`)
 * and on hover inside `.arb` files for `type`, `format`, `optionalParameters`, and ICU patterns.
 */
class ArbDocumentationProvider : AbstractDocumentationProvider() {

    override fun getDocumentationElementForLookupItem(
        psiManager: PsiManager?,
        `object`: Any?,
        element: PsiElement?
    ): PsiElement? {
        if (`object` is ArbDocTopic && element != null) {
            return ArbDocFakeElement(element, `object`)
        }
        return super.getDocumentationElementForLookupItem(psiManager, `object`, element)
    }

    override fun generateDoc(element: PsiElement?, originalElement: PsiElement?): String? {
        if (element is ArbDocFakeElement) {
            return renderTopicHtml(element.topic)
        }
        val target = originalElement ?: element ?: return null
        if (!ArbFileType.isArbFile(target.containingFile)) return null
        val resolvedTopic = resolveTopicFromPsi(target) ?: return null
        return renderTopicHtml(resolvedTopic)
    }

    private fun resolveTopicFromPsi(element: PsiElement): ArbDocTopic? {
        val literal = PsiTreeUtil.getParentOfType(element, JsonStringLiteral::class.java, false) ?: return null
        val prop = literal.parent as? JsonProperty ?: return null
        val parentObj = prop.parent as? JsonObject
        val grandProp = parentObj?.parent as? JsonProperty

        if (prop.nameElement === literal) {
            if (prop.name == "optionalParameters") {
                return ArbDocTopic.OptionalParametersBlockTopic
            }
            if (grandProp?.name == "optionalParameters") {
                return ArbDocTopic.OptionalParameterTopic(prop.name)
            }
            return null
        }

        if (prop.value === literal) {
            val isInsidePlaceholder = (grandProp?.parent as? JsonObject)?.parent
                .let { it is JsonProperty && it.name == "placeholders" }
            if (!isInsidePlaceholder) return null
            return when (prop.name) {
                "type" -> ArbDocTopic.TypeTopic(literal.value)
                "format" -> ArbDocTopic.FormatTopic(literal.value)
                else -> null
            }
        }
        return null
    }

    companion object {
        fun renderTopicHtml(topic: ArbDocTopic): String? = when (topic) {
            is ArbDocTopic.TypeTopic -> renderTypeDoc(topic.typeName)
            is ArbDocTopic.FormatTopic -> renderFormatDoc(topic.formatName)
            ArbDocTopic.OptionalParametersBlockTopic -> renderOptionalParametersBlockDoc()
            is ArbDocTopic.OptionalParameterTopic -> renderOptionalParamDoc(topic.paramName)
            is ArbDocTopic.IcuSnippetTopic -> renderIcuSnippetDoc(topic.snippetKey)
            is ArbDocTopic.PluralCategoryTopic -> renderPluralCategoryDoc(topic.category)
        }

        private fun renderTypeDoc(typeName: String): String? {
            val spec = FlutterFormatCatalog.findTypeSpec(typeName) ?: return null
            return buildString {
                append("<div class='definition'><pre><b>Dart Type: ${esc(spec.name)}</b></pre></div>")
                append("<div class='content'>")
                append("<p>${esc(spec.summary)}</p>")
                append("<p><b>Generated Dart signature:</b><br/><code>${esc(spec.dartSignature)}</code></p>")
                append("<p><b>Example ARB:</b></p>")
                append("<pre>${esc(spec.arbExample)}</pre>")
                append("<p><b>Formatted output preview:</b> <code>${esc(spec.outputPreview)}</code></p>")
                append("</div>")
            }
        }

        private fun renderFormatDoc(formatName: String): String? {
            val spec = FlutterFormatCatalog.findFormatSpec(formatName) ?: return null
            val typesBold = "<b>Type: ${esc(spec.compatibleTypes.joinToString(", "))}</b>"
            val supportedParams = if (spec.supportedOptionalParams.isEmpty()) {
                "None (DateFormat skeletons do not use <code>optionalParameters</code>)"
            } else {
                spec.supportedOptionalParams.joinToString(", ") { "<code>${esc(it)}</code>" }
            }
            return buildString {
                append("<div class='definition'><pre><b>${esc(spec.name)}</b> (${spec.kind.name.lowercase()})</pre></div>")
                append("<div class='content'>")
                append("<p>$typesBold</p>")
                append("<p>${esc(spec.summary)}</p>")
                append("<p><b>Generated Dart code (package:intl):</b><br/><code>${esc(spec.dartCodeExample)}</code></p>")
                append("<p><b>Example ARB:</b></p>")
                append("<pre>${esc(spec.arbExample)}</pre>")
                append("<p><b>Sample output:</b> <code>${esc(spec.outputExample)}</code></p>")
                append("<p><b>Supported optionalParameters:</b> $supportedParams</p>")
                append("</div>")
            }
        }

        private fun renderOptionalParametersBlockDoc(): String = buildString {
            append("<div class='definition'><pre><b>optionalParameters</b> (Object)</pre></div>")
            append("<div class='content'>")
            append("<p><b>Type: int, double, num</b> (requires a numeric <code>format</code>)</p>")
            append("<p>Passes optional named arguments directly into the generated Dart <code>NumberFormat.*(...)</code> constructor in <code>flutter gen-l10n</code>.</p>")
            append("<p><b>Does it affect generated Dart code?</b><br/><b>Yes</b> — when a compatible numeric <code>format</code> (e.g. <code>currency</code>, <code>compactCurrency</code>, <code>decimalPatternDigits</code>) is specified, keys inside <code>optionalParameters</code> are emitted directly as constructor arguments in the generated <code>AppLocalizations</code> class.</p>")
            append("<p><b>Supported keys:</b> <code>decimalDigits</code>, <code>symbol</code>, <code>name</code>, <code>customPattern</code>, <code>locale</code></p>")
            append("<pre>\"price\": \"Total: {amount}\",\n\"@price\": {\n  \"placeholders\": {\n    \"amount\": {\n      \"type\": \"double\",\n      \"format\": \"currency\",\n      \"optionalParameters\": {\n        \"symbol\": \"Rp\",\n        \"decimalDigits\": 0\n      }\n    }\n  }\n}</pre>")
            append("</div>")
        }

        private fun renderOptionalParamDoc(paramName: String): String? {
            val spec = FlutterFormatCatalog.findOptionalParamSpec(paramName) ?: return null
            return buildString {
                append("<div class='definition'><pre><b>${esc(spec.name)}</b>: ${esc(spec.valueType)}</pre></div>")
                append("<div class='content'>")
                append("<p><b>Type: int, double, num</b></p>")
                append("<p>${esc(spec.summary)}</p>")
                append("<p><b>Effect on generated Dart code:</b><br/>${esc(spec.codeImpact)}</p>")
                append("<p><b>Example ARB:</b></p>")
                append("<pre>${esc(spec.arbExample)}</pre>")
                append("</div>")
            }
        }

        private fun renderIcuSnippetDoc(snippetKey: String): String? {
            val spec = FlutterFormatCatalog.ICU_SNIPPET_DOCS[snippetKey] ?: return null
            return buildString {
                append("<div class='definition'><pre><b>${esc(spec.title)}</b></pre></div>")
                append("<div class='content'>")
                append("<p>${esc(spec.summary)}</p>")
                append("<p><b>Supported selectors/categories:</b><br/>${esc(spec.categoriesReference)}</p>")
                append("<p><b>Generic example:</b></p>")
                append("<pre>${esc(spec.arbExample)}</pre>")
                append("<p><i>Tip: Press Tab after inserting to jump through each placeholder, case key, and value.</i></p>")
                append("</div>")
            }
        }

        private fun renderPluralCategoryDoc(category: String): String = buildString {
            append("<div class='definition'><pre><b>ICU Plural Selector: ${esc(category)}</b></pre></div>")
            append("<div class='content'>")
            append("<p><b>Type: int</b> (used inside <code>plural</code> / <code>selectordinal</code>)</p>")
            append("<p>ICU MessageFormat supports both <b>exact number matches</b> (<code>=0</code>, <code>=1</code>, <code>=2</code>, <code>=3</code>, ...) and <b>CLDR plural categories</b> (<code>zero</code>, <code>one</code>, <code>two</code>, <code>few</code>, <code>many</code>, <code>other</code>).</p>")
            append("<pre>{count, plural, =0{none} =1{one} =2{two} few{a few} other{{count} items}}</pre>")
            append("</div>")
        }

        private fun esc(s: String): String = StringUtil.escapeXmlEntities(s)
    }
}
