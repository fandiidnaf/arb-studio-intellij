package dev.fandiidnaf.arbeditorintellij.settings

import com.intellij.openapi.options.BoundConfigurable
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.DialogPanel
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.bindSelected
import com.intellij.ui.dsl.builder.bindText
import com.intellij.ui.dsl.builder.panel

class ArbSettingsConfigurable(private val project: Project) : BoundConfigurable("ARB Studio") {

    private val settings get() = ArbProjectSettings.getInstance(project)

    override fun createPanel(): DialogPanel {
        val state = settings.state
        return panel {
            group("Flutter L10n Project Discovery Overrides") {
                row("ARB directory override:") {
                    textField()
                        .bindText(state::arbDirOverride)
                        .align(AlignX.FILL)
                        .comment("Optional relative path (e.g. lib/l10n). Leave empty to auto-detect from l10n.yaml or pubspec.yaml.")
                }
                row("Template ARB filename override:") {
                    textField()
                        .bindText(state::templateFileOverride)
                        .align(AlignX.FILL)
                        .comment("Optional filename (e.g. app_en.arb or intl_en.arb). Leave empty for automatic fallback discovery.")
                }
            }

            group("Dart Extraction & Code Generation") {
                row("Custom call template:") {
                    textField()
                        .bindText(state::callTemplateOverride)
                        .align(AlignX.FILL)
                        .comment("Optional Dart expression template, e.g. context.l10n.{key} or ref.watch(l10nProvider).{key}. Overrides arb_editor.yaml.")
                }
                row("Custom import URI:") {
                    textField()
                        .bindText(state::importUriOverride)
                        .align(AlignX.FILL)
                        .comment("Optional Dart import URI, e.g. package:my_app/l10n/l10n_ext.dart. Leave empty to auto-detect from l10n.yaml.")
                }
                row {
                    checkBox("Automatically run generation command in background after Extract String to ARB")
                        .bindSelected(state::autoRunGenL10n)
                }
                row("Generation command override:") {
                    textField()
                        .bindText(state::genL10nCommandOverride)
                        .align(AlignX.FILL)
                        .comment("Full CLI command to run (e.g. fvm flutter gen-l10n or make l10n). Overrides arb_editor.yaml. Default: flutter gen-l10n.")
                }
                row {
                    checkBox("Default 'Add stub entry to all locale files' when adding or extracting keys")
                        .bindSelected(state::addStubEntries)
                }
            }

            group("Validation Rules") {
                row {
                    checkBox("Require @metadata entry for every message key")
                        .bindSelected(state::requireMetadataForKeys)
                }
                row {
                    checkBox("Warn on unused placeholders in @metadata")
                        .bindSelected(state::checkUnusedPlaceholders)
                }
                row {
                    checkBox("Validate ARB keys as valid Dart identifiers")
                        .bindSelected(state::checkKeyNaming)
                }
                row {
                    checkBox("Enable cross-file missing key & placeholder checks against template ARB")
                        .bindSelected(state::enableCrossFileValidation)
                }
            }

            group("Suppressed Diagnostic Codes") {
                row {
                    val suppressedText = if (state.suppressedCodes.isEmpty()) {
                        "None"
                    } else {
                        state.suppressedCodes.joinToString(", ")
                    }
                    label("Currently suppressed: $suppressedText")
                }
                row {
                    button("Reset Suppressed Warnings") {
                        state.suppressedCodes.clear()
                    }
                }
            }
        }
    }
}
