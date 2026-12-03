package dev.fandiidnaf.arbeditorintellij.schema

import com.intellij.json.psi.JsonProperty
import com.intellij.json.psi.JsonStringLiteral
import com.intellij.psi.PsiElement
import com.intellij.psi.util.PsiTreeUtil
import com.jetbrains.jsonSchema.extension.JsonSchemaGotoDeclarationSuppressor
import dev.fandiidnaf.arbeditorintellij.lang.ArbFileType

/**
 * Prevents IntelliJ's built-in JsonSchemaGotoDeclarationHandler from jumping into
 * embedded `arb.schema.json` inside the plugin JAR when clicking keys in `.arb` files.
 */
class ArbJsonSchemaGotoDeclarationSuppressor : JsonSchemaGotoDeclarationSuppressor {
    override fun shouldSuppressGtd(psiElement: PsiElement): Boolean {
        if (!ArbFileType.isArbFile(psiElement.containingFile)) return false
        val literal = PsiTreeUtil.getParentOfType(psiElement, JsonStringLiteral::class.java, false)
            ?: return true
        val prop = literal.parent as? JsonProperty ?: return false
        return prop.nameElement === literal
    }
}
