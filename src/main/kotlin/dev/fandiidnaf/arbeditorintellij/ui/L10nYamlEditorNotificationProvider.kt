package dev.fandiidnaf.arbeditorintellij.ui

import com.intellij.openapi.fileEditor.FileEditor
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.ui.EditorNotificationPanel
import com.intellij.ui.EditorNotificationProvider
import dev.fandiidnaf.arbeditorintellij.core.DartStringConverter
import dev.fandiidnaf.arbeditorintellij.lang.ArbIcons
import dev.fandiidnaf.arbeditorintellij.project.ArbFileWriter
import dev.fandiidnaf.arbeditorintellij.project.ArbProjectService
import dev.fandiidnaf.arbeditorintellij.project.FlutterGenL10nRunner
import java.util.function.Function
import javax.swing.JComponent

/**
 * Displays a helpful context banner above `l10n.yaml` and `arb_editor.yaml` with quick links
 * to run `flutter gen-l10n`, open the primary `.arb` template, or configure `arb_editor.yaml`.
 */
class L10nYamlEditorNotificationProvider : EditorNotificationProvider, DumbAware {

    override fun collectNotificationData(
        project: Project,
        file: VirtualFile
    ): Function<in FileEditor, out JComponent?>? {
        if (file.name != "l10n.yaml" && file.name != "arb_editor.yaml") return null

        val packageRoot = file.parent ?: return null
        val context = ArbProjectService.getInstance(project).resolveContextFor(file)

        val text = if (file.name == "l10n.yaml") {
            val tplInfo = context.templateFile?.name ?: "${context.config.templateArbFile} (not found)"
            "Flutter L10n Config • Primary template: $tplInfo • Class: ${context.config.outputClass} • nullable-getter: ${context.config.nullableGetter}"
        } else {
            "ARB Studio Overrides • Call: ${context.effectiveCallTemplate} • Command: ${context.effectiveGenL10nCommand}"
        }

        return Function { fileEditor ->
            EditorNotificationPanel(fileEditor, EditorNotificationPanel.Status.Info).apply {
                icon(ArbIcons.FILE)
                this.text = text
                createActionLabel("Run '${context.effectiveGenL10nCommand}'") {
                    FlutterGenL10nRunner.runAsync(project, packageRoot, context.effectiveGenL10nCommand)
                }
                context.templateFile?.let { tplVf ->
                    createActionLabel("Open ${tplVf.name}") {
                        FileEditorManager.getInstance(project).openFile(tplVf, true)
                    }
                }
                if (file.name == "l10n.yaml") {
                    val editorYaml = context.arbEditorYamlFile
                    if (editorYaml != null) {
                        createActionLabel("Open arb_editor.yaml") {
                            FileEditorManager.getInstance(project).openFile(editorYaml, true)
                        }
                    } else {
                        createActionLabel("Create arb_editor.yaml") {
                            val created = ArbFileWriter.saveArbEditorYaml(
                                project = project,
                                packageRoot = packageRoot,
                                callTemplate = DartStringConverter.defaultCallTemplate(context.config),
                                importUri = context.resolvedImportUri,
                                autoRunGenL10n = true,
                                genL10nCommand = context.effectiveGenL10nCommand,
                                addStubEntries = context.arbEditorConfig.addStubEntries
                            )
                            if (created != null) {
                                FileEditorManager.getInstance(project).openFile(created, true)
                            }
                        }
                    }
                }
            }
        }
    }
}
