package dev.fandiidnaf.arbeditorintellij.yaml

import com.intellij.codeInspection.LocalInspectionTool
import com.intellij.codeInspection.ProblemHighlightType
import com.intellij.codeInspection.ProblemsHolder
import com.intellij.psi.PsiElementVisitor
import com.intellij.psi.PsiFile
import dev.fandiidnaf.arbeditorintellij.core.L10nConfigParser
import dev.fandiidnaf.arbeditorintellij.core.L10nYamlCatalog
import org.jetbrains.yaml.psi.YAMLFile
import org.jetbrains.yaml.psi.YAMLMapping

/**
 * Validates `l10n.yaml` keys against official `flutter gen-l10n` options so typos or
 * plugin-specific keys don't silently break `flutter gen-l10n`.
 */
class L10nYamlInspection : LocalInspectionTool() {

    override fun buildVisitor(holder: ProblemsHolder, isOnTheFly: Boolean): PsiElementVisitor {
        return object : PsiElementVisitor() {
            override fun visitFile(file: PsiFile) {
                if (file !is YAMLFile || file.name != "l10n.yaml") return
                val mapping = file.documents.firstOrNull()?.topLevelValue as? YAMLMapping ?: return

                for (kv in mapping.keyValues) {
                    val key = kv.keyText
                    if (L10nYamlCatalog.findL10nOption(key) == null) {
                        val keyElem = kv.key ?: kv
                        holder.registerProblem(
                            keyElem,
                            "Unknown l10n.yaml option '$key'. flutter gen-l10n rejects unknown keys (put custom ARB Editor settings in arb_editor.yaml).",
                            ProblemHighlightType.WARNING
                        )
                    }
                }

                val packageRoot = file.virtualFile?.parent ?: return
                val parsed = L10nConfigParser.parseL10nYaml(file.text)
                val arbDirKv = mapping.getKeyValueByKey("arb-dir")
                val arbDirVf = packageRoot.findFileByRelativePath(parsed.arbDir)
                if (arbDirKv != null && (arbDirVf == null || !arbDirVf.isDirectory)) {
                    holder.registerProblem(
                        arbDirKv.value ?: arbDirKv,
                        "Directory '${parsed.arbDir}' does not exist relative to l10n.yaml",
                        ProblemHighlightType.WARNING
                    )
                }
                val tplKv = mapping.getKeyValueByKey("template-arb-file")
                if (tplKv != null && arbDirVf != null && arbDirVf.findChild(parsed.templateArbFile) == null) {
                    holder.registerProblem(
                        tplKv.value ?: tplKv,
                        "Template ARB file '${parsed.templateArbFile}' not found in '${parsed.arbDir}'",
                        ProblemHighlightType.WARNING
                    )
                }
            }
        }
    }
}
