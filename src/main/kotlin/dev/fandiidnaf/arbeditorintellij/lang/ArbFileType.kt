package dev.fandiidnaf.arbeditorintellij.lang

import com.intellij.json.JsonLanguage
import com.intellij.openapi.fileTypes.LanguageFileType
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiFile
import javax.swing.Icon

/**
 * Secondary LanguageFileType mapped to JsonLanguage for `.arb` files.
 * Reuses IntelliJ's native JSON parser (safe across 2024.2 - 2026.x syntax-api changes)
 * while isolating ARB icons, inspections, completions, and custom editors.
 */
object ArbFileType : LanguageFileType(JsonLanguage.INSTANCE, true) {
    override fun getName(): String = "ARB"

    override fun getDescription(): String = "Application Resource Bundle (ARB)"

    override fun getDefaultExtension(): String = "arb"

    override fun getIcon(): Icon = ArbIcons.FILE

    fun isArbFile(psiFile: PsiFile?): Boolean {
        val vFile = psiFile?.virtualFile ?: return false
        return isArbFile(vFile)
    }

    fun isArbFile(file: VirtualFile?): Boolean {
        return file != null && file.extension.equals("arb", ignoreCase = true)
    }
}
