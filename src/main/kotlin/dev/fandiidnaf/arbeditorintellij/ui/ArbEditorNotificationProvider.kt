package dev.fandiidnaf.arbeditorintellij.ui

import com.intellij.json.psi.JsonFile
import com.intellij.openapi.fileEditor.FileEditor
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.fileEditor.TextEditorWithPreview
import com.intellij.openapi.options.ShowSettingsUtil
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiManager
import com.intellij.ui.EditorNotificationPanel
import com.intellij.ui.EditorNotificationProvider
import dev.fandiidnaf.arbeditorintellij.core.ConfigSource
import dev.fandiidnaf.arbeditorintellij.lang.ArbFileType
import dev.fandiidnaf.arbeditorintellij.lang.ArbIcons
import dev.fandiidnaf.arbeditorintellij.lang.ArbPsiExtractor
import dev.fandiidnaf.arbeditorintellij.project.ArbProjectService
import dev.fandiidnaf.arbeditorintellij.settings.ArbSettingsConfigurable
import java.util.function.Function
import javax.swing.JComponent

/**
 * Displays a concise context banner above `.arb` files explaining the resolved
 * primary template, locale role, and `l10n.yaml` / `flutter_intl` source.
 */
class ArbEditorNotificationProvider : EditorNotificationProvider, DumbAware {

    override fun collectNotificationData(
        project: Project,
        file: VirtualFile
    ): Function<in FileEditor, out JComponent?>? {
        if (!ArbFileType.isArbFile(file)) return null

        val context = ArbProjectService.getInstance(project).resolveContextFor(file)
        val jsonFile = PsiManager.getInstance(project).findFile(file) as? JsonFile
        val currentLocale = jsonFile?.let { ArbPsiExtractor.extract(it).document.locale } ?: "?"
        val sourceLabel = when (context.config.source) {
            ConfigSource.L10N_YAML -> "l10n.yaml"
            ConfigSource.FLUTTER_INTL_PUBSPEC -> "pubspec.yaml (flutter_intl)"
            ConfigSource.MANUAL_SETTINGS -> "ARB Editor Settings"
            ConfigSource.FALLBACK_DISCOVERY -> "auto-discovery"
        }

        val templateFile = context.templateFile
        val isTemplate = templateFile == null || templateFile == file
        val escapingTag = if (context.config.useEscaping) " | use-escaping: true" else ""

        val summaryText = if (isTemplate) {
            "ARB Primary Template (locale: $currentLocale) via $sourceLabel$escapingTag — Declare @metadata & placeholders here."
        } else {
            val tplLocale = context.templateLocale ?: "?"
            "ARB Translation (locale: $currentLocale) -> Primary template: ${templateFile.name} ($tplLocale) via $sourceLabel."
        }

        return Function { fileEditor ->
            EditorNotificationPanel(fileEditor, EditorNotificationPanel.Status.Info).apply {
                icon(ArbIcons.FILE)
                text = summaryText
                if (fileEditor is ArbSplitEditor) {
                    createActionLabel("Table View") {
                        fileEditor.setLayout(TextEditorWithPreview.Layout.SHOW_PREVIEW)
                    }
                    createActionLabel("Split View") {
                        fileEditor.setLayout(TextEditorWithPreview.Layout.SHOW_EDITOR_AND_PREVIEW)
                    }
                }
                if (!isTemplate) {
                    createActionLabel("Open ${templateFile.name}") {
                        FileEditorManager.getInstance(project).openFile(templateFile, true)
                    }
                }
                context.l10nYamlFile?.let { yamlVf ->
                    createActionLabel("Open l10n.yaml") {
                        FileEditorManager.getInstance(project).openFile(yamlVf, true)
                    }
                }
                createActionLabel("ARB Settings") {
                    ShowSettingsUtil.getInstance().showSettingsDialog(project, ArbSettingsConfigurable::class.java)
                }
            }
        }
    }
}
