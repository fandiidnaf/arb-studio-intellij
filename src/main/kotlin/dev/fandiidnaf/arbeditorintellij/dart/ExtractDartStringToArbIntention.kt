package dev.fandiidnaf.arbeditorintellij.dart

import com.intellij.codeInsight.intention.IntentionAction
import com.intellij.codeInsight.intention.PsiElementBaseIntentionAction
import com.intellij.json.psi.JsonFile
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.ComboBox
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.openapi.ui.ValidationInfo
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiManager
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.ui.components.JBCheckBox
import com.intellij.ui.components.JBTextField
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.panel
import com.jetbrains.lang.dart.psi.DartImportStatement
import com.jetbrains.lang.dart.psi.DartStringLiteralExpression
import com.jetbrains.lang.dart.psi.DartUriElement
import com.jetbrains.lang.dart.util.DartElementGenerator
import dev.fandiidnaf.arbeditorintellij.core.DartImportHelper
import dev.fandiidnaf.arbeditorintellij.core.DartStringConverter
import dev.fandiidnaf.arbeditorintellij.core.ExtractedDartPlaceholder
import dev.fandiidnaf.arbeditorintellij.core.L10nConfig
import dev.fandiidnaf.arbeditorintellij.lang.ArbPsiExtractor
import dev.fandiidnaf.arbeditorintellij.project.ArbFileWriter
import dev.fandiidnaf.arbeditorintellij.project.ArbProjectService
import dev.fandiidnaf.arbeditorintellij.project.FlutterGenL10nRunner
import dev.fandiidnaf.arbeditorintellij.ui.ArbKeyFieldValidation
import javax.swing.JComponent

class ExtractDartStringToArbIntention : PsiElementBaseIntentionAction(), IntentionAction {

    override fun getText(): String = "Extract string to ARB"

    override fun getFamilyName(): String = "Extract string to ARB"

    override fun startInWriteAction(): Boolean = false

    override fun isAvailable(project: Project, editor: Editor?, element: PsiElement): Boolean {
        val literal = PsiTreeUtil.getParentOfType(element, DartStringLiteralExpression::class.java, false)
            ?: return false
        if (PsiTreeUtil.getParentOfType(literal, DartUriElement::class.java) != null) return false

        val vFile = element.containingFile?.virtualFile ?: return false
        val context = ArbProjectService.getInstance(project).resolveContextFor(vFile)
        return context.templateFile != null
    }

    override fun invoke(project: Project, editor: Editor?, element: PsiElement) {
        val literal = PsiTreeUtil.getParentOfType(element, DartStringLiteralExpression::class.java, false) ?: return
        val dartFile = literal.containingFile ?: return
        val vFile = dartFile.virtualFile ?: return

        val context = ArbProjectService.getInstance(project).resolveContextFor(vFile)
        val templateVf = context.templateFile ?: return
        val siblingFiles = ArbProjectService.getInstance(project).listArbFiles(context, templateVf)
            .filter { it != templateVf }

        val templateJson = PsiManager.getInstance(project).findFile(templateVf) as? JsonFile
        val existingKeys = templateJson?.let { ArbPsiExtractor.extract(it).document.messages.keys } ?: emptySet()

        val converted = DartStringConverter.convert(literal.text)
        val suggestedKey = DartStringConverter.suggestKey(converted.arbMessage, existingKeys)

        val dialog = ExtractArbDialog(
            project = project,
            context = context,
            defaultKey = suggestedKey,
            defaultValue = converted.arbMessage,
            placeholderNames = converted.placeholders.map { it.name },
            hasOtherLocales = siblingFiles.isNotEmpty(),
            existingKeys = existingKeys,
            templateFileName = templateVf.name
        )
        if (!dialog.showAndGet()) return

        val key = dialog.keyText.trim()
        if (key.isEmpty()) return

        performExtraction(
            project = project,
            dartFile = dartFile,
            literal = literal,
            templateFile = templateVf,
            otherFiles = siblingFiles,
            config = context.config,
            key = key,
            arbValue = dialog.valueText,
            description = dialog.descriptionText,
            addToAllLocales = dialog.addToAllLocales,
            placeholders = converted.placeholders,
            customCallTemplate = dialog.callTemplateText,
            importUri = dialog.importUriText,
            packageRoot = context.packageRoot,
            runGenL10n = dialog.runGenL10n,
            genL10nCommand = dialog.genL10nCommandText,
            saveProjectDefaults = dialog.saveAsProjectDefault,
            addStubEntriesSetting = dialog.addStubEntriesSetting
        )
    }

    companion object {
        fun performExtraction(
            project: Project,
            dartFile: PsiFile,
            literal: DartStringLiteralExpression,
            templateFile: VirtualFile,
            otherFiles: List<VirtualFile>,
            config: L10nConfig,
            key: String,
            arbValue: String,
            description: String,
            addToAllLocales: Boolean,
            placeholders: List<ExtractedDartPlaceholder>,
            customCallTemplate: String? = null,
            importUri: String? = null,
            packageRoot: VirtualFile? = null,
            runGenL10n: Boolean = false,
            genL10nCommand: String? = null,
            saveProjectDefaults: Boolean = false,
            addStubEntriesSetting: Boolean = addToAllLocales
        ) {
            ArbFileWriter.addNewKey(
                project = project,
                templateFile = templateFile,
                otherFiles = otherFiles,
                key = key,
                value = arbValue,
                description = description,
                addToAllLocales = addToAllLocales,
                placeholders = placeholders.map { it.name }
            )

            val replacementCode = DartStringConverter.buildDartCall(
                config = config,
                key = key,
                placeholders = placeholders,
                useNullAssertion = !config.isFlutterIntl && config.nullableGetter,
                customCallTemplate = customCallTemplate
            )

            WriteCommandAction.runWriteCommandAction(project, "Replace String with '$key'", null, {
                val expr = DartElementGenerator.createExpressionFromText(project, replacementCode)
                    ?: return@runWriteCommandAction
                literal.replace(expr)

                val cleanUri = importUri?.trim()?.takeIf { it.isNotEmpty() }
                if (cleanUri != null) {
                    ensureDartImport(project, dartFile, cleanUri)
                }
                PsiDocumentManager.getInstance(project).commitAllDocuments()
            }, dartFile)

            if (saveProjectDefaults && packageRoot != null) {
                ArbFileWriter.saveArbEditorYaml(
                    project = project,
                    packageRoot = packageRoot,
                    callTemplate = customCallTemplate.orEmpty(),
                    importUri = importUri.orEmpty(),
                    autoRunGenL10n = runGenL10n,
                    genL10nCommand = genL10nCommand.orEmpty(),
                    addStubEntries = addStubEntriesSetting
                )
            }

            // Always persist modified .arb / .dart documents to disk before running CLI generator
            FileDocumentManager.getInstance().saveAllDocuments()

            if (runGenL10n && packageRoot != null) {
                FlutterGenL10nRunner.runAsync(project, packageRoot, genL10nCommand)
            }
        }

        fun ensureDartImport(project: Project, dartFile: PsiFile, importUri: String): Boolean {
            val existingImports = PsiTreeUtil.getChildrenOfTypeAsList(dartFile, DartImportStatement::class.java)
            val existingUris = existingImports.map { it.uriString }
            val insertIdx = DartImportHelper.computeInsertionIndex(existingUris, importUri) ?: return false

            val dummy = DartElementGenerator.createDummyFile(project, "import '$importUri';\n")
            val newImport = PsiTreeUtil.findChildOfType(dummy, DartImportStatement::class.java) ?: return false

            val document = PsiDocumentManager.getInstance(project).getDocument(dartFile)
            if (document != null) {
                PsiDocumentManager.getInstance(project).doPostponedOperationsAndUnblockDocument(document)
                val insertOffset = when {
                    existingImports.isEmpty() -> 0
                    insertIdx < existingImports.size -> existingImports[insertIdx].textRange.startOffset
                    else -> existingImports.last().textRange.endOffset
                }
                val textToInsert = when {
                    existingImports.isEmpty() -> "import '$importUri';\n\n"
                    insertIdx < existingImports.size -> "import '$importUri';\n"
                    else -> "\nimport '$importUri';"
                }
                document.insertString(insertOffset, textToInsert)
                PsiDocumentManager.getInstance(project).commitDocument(document)
                return true
            }

            // Fallback PSI insertion
            if (existingImports.isEmpty()) {
                dartFile.addBefore(newImport, dartFile.firstChild)
            } else if (insertIdx < existingImports.size) {
                dartFile.addBefore(newImport, existingImports[insertIdx])
            } else {
                dartFile.addAfter(newImport, existingImports.last())
            }
            return true
        }
    }

    internal class ExtractArbDialog(
        project: Project,
        context: ArbProjectService.ResolvedArbContext,
        defaultKey: String,
        defaultValue: String,
        placeholderNames: List<String>,
        private val hasOtherLocales: Boolean,
        existingKeys: Set<String> = emptySet(),
        templateFileName: String = context.templateFile?.name ?: context.config.templateArbFile
    ) : DialogWrapper(project) {

        internal val keyField = JBTextField(defaultKey)
        private val valueField = JBTextField(defaultValue)
        private val descField = JBTextField()

        private val callTemplatePresets = buildList {
            add(context.effectiveCallTemplate)
            add("${context.config.outputClass}.of(context).{key}")
            add("${context.config.outputClass}.of(context)!.{key}")
            add("context.l10n.{key}")
            add("context.tr.{key}")
            add("S.of(context).{key}")
        }.distinct().toTypedArray()

        private val callTemplateCombo = ComboBox(callTemplatePresets).apply {
            isEditable = true
            selectedItem = context.effectiveCallTemplate
        }
        private val importUriField = JBTextField(context.resolvedImportUri)
        private val genCommandField = JBTextField(context.effectiveGenL10nCommand)
        internal val allLocalesCheck = JBCheckBox(
            "Add stub entry to all locale files",
            context.arbEditorConfig.addStubEntries
        )
        private val runGenCheck = JBCheckBox("Run generation command after extract", context.arbEditorConfig.autoRunGenL10n)
        private val saveDefaultCheck = JBCheckBox(
            "Save call template, import URI, command & stub option to arb_editor.yaml",
            false
        )
        private var validateKeyFn: () -> ValidationInfo? = { null }

        val keyText: String get() = keyField.text
        val valueText: String get() = valueField.text
        val descriptionText: String get() = descField.text
        val callTemplateText: String get() = callTemplateCombo.editor.item?.toString().orEmpty()
        val importUriText: String get() = importUriField.text
        val genL10nCommandText: String get() = genCommandField.text
        val addToAllLocales: Boolean get() = hasOtherLocales && allLocalesCheck.isSelected
        val addStubEntriesSetting: Boolean get() = allLocalesCheck.isSelected
        val runGenL10n: Boolean get() = runGenCheck.isSelected
        val saveAsProjectDefault: Boolean get() = saveDefaultCheck.isSelected

        private val placeholderSummary = if (placeholderNames.isEmpty()) "None" else placeholderNames.joinToString(", ")

        init {
            title = "Extract String to ARB"
            init()
            validateKeyFn = ArbKeyFieldValidation.install(
                disposable = disposable,
                keyField = keyField,
                existingKeys = existingKeys,
                templateFileName = templateFileName,
                onValidityChanged = { valid -> isOKActionEnabled = valid }
            )
        }

        public override fun doValidate(): ValidationInfo? = validateKeyFn()

        override fun createCenterPanel(): JComponent = panel {
            row("ARB key:") {
                cell(keyField).align(AlignX.FILL).focused()
            }
            row("ARB message:") {
                cell(valueField).align(AlignX.FILL)
            }
            row("Description:") {
                cell(descField).align(AlignX.FILL)
            }
            row("Placeholders:") {
                label(placeholderSummary)
            }
            row("Call template:") {
                cell(callTemplateCombo)
                    .align(AlignX.FILL)
                    .comment("Any Dart syntax with {key}, e.g. context.l10n.{key} or ref.watch(l10nProvider).{key}")
            }
            row("Auto-import URI:") {
                cell(importUriField)
                    .align(AlignX.FILL)
                    .comment("Inserted alphabetically if not yet imported; leave empty to skip import.")
            }
            row("Generation command:") {
                cell(genCommandField)
                    .align(AlignX.FILL)
                    .comment("e.g. flutter gen-l10n or fvm flutter gen-l10n")
            }
            if (hasOtherLocales) {
                row {
                    cell(allLocalesCheck)
                }
            }
            row {
                cell(runGenCheck)
            }
            row {
                cell(saveDefaultCheck)
            }
        }
    }
}
