package dev.fandiidnaf.arbeditorintellij.inspection

import com.intellij.json.psi.JsonProperty
import com.intellij.json.psi.JsonStringLiteral
import com.intellij.lang.annotation.AnnotationHolder
import com.intellij.lang.annotation.Annotator
import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.openapi.editor.DefaultLanguageHighlighterColors
import com.intellij.psi.PsiElement
import dev.fandiidnaf.arbeditorintellij.core.IcuAstNode
import dev.fandiidnaf.arbeditorintellij.core.IcuBranchingNode
import dev.fandiidnaf.arbeditorintellij.core.IcuMessageParser
import dev.fandiidnaf.arbeditorintellij.core.IcuPlaceholderNode
import dev.fandiidnaf.arbeditorintellij.core.IcuPoundNode
import dev.fandiidnaf.arbeditorintellij.lang.ArbFileType
import dev.fandiidnaf.arbeditorintellij.lang.ArbPsiExtractor

/**
 * Highlights ICU MessageFormat tokens ({placeholders}, plural/select keywords, #)
 * directly inside ARB string values.
 */
class ArbAnnotator : Annotator {

    override fun annotate(element: PsiElement, holder: AnnotationHolder) {
        if (element !is JsonStringLiteral) return
        if (!ArbFileType.isArbFile(element.containingFile)) return

        val parentProp = element.parent as? JsonProperty ?: return
        if (parentProp.value !== element) return
        if (parentProp.name.startsWith("@")) return

        val parseResult = IcuMessageParser(element.value).parse()
        highlightNodes(element, parseResult.nodes, holder)
    }

    private fun highlightNodes(
        literal: JsonStringLiteral,
        nodes: List<IcuAstNode>,
        holder: AnnotationHolder
    ) {
        for (node in nodes) {
            when (node) {
                is IcuPlaceholderNode -> {
                    val nameRange = ArbPsiExtractor.mapUnescapedSpanToFileRange(literal, node.nameSpan)
                    holder.newSilentAnnotation(HighlightSeverity.INFORMATION)
                        .range(nameRange)
                        .textAttributes(DefaultLanguageHighlighterColors.INSTANCE_FIELD)
                        .create()

                    node.typeSpan?.let { typeSpan ->
                        val typeRange = ArbPsiExtractor.mapUnescapedSpanToFileRange(literal, typeSpan)
                        holder.newSilentAnnotation(HighlightSeverity.INFORMATION)
                            .range(typeRange)
                            .textAttributes(DefaultLanguageHighlighterColors.KEYWORD)
                            .create()
                    }
                }

                is IcuBranchingNode -> {
                    val nameRange = ArbPsiExtractor.mapUnescapedSpanToFileRange(literal, node.nameSpan)
                    holder.newSilentAnnotation(HighlightSeverity.INFORMATION)
                        .range(nameRange)
                        .textAttributes(DefaultLanguageHighlighterColors.INSTANCE_FIELD)
                        .create()

                    val kindRange = ArbPsiExtractor.mapUnescapedSpanToFileRange(literal, node.kindSpan)
                    holder.newSilentAnnotation(HighlightSeverity.INFORMATION)
                        .range(kindRange)
                        .textAttributes(DefaultLanguageHighlighterColors.KEYWORD)
                        .create()

                    for (branch in node.branches) {
                        val selRange = ArbPsiExtractor.mapUnescapedSpanToFileRange(literal, branch.selectorSpan)
                        holder.newSilentAnnotation(HighlightSeverity.INFORMATION)
                            .range(selRange)
                            .textAttributes(DefaultLanguageHighlighterColors.METADATA)
                            .create()
                        highlightNodes(literal, branch.nodes, holder)
                    }
                }

                is IcuPoundNode -> {
                    val range = ArbPsiExtractor.mapUnescapedSpanToFileRange(literal, node.span)
                    holder.newSilentAnnotation(HighlightSeverity.INFORMATION)
                        .range(range)
                        .textAttributes(DefaultLanguageHighlighterColors.NUMBER)
                        .create()
                }

                else -> Unit
            }
        }
    }
}
