package dev.fandiidnaf.arbeditorintellij.yaml

import com.intellij.lang.documentation.AbstractDocumentationProvider
import com.intellij.openapi.util.text.StringUtil
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiManager
import com.intellij.psi.impl.FakePsiElement
import com.intellij.psi.util.PsiTreeUtil
import dev.fandiidnaf.arbeditorintellij.core.L10nYamlCatalog
import org.jetbrains.yaml.psi.YAMLKeyValue

data class YamlOptionDocTopic(
    val fileName: String,
    val key: String
)

class YamlOptionDocElement(
    private val parentElem: PsiElement,
    val topic: YamlOptionDocTopic
) : FakePsiElement() {
    override fun getParent(): PsiElement = parentElem
    override fun getManager(): PsiManager = parentElem.manager
    override fun isValid(): Boolean = parentElem.isValid
}

/**
 * Provides Quick Documentation popups during Code Completion and on hover
 * inside `l10n.yaml` and `arb_editor.yaml`.
 */
class L10nYamlDocumentationProvider : AbstractDocumentationProvider() {

    override fun getDocumentationElementForLookupItem(
        psiManager: PsiManager?,
        `object`: Any?,
        element: PsiElement?
    ): PsiElement? {
        if (`object` is YamlOptionDocTopic && element != null) {
            return YamlOptionDocElement(element, `object`)
        }
        return super.getDocumentationElementForLookupItem(psiManager, `object`, element)
    }

    override fun generateDoc(element: PsiElement?, originalElement: PsiElement?): String? {
        if (element is YamlOptionDocElement) {
            return renderHtml(element.topic)
        }
        val target = originalElement ?: element ?: return null
        val fileName = target.containingFile?.name ?: return null
        if (fileName != "l10n.yaml" && fileName != "arb_editor.yaml") return null

        val kv = PsiTreeUtil.getParentOfType(target, YAMLKeyValue::class.java, false) ?: return null
        return renderHtml(YamlOptionDocTopic(fileName, kv.keyText))
    }

    companion object {
        fun renderHtml(topic: YamlOptionDocTopic): String? {
            val spec = if (topic.fileName == "arb_editor.yaml") {
                L10nYamlCatalog.findArbEditorOption(topic.key)
            } else {
                L10nYamlCatalog.findL10nOption(topic.key)
            } ?: return null

            return buildString {
                append("<div class='definition'><pre><b>${esc(spec.key)}</b> (${spec.valueKind.name.lowercase()})</pre></div>")
                append("<div class='content'>")
                append("<p>${esc(spec.summary)}</p>")
                append("<p><b>Default:</b> <code>${esc(spec.defaultValue)}</code></p>")
                append("<p><b>Example:</b></p>")
                append("<pre>${esc(spec.example)}</pre>")
                if (spec.notes.isNotBlank()) {
                    append("<p><i>${esc(spec.notes)}</i></p>")
                }
                append("</div>")
            }
        }

        private fun esc(s: String): String = StringUtil.escapeXmlEntities(s)
    }
}
