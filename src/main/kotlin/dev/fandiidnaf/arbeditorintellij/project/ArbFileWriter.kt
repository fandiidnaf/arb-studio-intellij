package dev.fandiidnaf.arbeditorintellij.project

import com.intellij.json.psi.JsonElementGenerator
import com.intellij.json.psi.JsonFile
import com.intellij.json.psi.JsonObject
import com.intellij.json.psi.JsonPsiUtil
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.text.StringUtil
import com.intellij.openapi.vfs.VfsUtil
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiManager
import com.intellij.psi.codeStyle.CodeStyleManager
import dev.fandiidnaf.arbeditorintellij.core.ArbCsvImportRow
import dev.fandiidnaf.arbeditorintellij.lang.ArbPsiExtractor

data class EditablePlaceholder(
    val name: String,
    val type: String = "String",
    val format: String = "",
    val example: String = ""
)

/**
 * Performs PSI-safe, Undo/Redo-aware writes to `.arb` JSON files and `l10n.yaml`.
 */
object ArbFileWriter {

    fun upsertMessage(project: Project, virtualFile: VirtualFile, key: String, newValue: String) {
        val jsonFile = PsiManager.getInstance(project).findFile(virtualFile) as? JsonFile ?: return
        WriteCommandAction.runWriteCommandAction(project, "Update ARB Translation '$key'", null, {
            val rootObj = ensureRootObject(project, jsonFile) ?: return@runWriteCommandAction
            val generator = JsonElementGenerator(project)
            if (upsertMessageInRoot(generator, rootObj, key, newValue)) {
                CodeStyleManager.getInstance(project).reformat(rootObj)
            }
            PsiDocumentManager.getInstance(project).commitAllDocuments()
        }, jsonFile)
        saveFilesToDisk(project, listOf(jsonFile))
    }

    fun upsertDescription(project: Project, virtualFile: VirtualFile, key: String, newDescription: String) {
        val jsonFile = PsiManager.getInstance(project).findFile(virtualFile) as? JsonFile ?: return
        WriteCommandAction.runWriteCommandAction(project, "Update ARB Description '@$key'", null, {
            val rootObj = ensureRootObject(project, jsonFile) ?: return@runWriteCommandAction
            val generator = JsonElementGenerator(project)
            if (upsertDescriptionInRoot(generator, rootObj, key, newDescription)) {
                CodeStyleManager.getInstance(project).reformat(rootObj)
            }
            PsiDocumentManager.getInstance(project).commitAllDocuments()
        }, jsonFile)
        saveFilesToDisk(project, listOf(jsonFile))
    }

    fun upsertPlaceholdersMetadata(
        project: Project,
        templateFile: VirtualFile,
        key: String,
        description: String,
        placeholders: List<EditablePlaceholder>
    ) {
        val jsonFile = PsiManager.getInstance(project).findFile(templateFile) as? JsonFile ?: return
        WriteCommandAction.runWriteCommandAction(project, "Update ARB Metadata '@$key'", null, {
            val rootObj = ensureRootObject(project, jsonFile) ?: return@runWriteCommandAction
            val generator = JsonElementGenerator(project)
            val metaJson = buildFullMetadataJson(description, placeholders)
            val metaProp = rootObj.findProperty("@$key")
            val newMetaObj = generator.createObject(metaJson)
            if (metaProp != null) {
                metaProp.value?.replace(newMetaObj)
            } else {
                val prop = generator.createProperty("@$key", metaJson)
                JsonPsiUtil.addProperty(rootObj, prop, false)
            }
            CodeStyleManager.getInstance(project).reformat(rootObj)
            PsiDocumentManager.getInstance(project).commitAllDocuments()
        }, jsonFile)
        saveFilesToDisk(project, listOf(jsonFile))
    }

    fun addNewKey(
        project: Project,
        templateFile: VirtualFile,
        otherFiles: List<VirtualFile>,
        key: String,
        value: String,
        description: String,
        addToAllLocales: Boolean,
        placeholders: List<String> = emptyList()
    ) {
        val targetFiles = if (addToAllLocales) listOf(templateFile) + otherFiles else listOf(templateFile)
        val psiManager = PsiManager.getInstance(project)
        val psiFiles = targetFiles.mapNotNull { psiManager.findFile(it) as? JsonFile }
        if (psiFiles.isEmpty()) return

        val modifiedFiles = linkedSetOf<JsonFile>()
        WriteCommandAction.runWriteCommandAction(project, "Add ARB Key '$key'", null, {
            val generator = JsonElementGenerator(project)
            for ((index, jsonFile) in psiFiles.withIndex()) {
                val rootObj = ensureRootObject(project, jsonFile) ?: continue
                var changed = false
                if (rootObj.findProperty(key) == null) {
                    val prop = generator.createProperty(key, quoteJson(value))
                    JsonPsiUtil.addProperty(rootObj, prop, false)
                    changed = true
                }
                if (index == 0 && (description.isNotBlank() || placeholders.isNotEmpty()) && rootObj.findProperty("@$key") == null) {
                    val editable = placeholders.map { EditablePlaceholder(it) }
                    val metaProp = generator.createProperty("@$key", buildFullMetadataJson(description, editable))
                    JsonPsiUtil.addProperty(rootObj, metaProp, false)
                    changed = true
                }
                if (changed) {
                    CodeStyleManager.getInstance(project).reformat(rootObj)
                    modifiedFiles += jsonFile
                }
            }
            PsiDocumentManager.getInstance(project).commitAllDocuments()
        }, *psiFiles.toTypedArray())
        saveFilesToDisk(project, modifiedFiles)
    }

    fun renameKeyAcrossFiles(project: Project, files: List<VirtualFile>, oldKey: String, newKey: String): Boolean {
        if (oldKey == newKey || newKey.isBlank()) return false
        val psiManager = PsiManager.getInstance(project)
        val jsonFiles = files.mapNotNull { psiManager.findFile(it) as? JsonFile }
        if (jsonFiles.isEmpty()) return false

        val modifiedFiles = linkedSetOf<JsonFile>()
        WriteCommandAction.runWriteCommandAction(project, "Rename ARB Key '$oldKey' to '$newKey'", null, {
            for (jsonFile in jsonFiles) {
                val rootObj = jsonFile.topLevelValue as? JsonObject ?: continue
                var changed = false
                rootObj.findProperty(oldKey)?.let {
                    it.setName(newKey)
                    changed = true
                }
                rootObj.findProperty("@$oldKey")?.let {
                    it.setName("@$newKey")
                    changed = true
                }
                if (changed) {
                    CodeStyleManager.getInstance(project).reformat(rootObj)
                    modifiedFiles += jsonFile
                }
            }
            PsiDocumentManager.getInstance(project).commitAllDocuments()
        }, *jsonFiles.toTypedArray())
        saveFilesToDisk(project, modifiedFiles)
        return true
    }

    fun deleteKeyAcrossFiles(project: Project, files: List<VirtualFile>, key: String) {
        val psiManager = PsiManager.getInstance(project)
        val jsonFiles = files.mapNotNull { psiManager.findFile(it) as? JsonFile }
        if (jsonFiles.isEmpty()) return

        val modifiedFiles = linkedSetOf<JsonFile>()
        WriteCommandAction.runWriteCommandAction(project, "Delete ARB Key '$key'", null, {
            for (jsonFile in jsonFiles) {
                val rootObj = jsonFile.topLevelValue as? JsonObject ?: continue
                var changed = false
                rootObj.findProperty(key)?.let {
                    it.delete()
                    changed = true
                }
                rootObj.findProperty("@$key")?.let {
                    it.delete()
                    changed = true
                }
                if (changed) {
                    CodeStyleManager.getInstance(project).reformat(rootObj)
                    modifiedFiles += jsonFile
                }
            }
            PsiDocumentManager.getInstance(project).commitAllDocuments()
        }, *jsonFiles.toTypedArray())
        saveFilesToDisk(project, modifiedFiles)
    }

    fun createLocaleFile(
        project: Project,
        arbDir: VirtualFile,
        fileName: String,
        localeCode: String,
        templateFile: VirtualFile? = null,
        copyKeysFromTemplate: Boolean = false
    ): VirtualFile? {
        val normalizedName = if (fileName.endsWith(".arb", ignoreCase = true)) fileName else "$fileName.arb"
        arbDir.findChild(normalizedName)?.let { return it }

        var createdVf: VirtualFile? = null
        WriteCommandAction.runWriteCommandAction(project, "Create ARB Locale '$normalizedName'", null, {
            createdVf = arbDir.createChildData(ArbFileWriter::class.java, normalizedName)
            val sb = StringBuilder()
            sb.append("{\n  \"@@locale\": ").append(quoteJson(localeCode))
            if (copyKeysFromTemplate && templateFile != null) {
                val tplJson = PsiManager.getInstance(project).findFile(templateFile) as? JsonFile
                val tplMessages = tplJson?.let { ArbPsiExtractor.extract(it).document.messages }.orEmpty()
                for ((k, entry) in tplMessages) {
                    sb.append(",\n  ").append(quoteJson(k)).append(": ").append(quoteJson(entry.value))
                }
            }
            sb.append("\n}\n")
            VfsUtil.saveText(createdVf!!, sb.toString())
            PsiDocumentManager.getInstance(project).commitAllDocuments()
        })
        return createdVf
    }

    fun saveL10nYaml(
        project: Project,
        packageRoot: VirtualFile,
        arbDir: String,
        templateArbFile: String,
        outputClass: String,
        useEscaping: Boolean
    ): VirtualFile? {
        var yamlVf = packageRoot.findChild("l10n.yaml")
        WriteCommandAction.runWriteCommandAction(project, "Update l10n.yaml", null, {
            val existingLines = if (yamlVf != null && !yamlVf!!.isDirectory) {
                VfsUtil.loadText(yamlVf!!).lines()
            } else {
                yamlVf = packageRoot.createChildData(ArbFileWriter::class.java, "l10n.yaml")
                emptyList()
            }

            val updatedKeys = linkedMapOf(
                "arb-dir" to arbDir.trim(),
                "template-arb-file" to templateArbFile.trim(),
                "output-class" to outputClass.trim(),
                "use-escaping" to useEscaping.toString()
            )
            val seen = mutableSetOf<String>()
            val outLines = mutableListOf<String>()
            for (line in existingLines) {
                val trimmed = line.trimStart()
                val colon = trimmed.indexOf(':')
                if (colon > 0 && !trimmed.startsWith("#")) {
                    val k = trimmed.substring(0, colon).trim()
                    if (k in updatedKeys) {
                        outLines += "$k: ${updatedKeys[k]}"
                        seen += k
                        continue
                    }
                }
                if (line.isNotEmpty() || outLines.isNotEmpty()) {
                    outLines += line
                }
            }
            for ((k, v) in updatedKeys) {
                if (k !in seen && v.isNotEmpty()) {
                    outLines += "$k: $v"
                }
            }
            VfsUtil.saveText(yamlVf!!, outLines.joinToString("\n").trimEnd() + "\n")
            PsiDocumentManager.getInstance(project).commitAllDocuments()
        })
        return yamlVf
    }

    fun saveArbEditorYaml(
        project: Project,
        packageRoot: VirtualFile,
        callTemplate: String,
        importUri: String,
        autoRunGenL10n: Boolean = true,
        genL10nCommand: String = "",
        addStubEntries: Boolean = false
    ): VirtualFile? {
        var yamlVf = packageRoot.findChild("arb_editor.yaml")
        WriteCommandAction.runWriteCommandAction(project, "Save arb_editor.yaml", null, {
            if (yamlVf == null || yamlVf!!.isDirectory) {
                yamlVf = packageRoot.createChildData(ArbFileWriter::class.java, "arb_editor.yaml")
            }
            val lines = buildList {
                add("# ARB Studio project configuration (safe to commit to Git)")
                if (callTemplate.isNotBlank()) {
                    add("call_template: ${quoteYamlValue(callTemplate.trim())}")
                }
                if (importUri.isNotBlank()) {
                    add("import_uri: ${quoteYamlValue(importUri.trim())}")
                }
                if (genL10nCommand.isNotBlank()) {
                    add("gen_l10n_command: ${quoteYamlValue(genL10nCommand.trim())}")
                }
                add("auto_run_gen_l10n: $autoRunGenL10n")
                add("add_stub_entries: $addStubEntries")
            }
            VfsUtil.saveText(yamlVf!!, lines.joinToString("\n") + "\n")
            PsiDocumentManager.getInstance(project).commitAllDocuments()
        })
        return yamlVf
    }

    private fun quoteYamlValue(raw: String): String =
        "\"${raw.replace("\"", "\\\"")}\""

    fun applyCsvImport(
        project: Project,
        localeFilesByName: Map<String, VirtualFile>,
        templateFile: VirtualFile?,
        rows: List<ArbCsvImportRow>
    ): Int {
        val psiManager = PsiManager.getInstance(project)
        val psiFilesByName = localeFilesByName.mapValues { (_, vf) ->
            psiManager.findFile(vf) as? JsonFile
        }
        val templateJson = templateFile?.let { psiManager.findFile(it) as? JsonFile }
        val touchedPsi = (psiFilesByName.values.filterNotNull() + listOfNotNull(templateJson)).distinct()
        if (touchedPsi.isEmpty()) return 0

        var updatedCells = 0
        val modifiedFiles = linkedSetOf<JsonFile>()
        WriteCommandAction.runWriteCommandAction(project, "Import ARB Translations from CSV", null, {
            val generator = JsonElementGenerator(project)
            val modifiedRoots = linkedSetOf<JsonObject>()

            for (row in rows) {
                if (row.description != null && templateJson != null) {
                    val tplRoot = ensureRootObject(project, templateJson)
                    if (tplRoot != null && row.description.isNotBlank()) {
                        if (upsertDescriptionInRoot(generator, tplRoot, row.key, row.description)) {
                            modifiedRoots += tplRoot
                        }
                        modifiedFiles += templateJson
                    }
                }

                for ((fileName, text) in row.translationsByFileName) {
                    val targetJson = psiFilesByName[fileName] ?: continue
                    val rootObj = ensureRootObject(project, targetJson) ?: continue
                    val existingVal = ArbPsiExtractor.extract(targetJson).document.messages[row.key]?.value
                    if (existingVal != text) {
                        upsertMessageInRoot(generator, rootObj, row.key, text)
                        modifiedRoots += rootObj
                        modifiedFiles += targetJson
                        updatedCells++
                    }
                }
            }

            for (root in modifiedRoots) {
                CodeStyleManager.getInstance(project).reformat(root)
            }
            PsiDocumentManager.getInstance(project).commitAllDocuments()
        }, *touchedPsi.toTypedArray())
        saveFilesToDisk(project, modifiedFiles)
        return updatedCells
    }

    fun syncMissingKeysFromTemplate(
        project: Project,
        templateFile: VirtualFile,
        targetFiles: List<VirtualFile>
    ): Int {
        val psiManager = PsiManager.getInstance(project)
        val templateJson = psiManager.findFile(templateFile) as? JsonFile ?: return 0
        val templateMessages = ArbPsiExtractor.extract(templateJson).document.messages
        if (templateMessages.isEmpty()) return 0

        val targetJsons = targetFiles
            .filter { it != templateFile }
            .mapNotNull { psiManager.findFile(it) as? JsonFile }
        if (targetJsons.isEmpty()) return 0

        var addedCount = 0
        val modifiedFiles = linkedSetOf<JsonFile>()
        WriteCommandAction.runWriteCommandAction(project, "Sync Missing ARB Keys", null, {
            val generator = JsonElementGenerator(project)
            for (targetJson in targetJsons) {
                val rootObj = ensureRootObject(project, targetJson) ?: continue
                val existing = ArbPsiExtractor.extract(targetJson).document.messages
                var changed = false
                for ((key, entry) in templateMessages) {
                    if (key !in existing) {
                        val prop = generator.createProperty(key, quoteJson(entry.value))
                        JsonPsiUtil.addProperty(rootObj, prop, false)
                        addedCount++
                        changed = true
                    }
                }
                if (changed) {
                    CodeStyleManager.getInstance(project).reformat(rootObj)
                    modifiedFiles += targetJson
                }
            }
            PsiDocumentManager.getInstance(project).commitAllDocuments()
        }, *targetJsons.toTypedArray())
        saveFilesToDisk(project, modifiedFiles)
        return addedCount
    }

    private fun saveFilesToDisk(project: Project, files: Collection<JsonFile>) {
        if (files.isEmpty()) return
        val saveBlock = Runnable {
            if (project.isDisposed) return@Runnable
            val psiDocManager = PsiDocumentManager.getInstance(project)
            val fileDocManager = FileDocumentManager.getInstance()
            for (psiFile in files) {
                val doc = psiDocManager.getDocument(psiFile) ?: continue
                if (fileDocManager.isDocumentUnsaved(doc)) {
                    fileDocManager.saveDocument(doc)
                }
            }
        }
        val app = ApplicationManager.getApplication()
        if (app.isDispatchThread) {
            saveBlock.run()
        } else {
            app.invokeAndWait(saveBlock)
        }
    }

    /** Returns true if a structural property was added (requiring root reformat). */
    private fun upsertMessageInRoot(
        generator: JsonElementGenerator,
        rootObj: JsonObject,
        key: String,
        newValue: String
    ): Boolean {
        val existing = rootObj.findProperty(key)
        if (existing != null) {
            existing.value?.replace(generator.createStringLiteral(newValue))
            return false
        }
        val prop = generator.createProperty(key, quoteJson(newValue))
        JsonPsiUtil.addProperty(rootObj, prop, false)
        return true
    }

    private fun upsertDescriptionInRoot(
        generator: JsonElementGenerator,
        rootObj: JsonObject,
        key: String,
        newDescription: String
    ): Boolean {
        val metaKey = "@$key"
        val metaProp = rootObj.findProperty(metaKey)
        if (metaProp == null) {
            if (newDescription.isBlank()) return false
            val prop = generator.createProperty(metaKey, """{"description": ${quoteJson(newDescription)}}""")
            JsonPsiUtil.addProperty(rootObj, prop, false)
            return true
        }
        val metaObj = metaProp.value as? JsonObject ?: return false
        val descProp = metaObj.findProperty("description")
        if (descProp != null) {
            descProp.value?.replace(generator.createStringLiteral(newDescription))
            return false
        }
        val prop = generator.createProperty("description", quoteJson(newDescription))
        JsonPsiUtil.addProperty(metaObj, prop, true)
        return true
    }

    private fun buildFullMetadataJson(description: String, placeholders: List<EditablePlaceholder>): String {
        val parts = mutableListOf<String>()
        if (description.isNotBlank()) {
            parts += "\"description\": ${quoteJson(description)}"
        }
        if (placeholders.isNotEmpty()) {
            val pJson = placeholders.joinToString(", ") { p ->
                val fields = mutableListOf("\"type\": ${quoteJson(p.type.ifBlank { "String" })}")
                if (p.format.isNotBlank()) fields += "\"format\": ${quoteJson(p.format)}"
                if (p.example.isNotBlank()) fields += "\"example\": ${quoteJson(p.example)}"
                "${quoteJson(p.name)}: {${fields.joinToString(", ")}}"
            }
            parts += "\"placeholders\": {$pJson}"
        }
        return "{${parts.joinToString(", ")}}"
    }

    private fun ensureRootObject(project: Project, jsonFile: JsonFile): JsonObject? {
        val existing = jsonFile.topLevelValue as? JsonObject
        if (existing != null) return existing
        val generator = JsonElementGenerator(project)
        val emptyObj = generator.createObject("{}")
        return jsonFile.add(emptyObj) as? JsonObject
    }

    private fun quoteJson(raw: String): String =
        "\"${StringUtil.escapeStringCharacters(raw)}\""
}
