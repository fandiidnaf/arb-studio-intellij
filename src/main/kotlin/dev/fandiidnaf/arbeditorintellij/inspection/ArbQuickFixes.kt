package dev.fandiidnaf.arbeditorintellij.inspection

import com.intellij.codeInspection.LocalQuickFix
import com.intellij.codeInspection.ProblemDescriptor
import com.intellij.json.psi.JsonElementGenerator
import com.intellij.json.psi.JsonFile
import com.intellij.json.psi.JsonObject
import com.intellij.json.psi.JsonPsiUtil
import com.intellij.json.psi.JsonStringLiteral
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.text.StringUtil
import com.intellij.psi.PsiManager
import com.intellij.psi.codeStyle.CodeStyleManager
import dev.fandiidnaf.arbeditorintellij.core.ArbDiagnosticCode
import dev.fandiidnaf.arbeditorintellij.core.IcuBranchingNode
import dev.fandiidnaf.arbeditorintellij.core.IcuMessageParser
import dev.fandiidnaf.arbeditorintellij.lang.ArbPsiExtractor
import dev.fandiidnaf.arbeditorintellij.project.ArbProjectService
import dev.fandiidnaf.arbeditorintellij.settings.ArbProjectSettings

private fun inferPlaceholderType(messageText: String, placeholderName: String): String {
    val parsed = IcuMessageParser(messageText).parse()
    val hasPlural = parsed.nodes.any {
        it is IcuBranchingNode && it.name == placeholderName
    }
    return if (hasPlural) "int" else "String"
}

private fun escapeJsonString(raw: String): String =
    "\"${StringUtil.escapeStringCharacters(raw)}\""

class AddMetadataEntryQuickFix(
    private val key: String,
    private val placeholders: List<String> = emptyList()
) : LocalQuickFix {

    override fun getFamilyName(): String = "Add '@$key' metadata entry"

    override fun applyFix(project: Project, descriptor: ProblemDescriptor) {
        val jsonFile = descriptor.psiElement.containingFile as? JsonFile ?: return
        val rootObj = jsonFile.topLevelValue as? JsonObject ?: return
        val existingMeta = rootObj.findProperty("@$key")
        if (existingMeta != null) return

        val msgProp = rootObj.findProperty(key)
        val msgText = (msgProp?.value as? JsonStringLiteral)?.value.orEmpty()

        val placeholdersBlock = if (placeholders.isEmpty()) {
            ""
        } else {
            val entries = placeholders.joinToString(",\n") { pName ->
                val inferred = inferPlaceholderType(msgText, pName)
                """      "$pName": {
        "type": "$inferred"
      }"""
            }
            """,
    "placeholders": {
$entries
    }"""
        }

        val generator = JsonElementGenerator(project)
        val prop = generator.createProperty(
            "@$key",
            """{
    "description": ""$placeholdersBlock
  }"""
        )
        JsonPsiUtil.addProperty(rootObj, prop, false)
        CodeStyleManager.getInstance(project).reformat(rootObj)
    }
}

class AddPlaceholderMetadataQuickFix(
    private val key: String,
    private val placeholderName: String
) : LocalQuickFix {

    override fun getFamilyName(): String = "Declare placeholder '$placeholderName' in '@$key'"

    override fun applyFix(project: Project, descriptor: ProblemDescriptor) {
        val jsonFile = descriptor.psiElement.containingFile as? JsonFile ?: return
        val rootObj = jsonFile.topLevelValue as? JsonObject ?: return
        val msgProp = rootObj.findProperty(key)
        val msgText = (msgProp?.value as? JsonStringLiteral)?.value.orEmpty()
        val inferredType = inferPlaceholderType(msgText, placeholderName)

        val generator = JsonElementGenerator(project)
        val metaProp = rootObj.findProperty("@$key")
        if (metaProp == null) {
            val prop = generator.createProperty(
                "@$key",
                """{
    "placeholders": {
      "$placeholderName": {
        "type": "$inferredType"
      }
    }
  }"""
            )
            JsonPsiUtil.addProperty(rootObj, prop, false)
            CodeStyleManager.getInstance(project).reformat(rootObj)
            return
        }

        val metaObj = metaProp.value as? JsonObject ?: return
        val placeholdersProp = metaObj.findProperty("placeholders")
        if (placeholdersProp == null) {
            val pProp = generator.createProperty(
                "placeholders",
                """{
      "$placeholderName": {
        "type": "$inferredType"
      }
    }"""
            )
            JsonPsiUtil.addProperty(metaObj, pProp, false)
            CodeStyleManager.getInstance(project).reformat(rootObj)
            return
        }

        val placeholdersObj = placeholdersProp.value as? JsonObject ?: return
        if (placeholdersObj.findProperty(placeholderName) == null) {
            val entryProp = generator.createProperty(
                placeholderName,
                """{
        "type": "$inferredType"
      }"""
            )
            JsonPsiUtil.addProperty(placeholdersObj, entryProp, false)
            CodeStyleManager.getInstance(project).reformat(rootObj)
        }
    }
}

class RemoveOrphanMetadataQuickFix(private val key: String) : LocalQuickFix {

    override fun getFamilyName(): String = "Remove orphan metadata '@$key'"

    override fun applyFix(project: Project, descriptor: ProblemDescriptor) {
        val jsonFile = descriptor.psiElement.containingFile as? JsonFile ?: return
        val rootObj = jsonFile.topLevelValue as? JsonObject ?: return
        val metaProp = rootObj.findProperty("@$key") ?: return
        metaProp.delete()
    }
}

class CreateMissingMessageFromMetadataQuickFix(private val key: String) : LocalQuickFix {

    override fun getFamilyName(): String = "Create missing message key '$key'"

    override fun applyFix(project: Project, descriptor: ProblemDescriptor) {
        val jsonFile = descriptor.psiElement.containingFile as? JsonFile ?: return
        val rootObj = jsonFile.topLevelValue as? JsonObject ?: return
        if (rootObj.findProperty(key) != null) return

        val generator = JsonElementGenerator(project)
        val prop = generator.createProperty(key, "\"\"")
        JsonPsiUtil.addProperty(rootObj, prop, false)
        CodeStyleManager.getInstance(project).reformat(rootObj)
    }
}

class AddAllMissingKeysFromTemplateQuickFix(
    private val templateFileName: String
) : LocalQuickFix {

    override fun getFamilyName(): String = "Add missing keys from '$templateFileName'"

    override fun applyFix(project: Project, descriptor: ProblemDescriptor) {
        val targetFile = descriptor.psiElement.containingFile as? JsonFile ?: return
        val targetVirtual = targetFile.virtualFile ?: return
        val rootObj = targetFile.topLevelValue as? JsonObject ?: return

        val context = ArbProjectService.getInstance(project).resolveContextFor(targetVirtual)
        val templateVf = context.templateFile ?: return
        val templateJson = PsiManager.getInstance(project).findFile(templateVf) as? JsonFile ?: return

        val templateDoc = ArbPsiExtractor.extract(templateJson).document
        val targetDoc = ArbPsiExtractor.extract(targetFile).document

        val generator = JsonElementGenerator(project)
        var anyAdded = false
        for ((key, entry) in templateDoc.messages) {
            if (key !in targetDoc.messages) {
                val prop = generator.createProperty(key, escapeJsonString(entry.value))
                JsonPsiUtil.addProperty(rootObj, prop, false)
                anyAdded = true
            }
        }
        if (anyAdded) {
            CodeStyleManager.getInstance(project).reformat(rootObj)
        }
    }
}

class SuppressArbWarningQuickFix(
    private val code: ArbDiagnosticCode
) : LocalQuickFix {

    override fun getFamilyName(): String = "Suppress '${code.name}' in ARB Editor settings"

    override fun applyFix(project: Project, descriptor: ProblemDescriptor) {
        ArbProjectSettings.getInstance(project).suppressCode(code)
    }
}

class RemovePlaceholderFormatQuickFix(
    private val key: String,
    private val placeholderName: String
) : LocalQuickFix {

    override fun getFamilyName(): String = "Remove incompatible 'format' from '$placeholderName'"

    override fun applyFix(project: Project, descriptor: ProblemDescriptor) {
        val jsonFile = descriptor.psiElement.containingFile as? JsonFile ?: return
        val rootObj = jsonFile.topLevelValue as? JsonObject ?: return
        val metaObj = rootObj.findProperty("@$key")?.value as? JsonObject ?: return
        val placeholdersObj = metaObj.findProperty("placeholders")?.value as? JsonObject ?: return
        val pObj = placeholdersObj.findProperty(placeholderName)?.value as? JsonObject ?: return
        pObj.findProperty("format")?.delete()
        CodeStyleManager.getInstance(project).reformat(rootObj)
    }
}

class ChangePlaceholderTypeQuickFix(
    private val key: String,
    private val placeholderName: String,
    private val targetType: String
) : LocalQuickFix {

    override fun getFamilyName(): String = "Change placeholder '$placeholderName' type to '$targetType'"

    override fun applyFix(project: Project, descriptor: ProblemDescriptor) {
        val jsonFile = descriptor.psiElement.containingFile as? JsonFile ?: return
        val rootObj = jsonFile.topLevelValue as? JsonObject ?: return
        val metaObj = rootObj.findProperty("@$key")?.value as? JsonObject ?: return
        val placeholdersObj = metaObj.findProperty("placeholders")?.value as? JsonObject ?: return
        val pObj = placeholdersObj.findProperty(placeholderName)?.value as? JsonObject ?: return
        val generator = JsonElementGenerator(project)
        val typeProp = pObj.findProperty("type")
        if (typeProp != null) {
            typeProp.value?.replace(generator.createStringLiteral(targetType))
        } else {
            val newProp = generator.createProperty("type", escapeJsonString(targetType))
            JsonPsiUtil.addProperty(pObj, newProp, true)
            CodeStyleManager.getInstance(project).reformat(rootObj)
        }
    }
}

class RemoveOptionalParameterQuickFix(
    private val key: String,
    private val placeholderName: String,
    private val paramName: String
) : LocalQuickFix {

    override fun getFamilyName(): String = "Remove unsupported optional parameter '$paramName'"

    override fun applyFix(project: Project, descriptor: ProblemDescriptor) {
        val jsonFile = descriptor.psiElement.containingFile as? JsonFile ?: return
        val rootObj = jsonFile.topLevelValue as? JsonObject ?: return
        val metaObj = rootObj.findProperty("@$key")?.value as? JsonObject ?: return
        val placeholdersObj = metaObj.findProperty("placeholders")?.value as? JsonObject ?: return
        val pObj = placeholdersObj.findProperty(placeholderName)?.value as? JsonObject ?: return
        val optObj = pObj.findProperty("optionalParameters")?.value as? JsonObject ?: return
        optObj.findProperty(paramName)?.delete()
        CodeStyleManager.getInstance(project).reformat(rootObj)
    }
}
