package dev.fandiidnaf.arbeditorintellij.settings

import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import dev.fandiidnaf.arbeditorintellij.core.ArbDiagnosticCode
import dev.fandiidnaf.arbeditorintellij.core.ArbValidationOptions

@Service(Service.Level.PROJECT)
@State(
    name = "ArbEditorProjectSettings",
    storages = [Storage("arbEditor.xml")]
)
class ArbProjectSettings : PersistentStateComponent<ArbProjectSettings.State> {

    data class State(
        var arbDirOverride: String = "",
        var templateFileOverride: String = "",
        var callTemplateOverride: String = "",
        var importUriOverride: String = "",
        var autoRunGenL10n: Boolean = true,
        var genL10nCommandOverride: String = "",
        var addStubEntries: Boolean = false,
        var requireMetadataForKeys: Boolean = false,
        var checkUnusedPlaceholders: Boolean = true,
        var checkKeyNaming: Boolean = true,
        var enableCrossFileValidation: Boolean = true,
        var suppressedCodes: MutableList<String> = mutableListOf()
    )

    private var myState = State()

    override fun getState(): State = myState

    override fun loadState(state: State) {
        myState = state
    }

    fun toValidationOptions(): ArbValidationOptions {
        val suppressed = myState.suppressedCodes
            .mapNotNull { runCatching { ArbDiagnosticCode.valueOf(it) }.getOrNull() }
            .toSet()
        return ArbValidationOptions(
            requireMetadataForKeys = myState.requireMetadataForKeys,
            checkUnusedPlaceholders = myState.checkUnusedPlaceholders,
            checkKeyNaming = myState.checkKeyNaming,
            suppressedCodes = suppressed
        )
    }

    fun suppressCode(code: ArbDiagnosticCode) {
        if (code.name !in myState.suppressedCodes) {
            myState.suppressedCodes.add(code.name)
        }
    }

    companion object {
        fun getInstance(project: Project): ArbProjectSettings = project.service()
    }
}
