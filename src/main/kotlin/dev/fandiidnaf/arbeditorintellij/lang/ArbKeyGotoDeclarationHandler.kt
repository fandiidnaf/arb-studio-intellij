package dev.fandiidnaf.arbeditorintellij.lang

import com.intellij.codeInsight.navigation.actions.GotoDeclarationHandler
import com.intellij.json.psi.JsonFile
import com.intellij.json.psi.JsonObject
import com.intellij.json.psi.JsonProperty
import com.intellij.json.psi.JsonStringLiteral
import com.intellij.openapi.editor.Editor
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiManager
import com.intellij.psi.util.PsiTreeUtil
import dev.fandiidnaf.arbeditorintellij.project.ArbProjectService

/**
 * Navigates between ARB keys across template/translation files and `@metadata` entries
 * instead of jumping to `arb.schema.json`.
 */
class ArbKeyGotoDeclarationHandler : GotoDeclarationHandler {

    override fun getGotoDeclarationTargets(
        sourceElement: PsiElement?,
        offset: Int,
        editor: Editor?
    ): Array<PsiElement>? {
        if (sourceElement == null || !ArbFileType.isArbFile(sourceElement.containingFile)) return null

        val literal = PsiTreeUtil.getParentOfType(sourceElement, JsonStringLiteral::class.java, false)
            ?: return null
        val prop = literal.parent as? JsonProperty ?: return null
        if (prop.nameElement !== literal) return null

        val jsonFile = prop.containingFile as? JsonFile ?: return null
        val rootObj = jsonFile.topLevelValue as? JsonObject ?: return null
        if (prop.parent !== rootObj) return null

        val name = prop.name
        if (name.startsWith("@@")) return null

        // Clicking `@key` jumps to `key` in the same file
        if (name.startsWith("@")) {
            val baseKey = name.removePrefix("@")
            val msgProp = rootObj.findProperty(baseKey) ?: return null
            return arrayOf(msgProp.nameElement)
        }

        val vFile = jsonFile.virtualFile ?: return null
        val context = ArbProjectService.getInstance(jsonFile.project).resolveContextFor(vFile)
        val templateVf = context.templateFile

        // Clicking a key in a translation file jumps to the key in the primary template `.arb`
        if (templateVf != null && templateVf != vFile) {
            val templateJson = PsiManager.getInstance(jsonFile.project).findFile(templateVf) as? JsonFile
                ?: return null
            val templateRoot = templateJson.topLevelValue as? JsonObject ?: return null
            val targetProp = templateRoot.findProperty(name) ?: return null
            return arrayOf(targetProp.nameElement)
        }

        // Clicking a key in the template file jumps to `@key` metadata if present
        val metaProp = rootObj.findProperty("@$name") ?: return null
        return arrayOf(metaProp.nameElement)
    }
}
