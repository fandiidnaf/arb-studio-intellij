package dev.fandiidnaf.arbeditorintellij.completion

import com.intellij.codeInsight.template.TemplateActionContext
import com.intellij.codeInsight.template.TemplateContextType
import com.intellij.codeInsight.template.impl.DefaultLiveTemplatesProvider
import dev.fandiidnaf.arbeditorintellij.lang.ArbFileType

class ArbTemplateContextType : TemplateContextType("ARB", "ARB Localization File") {
    override fun isInContext(templateActionContext: TemplateActionContext): Boolean {
        return ArbFileType.isArbFile(templateActionContext.file)
    }
}

class ArbLiveTemplatesProvider : DefaultLiveTemplatesProvider {
    override fun getDefaultLiveTemplateFiles(): Array<String> = arrayOf("liveTemplates/Arb")

    override fun getHiddenLiveTemplateFiles(): Array<String>? = null
}
