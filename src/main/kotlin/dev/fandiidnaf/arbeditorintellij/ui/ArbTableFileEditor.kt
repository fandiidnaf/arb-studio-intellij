package dev.fandiidnaf.arbeditorintellij.ui

import com.intellij.openapi.fileEditor.FileEditor
import com.intellij.openapi.fileEditor.FileEditorPolicy
import com.intellij.openapi.fileEditor.FileEditorProvider
import com.intellij.openapi.fileEditor.FileEditorState
import com.intellij.openapi.fileEditor.TextEditor
import com.intellij.openapi.fileEditor.TextEditorWithPreview
import com.intellij.openapi.fileEditor.impl.text.TextEditorProvider
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.util.UserDataHolderBase
import com.intellij.openapi.vfs.VirtualFile
import dev.fandiidnaf.arbeditorintellij.lang.ArbFileType
import java.beans.PropertyChangeListener
import javax.swing.JComponent

class ArbTableFileEditor(
    project: Project,
    private val file: VirtualFile
) : UserDataHolderBase(), FileEditor {

    private val panel = ArbTablePanel(project, file)

    init {
        Disposer.register(this, panel)
    }

    fun reload() = panel.reload()

    override fun getComponent(): JComponent = panel

    override fun getPreferredFocusedComponent(): JComponent = panel

    override fun getName(): String = "ARB Table"

    override fun setState(state: FileEditorState) = Unit

    override fun isModified(): Boolean = false

    override fun isValid(): Boolean = file.isValid

    override fun selectNotify() {
        panel.reload()
    }

    override fun addPropertyChangeListener(listener: PropertyChangeListener) = Unit

    override fun removePropertyChangeListener(listener: PropertyChangeListener) = Unit

    override fun getFile(): VirtualFile = file

    override fun dispose() = Unit
}

class ArbSplitEditor(
    textEditor: TextEditor,
    private val tableEditor: ArbTableFileEditor
) : TextEditorWithPreview(
    textEditor,
    tableEditor,
    "ARB Studio",
    Layout.SHOW_EDITOR
) {
    override fun onLayoutChange(oldValue: Layout?, newValue: Layout?) {
        super.onLayoutChange(oldValue, newValue)
        if (newValue == Layout.SHOW_EDITOR_AND_PREVIEW || newValue == Layout.SHOW_PREVIEW) {
            tableEditor.reload()
        }
    }
}

class ArbTableFileEditorProvider : FileEditorProvider, DumbAware {

    override fun accept(project: Project, file: VirtualFile): Boolean {
        return ArbFileType.isArbFile(file)
    }

    override fun createEditor(project: Project, file: VirtualFile): FileEditor {
        val textEditor = TextEditorProvider.getInstance().createEditor(project, file) as TextEditor
        val tableEditor = ArbTableFileEditor(project, file)
        return ArbSplitEditor(textEditor, tableEditor)
    }

    override fun getEditorTypeId(): String = "arb-split-table-editor"

    override fun getPolicy(): FileEditorPolicy = FileEditorPolicy.HIDE_DEFAULT_EDITOR
}
