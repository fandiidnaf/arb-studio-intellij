package dev.fandiidnaf.arbeditorintellij.ui

import com.intellij.json.psi.JsonFile
import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.fileChooser.FileChooser
import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory
import com.intellij.openapi.fileChooser.FileChooserFactory
import com.intellij.openapi.fileChooser.FileSaverDescriptor
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.ComboBox
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.openapi.ui.Messages
import com.intellij.openapi.ui.ValidationInfo
import com.intellij.openapi.vfs.VfsUtil
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.vfs.VirtualFileManager
import com.intellij.openapi.vfs.newvfs.BulkFileListener
import com.intellij.openapi.vfs.newvfs.events.VFileEvent
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiManager
import com.intellij.ui.DocumentAdapter
import com.intellij.ui.JBColor
import com.intellij.ui.components.JBCheckBox
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextField
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.panel
import com.intellij.ui.table.JBTable
import dev.fandiidnaf.arbeditorintellij.core.ArbCsvCodec
import dev.fandiidnaf.arbeditorintellij.core.ArbLocaleSnapshot
import dev.fandiidnaf.arbeditorintellij.core.ArbTableFilter
import dev.fandiidnaf.arbeditorintellij.core.ArbTableModelBuilder
import dev.fandiidnaf.arbeditorintellij.core.ArbTableRow
import dev.fandiidnaf.arbeditorintellij.core.IcuMessageParser
import dev.fandiidnaf.arbeditorintellij.core.L10nConfig
import dev.fandiidnaf.arbeditorintellij.lang.ArbFileType
import dev.fandiidnaf.arbeditorintellij.lang.ArbPsiExtractor
import dev.fandiidnaf.arbeditorintellij.project.ArbFileWriter
import dev.fandiidnaf.arbeditorintellij.project.ArbProjectService
import dev.fandiidnaf.arbeditorintellij.project.EditablePlaceholder
import dev.fandiidnaf.arbeditorintellij.settings.ArbProjectSettings
import java.awt.BorderLayout
import java.awt.Color
import java.awt.Component
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.Font
import java.nio.charset.StandardCharsets
import javax.swing.BoxLayout
import javax.swing.JButton
import javax.swing.JComponent
import javax.swing.JPanel
import javax.swing.JTable
import javax.swing.ListSelectionModel
import javax.swing.event.DocumentEvent
import javax.swing.table.AbstractTableModel
import javax.swing.table.DefaultTableCellRenderer

class ArbTablePanel(
    private val project: Project,
    private val anchorFile: VirtualFile
) : JPanel(BorderLayout()), Disposable {

    private var localeFiles: List<VirtualFile> = emptyList()
    private var templateFile: VirtualFile? = null
    private var resolvedContext: ArbProjectService.ResolvedArbContext? = null
    private var allRows: List<ArbTableRow> = emptyList()
    private var visibleRows: List<ArbTableRow> = emptyList()

    private val tableModel = ArbSwingTableModel()
    private val table = JBTable(tableModel)

    private val searchField = JBTextField(18).apply {
        emptyText.text = "Filter keys or translations..."
    }
    private val missingOnlyCheck = JBCheckBox("Missing only")
    private val issuesOnlyCheck = JBCheckBox("Issues only")
    private val statusLabel = JBLabel("")

    private val editPlaceholdersBtn = JButton("Edit Placeholders...")
    private val renameKeyBtn = JButton("Rename Key...")
    private val deleteKeyBtn = JButton("Delete Key")

    private var isReloading = false

    init {
        buildToolbar()
        configureTable()
        add(JBScrollPane(table), BorderLayout.CENTER)
        add(statusLabel.apply {
            border = javax.swing.BorderFactory.createEmptyBorder(4, 8, 4, 8)
        }, BorderLayout.SOUTH)

        subscribeToVfsChanges()
        reload()
    }

    private fun buildToolbar() {
        val topContainer = JPanel().apply {
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
        }

        val row1 = JPanel(FlowLayout(FlowLayout.LEFT, 6, 4))
        row1.add(JBLabel("Search:"))
        row1.add(searchField)
        row1.add(missingOnlyCheck)
        row1.add(issuesOnlyCheck)
        row1.add(JButton("Add Key...").apply { addActionListener { openAddKeyDialog() } })
        row1.add(editPlaceholdersBtn.apply { addActionListener { openEditPlaceholdersDialog() } })
        row1.add(renameKeyBtn.apply { addActionListener { openRenameKeyDialog() } })
        row1.add(deleteKeyBtn.apply { addActionListener { deleteSelectedKey() } })

        val row2 = JPanel(FlowLayout(FlowLayout.LEFT, 6, 4))
        row2.add(JButton("+ Add Locale...").apply { addActionListener { openAddLocaleDialog() } })
        row2.add(JButton("Sync Missing Keys").apply { addActionListener { syncMissingKeys() } })
        row2.add(JButton("Configure l10n.yaml...").apply { addActionListener { openConfigureL10nDialog() } })
        row2.add(JButton("Export CSV...").apply { addActionListener { exportCsv() } })
        row2.add(JButton("Import CSV...").apply { addActionListener { importCsv() } })
        row2.add(JButton("Refresh").apply { addActionListener { reload() } })

        topContainer.add(row1)
        topContainer.add(row2)
        add(topContainer, BorderLayout.NORTH)

        searchField.document.addDocumentListener(object : DocumentAdapter() {
            override fun textChanged(e: DocumentEvent) = applyFilter()
        })
        missingOnlyCheck.addActionListener { applyFilter() }
        issuesOnlyCheck.addActionListener { applyFilter() }
    }

    private fun configureTable() {
        table.setDefaultRenderer(Object::class.java, ArbCellRenderer())
        table.rowHeight = 26
        table.selectionModel.selectionMode = ListSelectionModel.SINGLE_SELECTION
        table.autoResizeMode = JTable.AUTO_RESIZE_SUBSEQUENT_COLUMNS
        table.putClientProperty("terminateEditOnFocusLost", true)
        table.selectionModel.addListSelectionListener { updateSelectionButtons() }
        updateSelectionButtons()
    }

    private fun updateSelectionButtons() {
        val hasSelection = table.selectedRow in visibleRows.indices
        editPlaceholdersBtn.isEnabled = hasSelection
        renameKeyBtn.isEnabled = hasSelection
        deleteKeyBtn.isEnabled = hasSelection
    }

    private fun subscribeToVfsChanges() {
        val connection = project.messageBus.connect(this)
        connection.subscribe(VirtualFileManager.VFS_CHANGES, object : BulkFileListener {
            override fun after(events: MutableList<out VFileEvent>) {
                val touchesArb = events.any { event ->
                    val vf = event.file
                    vf != null && ArbFileType.isArbFile(vf)
                }
                if (touchesArb && !isReloading) {
                    ApplicationManager.getApplication().invokeLater {
                        if (!project.isDisposed) reload()
                    }
                }
            }
        })
    }

    fun reload() {
        if (project.isDisposed || !anchorFile.isValid) return
        val previouslySelectedKey = selectedRow()?.key
        isReloading = true
        try {
            PsiDocumentManager.getInstance(project).commitAllDocuments()
            val service = ArbProjectService.getInstance(project)
            val context = service.resolveContextFor(anchorFile)
            resolvedContext = context
            localeFiles = service.listArbFiles(context, anchorFile)
            templateFile = context.templateFile ?: localeFiles.firstOrNull()

            val psiManager = PsiManager.getInstance(project)
            val snapshots = localeFiles.mapNotNull { vf ->
                val jsonFile = psiManager.findFile(vf) as? JsonFile ?: return@mapNotNull null
                val doc = ArbPsiExtractor.extract(jsonFile).document
                val localeTag = doc.locale?.let { " ($it)" } ?: ""
                val templateTag = if (vf == templateFile) " [template]" else ""
                ArbLocaleSnapshot(
                    fileId = vf.path,
                    displayName = "${vf.name}$localeTag$templateTag",
                    isTemplate = vf == templateFile,
                    document = doc
                )
            }

            val options = ArbProjectSettings.getInstance(project).toValidationOptions()
            allRows = ArbTableModelBuilder.buildRows(snapshots, options)
            applyFilter()
            tableModel.fireTableStructureChanged()
            if (previouslySelectedKey != null) {
                val restoredIdx = visibleRows.indexOfFirst { it.key == previouslySelectedKey }
                if (restoredIdx >= 0) {
                    table.setRowSelectionInterval(restoredIdx, restoredIdx)
                }
            }
            updateSelectionButtons()
        } finally {
            isReloading = false
        }
    }

    private fun applyFilter() {
        val filter = ArbTableFilter(
            query = searchField.text,
            onlyMissing = missingOnlyCheck.isSelected,
            onlyIssues = issuesOnlyCheck.isSelected
        )
        visibleRows = ArbTableModelBuilder.filterRows(allRows, filter)
        tableModel.fireTableDataChanged()
        val missingCount = allRows.count { it.isMissingInAnyLocale }
        val issueCount = allRows.count { it.hasIssues }
        val tplName = templateFile?.name ?: "?"
        statusLabel.text = "Template: $tplName | Keys: ${visibleRows.size}/${allRows.size} | Missing in locales: $missingCount | Issues: $issueCount"
        updateSelectionButtons()
    }

    private fun commitActiveCellEdit() {
        if (table.isEditing) {
            table.cellEditor?.stopCellEditing()
        }
    }

    private fun selectedRow(): ArbTableRow? = visibleRows.getOrNull(table.selectedRow)

    private fun readTemplateKeys(tpl: VirtualFile?): Set<String> {
        if (tpl == null) return emptySet()
        val jsonFile = PsiManager.getInstance(project).findFile(tpl) as? JsonFile ?: return emptySet()
        return ArbPsiExtractor.extract(jsonFile).document.messages.keys
    }

    private fun openAddKeyDialog() {
        commitActiveCellEdit()
        val tpl = templateFile ?: return
        val existingKeys = readTemplateKeys(tpl)
        val defaultAddStub = resolvedContext?.arbEditorConfig?.addStubEntries == true
        val dialog = AddArbKeyDialog(
            project = project,
            existingKeys = existingKeys,
            templateFileName = tpl.name,
            defaultAddStubEntries = defaultAddStub
        )
        if (!dialog.showAndGet()) return
        val key = dialog.keyText.trim()
        if (key.isEmpty()) return

        val detectedPlaceholders = IcuMessageParser(dialog.valueText).parse().placeholders.toList()
        ArbFileWriter.addNewKey(
            project = project,
            templateFile = tpl,
            otherFiles = localeFiles.filter { it != tpl },
            key = key,
            value = dialog.valueText,
            description = dialog.descriptionText,
            addToAllLocales = dialog.addToAllLocales,
            placeholders = detectedPlaceholders
        )
        reload()
    }

    private fun openEditPlaceholdersDialog() {
        commitActiveCellEdit()
        val row = selectedRow() ?: return
        val tpl = templateFile ?: return
        val jsonFile = PsiManager.getInstance(project).findFile(tpl) as? JsonFile ?: return
        val doc = ArbPsiExtractor.extract(jsonFile).document
        val existingMeta = doc.metadata[row.key]
        val messageText = doc.messages[row.key]?.value.orEmpty()
        val usedPlaceholders = IcuMessageParser(messageText).parse().placeholders

        val initialMap = linkedMapOf<String, EditablePlaceholder>()
        existingMeta?.placeholders?.forEach { (name, def) ->
            initialMap[name] = EditablePlaceholder(
                name = name,
                type = def.type ?: "String",
                format = def.format.orEmpty(),
                example = def.example.orEmpty()
            )
        }
        for (p in usedPlaceholders) {
            initialMap.putIfAbsent(p, EditablePlaceholder(name = p, type = "String"))
        }

        val dialog = EditPlaceholdersDialog(
            project = project,
            key = row.key,
            initialDescription = existingMeta?.description ?: row.description,
            initialPlaceholders = initialMap.values.toList()
        )
        if (!dialog.showAndGet()) return

        ArbFileWriter.upsertPlaceholdersMetadata(
            project = project,
            templateFile = tpl,
            key = row.key,
            description = dialog.descriptionText,
            placeholders = dialog.placeholders
        )
        reload()
    }

    private fun openRenameKeyDialog() {
        commitActiveCellEdit()
        val row = selectedRow() ?: return
        val tpl = templateFile
        val existingKeys = readTemplateKeys(tpl)
        val validator = ArbKeyFieldValidation.inputValidator(
            existingKeys = existingKeys,
            templateFileName = tpl?.name ?: "template ARB file",
            originalKey = row.key
        )
        val newKey = Messages.showInputDialog(
            project,
            "New key name (valid Dart identifier):",
            "Rename ARB Key '${row.key}'",
            null,
            row.key,
            validator
        )?.trim().orEmpty()
        if (newKey.isEmpty() || newKey == row.key) return

        ArbFileWriter.renameKeyAcrossFiles(project, localeFiles, row.key, newKey)
        reload()
    }

    private fun deleteSelectedKey() {
        commitActiveCellEdit()
        val row = selectedRow() ?: return
        val confirm = Messages.showYesNoDialog(
            project,
            "Delete key '${row.key}' and '@${row.key}' from all ${localeFiles.size} ARB file(s)?",
            "Delete ARB Key",
            Messages.getWarningIcon()
        )
        if (confirm != Messages.YES) return

        ArbFileWriter.deleteKeyAcrossFiles(project, localeFiles, row.key)
        reload()
    }

    private fun openAddLocaleDialog() {
        val dir = resolvedContext?.arbDirectory ?: anchorFile.parent ?: return
        val tpl = templateFile
        val prefix = tpl?.name?.substringBeforeLast('_')?.plus("_") ?: "app_"
        val dialog = AddLocaleDialog(project, prefix)
        if (!dialog.showAndGet()) return

        val locale = dialog.localeCode.trim()
        val fileName = dialog.fileName.trim()
        if (locale.isEmpty() || fileName.isEmpty()) return

        ArbFileWriter.createLocaleFile(
            project = project,
            arbDir = dir,
            fileName = fileName,
            localeCode = locale,
            templateFile = tpl,
            copyKeysFromTemplate = dialog.copyFromTemplate
        )
        reload()
    }

    private fun openConfigureL10nDialog() {
        val ctx = resolvedContext ?: return
        val pkgRoot = ctx.packageRoot ?: return
        val candidateTemplates = localeFiles.map { it.name }.ifEmpty { listOf(ctx.config.templateArbFile) }
        val dialog = ConfigureL10nDialog(project, ctx.config, candidateTemplates)
        if (!dialog.showAndGet()) return

        ArbFileWriter.saveL10nYaml(
            project = project,
            packageRoot = pkgRoot,
            arbDir = dialog.arbDir,
            templateArbFile = dialog.templateArbFile,
            outputClass = dialog.outputClass,
            useEscaping = dialog.useEscaping
        )
        reload()
    }

    private fun exportCsv() {
        commitActiveCellEdit()
        val descriptor = FileSaverDescriptor("Export ARB Translations to CSV", "Save translations as UTF-8 BOM CSV", "csv")
        val saveDialog = FileChooserFactory.getInstance().createSaveFileDialog(descriptor, project)
        val wrapper = saveDialog.save(resolvedContext?.arbDirectory, "translations.csv") ?: return

        val localeCols = localeFiles.map { it.path to it.name }
        val csvContent = ArbCsvCodec.export(localeCols, allRows, includeBom = true)
        ApplicationManager.getApplication().runWriteAction {
            val vf = wrapper.getVirtualFile(true) ?: return@runWriteAction
            vf.setBinaryContent(csvContent.toByteArray(StandardCharsets.UTF_8))
        }
        statusLabel.text = "Exported ${allRows.size} key(s) to ${wrapper.file.name}"
    }

    private fun importCsv() {
        commitActiveCellEdit()
        val descriptor = FileChooserDescriptorFactory.createSingleFileDescriptor("csv")
            .withTitle("Import ARB Translations from CSV")
        val selected = FileChooser.chooseFile(descriptor, project, resolvedContext?.arbDirectory) ?: return
        val text = VfsUtil.loadText(selected)
        val parsed = ArbCsvCodec.parse(text)
        if (parsed.rows.isEmpty()) {
            Messages.showWarningDialog(
                project,
                parsed.warnings.ifEmpty { listOf("No rows found in CSV.") }.joinToString("\n"),
                "Import CSV"
            )
            return
        }

        val filesByName = localeFiles.associateBy { it.name }
        val matchedCols = parsed.localeFileColumns.filter { it in filesByName }
        if (matchedCols.isEmpty()) {
            Messages.showWarningDialog(
                project,
                "None of the CSV locale columns (${parsed.localeFileColumns.joinToString(", ")}) match existing ARB files (${filesByName.keys.joinToString(", ")}).",
                "Import CSV"
            )
            return
        }

        val warningNote = if (parsed.warnings.isNotEmpty()) "\nWarnings: ${parsed.warnings.size}" else ""
        val confirm = Messages.showYesNoDialog(
            project,
            "Import ${parsed.rows.size} key(s) into ${matchedCols.joinToString(", ")}?$warningNote",
            "Confirm CSV Import",
            Messages.getQuestionIcon()
        )
        if (confirm != Messages.YES) return

        val updated = ArbFileWriter.applyCsvImport(project, filesByName, templateFile, parsed.rows)
        reload()
        statusLabel.text = "Imported CSV: updated/added $updated translation cell(s)"
    }

    private fun syncMissingKeys() {
        commitActiveCellEdit()
        val tpl = templateFile ?: return
        ArbFileWriter.syncMissingKeysFromTemplate(project, tpl, localeFiles)
        reload()
    }

    override fun dispose() = Unit

    private inner class ArbSwingTableModel : AbstractTableModel() {
        override fun getRowCount(): Int = visibleRows.size

        override fun getColumnCount(): Int = 2 + localeFiles.size

        override fun getColumnName(column: Int): String = when (column) {
            0 -> "Key"
            1 -> "Description (@key)"
            else -> {
                val vf = localeFiles[column - 2]
                val tplTag = if (vf == templateFile) " [Primary]" else ""
                "${vf.name}$tplTag"
            }
        }

        override fun isCellEditable(rowIndex: Int, columnIndex: Int): Boolean = columnIndex > 0

        override fun getValueAt(rowIndex: Int, columnIndex: Int): Any {
            val row = visibleRows[rowIndex]
            return when (columnIndex) {
                0 -> row.key
                1 -> row.description
                else -> {
                    val vf = localeFiles[columnIndex - 2]
                    row.valuesByFileId[vf.path] ?: ""
                }
            }
        }

        override fun setValueAt(aValue: Any?, rowIndex: Int, columnIndex: Int) {
            val row = visibleRows.getOrNull(rowIndex) ?: return
            val newText = aValue?.toString() ?: ""
            if (columnIndex == 1) {
                val tpl = templateFile ?: return
                if (newText == row.description) return
                ArbFileWriter.upsertDescription(project, tpl, row.key, newText)
            } else if (columnIndex >= 2) {
                val vf = localeFiles.getOrNull(columnIndex - 2) ?: return
                val existing = row.valuesByFileId[vf.path]
                if (existing == newText) return
                ArbFileWriter.upsertMessage(project, vf, row.key, newText)
            }
            reload()
        }
    }

    private inner class ArbCellRenderer : DefaultTableCellRenderer() {
        private val missingBg = JBColor(Color(255, 248, 225), Color(70, 58, 30))
        private val issueBg = JBColor(Color(255, 235, 238), Color(78, 36, 40))

        override fun getTableCellRendererComponent(
            table: JTable,
            value: Any?,
            isSelected: Boolean,
            hasFocus: Boolean,
            row: Int,
            column: Int
        ): Component {
            val comp = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column)
            val tableRow = visibleRows.getOrNull(row)
            toolTipText = null
            font = table.font

            if (!isSelected) {
                background = table.background
                foreground = table.foreground
            }

            if (tableRow == null) return comp

            if (column == 0) {
                font = table.font.deriveFont(Font.BOLD)
                return comp
            }

            if (column >= 2) {
                val vf = localeFiles.getOrNull(column - 2)
                if (vf != null) {
                    val msgValue = tableRow.valuesByFileId[vf.path]
                    val issues = tableRow.cellIssuesByFileId[vf.path].orEmpty()
                    if (issues.isNotEmpty()) {
                        if (!isSelected) background = issueBg
                        toolTipText = issues.joinToString("\n")
                    } else if (msgValue == null) {
                        text = "<missing>"
                        if (!isSelected) {
                            background = missingBg
                            foreground = JBColor.GRAY
                        }
                        font = table.font.deriveFont(Font.ITALIC)
                        toolTipText = "Missing translation in ${vf.name}"
                    }
                }
            }
            return comp
        }
    }

    internal class AddArbKeyDialog(
        project: Project,
        existingKeys: Set<String> = emptySet(),
        templateFileName: String = "template ARB file",
        defaultAddStubEntries: Boolean = false
    ) : DialogWrapper(project) {
        internal val keyField = JBTextField()
        private val valueField = JBTextField()
        private val descField = JBTextField()
        internal val allLocalesCheck = JBCheckBox("Add stub entry to all locale files", defaultAddStubEntries)
        private var validateKeyFn: () -> ValidationInfo? = { null }

        val keyText: String get() = keyField.text
        val valueText: String get() = valueField.text
        val descriptionText: String get() = descField.text
        val addToAllLocales: Boolean get() = allLocalesCheck.isSelected

        init {
            title = "Add ARB Translation Key"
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
            row("Key (Dart identifier):") {
                cell(keyField).align(AlignX.FILL).focused()
            }
            row("Template value:") {
                cell(valueField).align(AlignX.FILL)
            }
            row("Description:") {
                cell(descField).align(AlignX.FILL)
            }
            row {
                cell(allLocalesCheck)
            }
        }
    }

    private class AddLocaleDialog(project: Project, prefix: String) : DialogWrapper(project) {
        private val localeField = JBTextField("ja")
        private val fileField = JBTextField("${prefix}ja.arb")
        private val copyCheck = JBCheckBox("Copy template keys as starting translations", true)

        val localeCode: String get() = localeField.text
        val fileName: String get() = fileField.text
        val copyFromTemplate: Boolean get() = copyCheck.isSelected

        init {
            title = "Add Locale ARB File"
            localeField.document.addDocumentListener(object : DocumentAdapter() {
                override fun textChanged(e: DocumentEvent) {
                    val loc = localeField.text.trim()
                    if (loc.isNotEmpty()) {
                        fileField.text = "$prefix$loc.arb"
                    }
                }
            })
            init()
        }

        override fun createCenterPanel(): JComponent = panel {
            row("Locale code (e.g. ja, en_US, id):") {
                cell(localeField).align(AlignX.FILL).focused()
            }
            row("ARB filename:") {
                cell(fileField).align(AlignX.FILL)
            }
            row {
                cell(copyCheck)
            }
        }
    }

    private class ConfigureL10nDialog(
        project: Project,
        config: L10nConfig,
        candidateTemplates: List<String>
    ) : DialogWrapper(project) {
        private val arbDirField = JBTextField(config.arbDir)
        private val templateCombo = ComboBox(candidateTemplates.toTypedArray()).apply {
            isEditable = true
            selectedItem = config.templateArbFile
        }
        private val outputClassField = JBTextField(config.outputClass)
        private val escapingCheck = JBCheckBox("Enable ICU escaping (use-escaping: true)", config.useEscaping)

        val arbDir: String get() = arbDirField.text
        val templateArbFile: String get() = templateCombo.editor.item?.toString().orEmpty()
        val outputClass: String get() = outputClassField.text
        val useEscaping: Boolean get() = escapingCheck.isSelected

        init {
            title = "Configure l10n.yaml"
            init()
        }

        override fun createCenterPanel(): JComponent = panel {
            row("arb-dir:") {
                cell(arbDirField).align(AlignX.FILL)
            }
            row("template-arb-file (primary):") {
                cell(templateCombo).align(AlignX.FILL)
            }
            row("output-class:") {
                cell(outputClassField).align(AlignX.FILL)
            }
            row {
                cell(escapingCheck)
            }
        }
    }

    private class EditPlaceholdersDialog(
        project: Project,
        key: String,
        initialDescription: String,
        initialPlaceholders: List<EditablePlaceholder>
    ) : DialogWrapper(project) {
        private val descField = JBTextField(initialDescription)
        private val items = initialPlaceholders.toMutableList()
        private val pModel = object : AbstractTableModel() {
            private val cols = arrayOf("Name", "Type", "Format", "Example")
            override fun getRowCount(): Int = items.size
            override fun getColumnCount(): Int = cols.size
            override fun getColumnName(column: Int): String = cols[column]
            override fun isCellEditable(rowIndex: Int, columnIndex: Int): Boolean = true
            override fun getValueAt(rowIndex: Int, columnIndex: Int): Any {
                val p = items[rowIndex]
                return when (columnIndex) {
                    0 -> p.name
                    1 -> p.type
                    2 -> p.format
                    else -> p.example
                }
            }

            override fun setValueAt(aValue: Any?, rowIndex: Int, columnIndex: Int) {
                val p = items[rowIndex]
                val s = aValue?.toString().orEmpty()
                items[rowIndex] = when (columnIndex) {
                    0 -> p.copy(name = s)
                    1 -> p.copy(type = s)
                    2 -> p.copy(format = s)
                    else -> p.copy(example = s)
                }
            }
        }
        private val pTable = JBTable(pModel).apply {
            preferredScrollableViewportSize = Dimension(480, 140)
            putClientProperty("terminateEditOnFocusLost", true)
        }

        val descriptionText: String get() = descField.text
        val placeholders: List<EditablePlaceholder>
            get() = items.filter { it.name.isNotBlank() }

        init {
            title = "Edit Metadata & Placeholders (@$key)"
            init()
        }

        override fun createCenterPanel(): JComponent = panel {
            row("Description:") {
                cell(descField).align(AlignX.FILL)
            }
            row("Placeholders:") {
                cell(JBScrollPane(pTable)).align(AlignX.FILL)
            }
            row {
                button("+ Add Placeholder") {
                    items += EditablePlaceholder("param${items.size + 1}", "String")
                    pModel.fireTableRowsInserted(items.size - 1, items.size - 1)
                }
                button("- Remove Selected") {
                    val idx = pTable.selectedRow
                    if (idx in items.indices) {
                        items.removeAt(idx)
                        pModel.fireTableRowsDeleted(idx, idx)
                    }
                }
            }
        }
    }
}
