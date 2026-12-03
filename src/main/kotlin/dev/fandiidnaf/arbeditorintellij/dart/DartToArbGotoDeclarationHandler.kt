package dev.fandiidnaf.arbeditorintellij.dart

import com.intellij.codeInsight.navigation.actions.GotoDeclarationHandler
import com.intellij.json.psi.JsonFile
import com.intellij.json.psi.JsonObject
import com.intellij.openapi.editor.Editor
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiManager
import com.intellij.psi.util.PsiTreeUtil
import com.jetbrains.lang.dart.DartLanguage
import com.jetbrains.lang.dart.psi.DartReferenceExpression
import dev.fandiidnaf.arbeditorintellij.core.DartStringConverter
import dev.fandiidnaf.arbeditorintellij.project.ArbProjectService

/**
 * Enables Go-to-Definition (Cmd+Click / Ctrl+B) from Dart localization references
 * (including `AppLocalizations.of(context)`, `S.current`, `l10n`, and custom `call_template` / `receiver_patterns`)
 * directly to `"myKey"` in the project's template `.arb` file.
 */
class DartToArbGotoDeclarationHandler : GotoDeclarationHandler {

    override fun getGotoDeclarationTargets(
        sourceElement: PsiElement?,
        offset: Int,
        editor: Editor?
    ): Array<PsiElement>? {
        if (sourceElement == null || !sourceElement.language.isKindOf(DartLanguage.INSTANCE)) return null

        val innerRef = PsiTreeUtil.getParentOfType(sourceElement, DartReferenceExpression::class.java, false)
            ?: return null
        val ref = if ('.' in innerRef.text) {
            innerRef
        } else {
            innerRef.parent as? DartReferenceExpression ?: return null
        }
        val fullText = ref.text
        val dotIdx = fullText.lastIndexOf('.')
        if (dotIdx <= 0) return null

        val receiver = fullText.substring(0, dotIdx).trim()
        val keyName = fullText.substring(dotIdx + 1).trim()
        if (keyName.isEmpty() || sourceElement.text != keyName) return null

        val vFile = sourceElement.containingFile?.virtualFile ?: return null
        val context = ArbProjectService.getInstance(sourceElement.project).resolveContextFor(vFile)
        val templateVf = context.templateFile ?: return null

        val customReceivers = buildList {
            DartStringConverter.extractReceiverPrefix(context.arbEditorConfig.callTemplate)?.let { add(it) }
            addAll(context.arbEditorConfig.receiverPatterns)
        }
        if (!looksLikeLocalizationReceiver(receiver, context.config.outputClass, customReceivers)) return null

        val templateJson = PsiManager.getInstance(sourceElement.project).findFile(templateVf) as? JsonFile
            ?: return null
        val rootObj = templateJson.topLevelValue as? JsonObject ?: return null
        val targetProp = rootObj.findProperty(keyName) ?: return null

        return arrayOf(targetProp.nameElement)
    }

    private fun looksLikeLocalizationReceiver(
        receiver: String,
        configuredClass: String,
        customReceivers: List<String>
    ): Boolean {
        val clean = receiver.removeSuffix("!").removeSuffix("?").trim()
        if (clean.startsWith("$configuredClass.") || clean == configuredClass) return true
        if (clean.startsWith("AppLocalizations.") || clean.startsWith("S.")) return true
        if (customReceivers.any { pattern ->
                val cleanPattern = pattern.removeSuffix("!").removeSuffix("?").trim()
                clean == cleanPattern || clean.endsWith(".$cleanPattern")
            }
        ) {
            return true
        }
        val lower = clean.substringAfterLast('.').lowercase()
        return lower in KNOWN_RECEIVER_NAMES
    }

    companion object {
        private val KNOWN_RECEIVER_NAMES = setOf("l10n", "localizations", "loc", "strings", "tr", "intl")
    }
}
