package dev.fandiidnaf.arbeditorintellij.dart

import com.intellij.codeInsight.daemon.GutterIconNavigationHandler
import com.intellij.codeInsight.daemon.LineMarkerInfo
import com.intellij.codeInsight.daemon.LineMarkerProvider
import com.intellij.find.findUsages.PsiElement2UsageTargetAdapter
import com.intellij.json.psi.JsonFile
import com.intellij.json.psi.JsonProperty
import com.intellij.openapi.editor.markup.GutterIconRenderer
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiElement
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.search.PsiSearchHelper
import com.intellij.psi.search.UsageSearchContext
import com.intellij.usageView.UsageInfo
import com.intellij.usages.Usage
import com.intellij.usages.UsageInfo2UsageAdapter
import com.intellij.usages.UsageTarget
import com.intellij.usages.UsageViewManager
import com.intellij.usages.UsageViewPresentation
import com.jetbrains.lang.dart.DartFileType
import com.jetbrains.lang.dart.psi.DartReferenceExpression
import dev.fandiidnaf.arbeditorintellij.lang.ArbFileType
import dev.fandiidnaf.arbeditorintellij.lang.ArbIcons

/**
 * Adds a gutter icon on ARB message keys in `.arb` files.
 * Clicking the gutter icon opens IntelliJ's Find Usages tool window at the bottom,
 * listing every Dart file, line number, and code preview referencing that key.
 */
class ArbToDartLineMarkerProvider : LineMarkerProvider {

    override fun getLineMarkerInfo(element: PsiElement): LineMarkerInfo<*>? {
        val prop = element as? JsonProperty ?: return null
        val file = prop.containingFile as? JsonFile ?: return null
        if (!ArbFileType.isArbFile(file)) return null
        if (prop.parent?.parent !== file) return null

        val key = prop.name
        if (key.startsWith("@") || key.isBlank()) return null

        val hasAnyUsage = findDartUsages(prop.project, key, limit = 1).isNotEmpty()
        if (!hasAnyUsage) return null

        val anchor = prop.nameElement.firstChild ?: prop.nameElement
        return LineMarkerInfo(
            anchor,
            anchor.textRange,
            ArbIcons.FILE,
            { "Find Dart usages of '$key'" },
            GutterIconNavigationHandler { _, _ ->
                showDartUsagesInToolWindow(prop, key)
            },
            GutterIconRenderer.Alignment.LEFT,
            { "Find Dart usages of '$key'" }
        )
    }

    companion object {
        fun showDartUsagesInToolWindow(prop: JsonProperty, key: String) {
            val project = prop.project
            val targets = findDartUsages(project, key, limit = 200)
            val usages: Array<Usage> = targets.map { UsageInfo2UsageAdapter(UsageInfo(it)) }.toTypedArray()
            val usageTargets = arrayOf<UsageTarget>(PsiElement2UsageTargetAdapter(prop.nameElement, true))
            val presentation = UsageViewPresentation().apply {
                tabText = "Dart Usages of '$key'"
                codeUsagesString = "Dart usages of ARB key '$key'"
                targetsNodeText = "ARB Key"
                isOpenInNewTab = false
            }
            UsageViewManager.getInstance(project).showUsages(usageTargets, usages, presentation)
        }

        fun findDartUsages(project: Project, key: String, limit: Int = 200): List<PsiElement> {
            val dartScope = GlobalSearchScope.getScopeRestrictedByFileTypes(
                GlobalSearchScope.projectScope(project),
                DartFileType.INSTANCE
            )
            val targets = linkedSetOf<PsiElement>()
            PsiSearchHelper.getInstance(project).processElementsWithWord(
                { psi, _ ->
                    val ref = psi as? DartReferenceExpression
                        ?: psi.parent as? DartReferenceExpression
                    if (ref != null && ref.text.endsWith(".$key")) {
                        targets += ref
                    }
                    targets.size < limit
                },
                dartScope,
                key,
                UsageSearchContext.IN_CODE,
                true
            )
            return targets.toList()
        }
    }
}
