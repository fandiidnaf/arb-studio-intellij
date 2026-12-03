package dev.fandiidnaf.arbeditorintellij.yaml

import com.intellij.codeInsight.completion.CompletionContributor
import com.intellij.codeInsight.completion.CompletionParameters
import com.intellij.codeInsight.completion.CompletionProvider
import com.intellij.codeInsight.completion.CompletionResultSet
import com.intellij.codeInsight.completion.CompletionType
import com.intellij.codeInsight.lookup.LookupElementBuilder
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.patterns.PlatformPatterns
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.util.ProcessingContext
import dev.fandiidnaf.arbeditorintellij.core.L10nConfigParser
import dev.fandiidnaf.arbeditorintellij.core.L10nYamlCatalog
import dev.fandiidnaf.arbeditorintellij.core.YamlValueKind
import dev.fandiidnaf.arbeditorintellij.lang.ArbFileType
import dev.fandiidnaf.arbeditorintellij.lang.ArbIcons
import org.jetbrains.yaml.psi.YAMLFile
import org.jetbrains.yaml.psi.YAMLKeyValue
import org.jetbrains.yaml.psi.YAMLMapping

/**
 * Provides autocomplete for `l10n.yaml` (all official `flutter gen-l10n` options and values)
 * and `arb_editor.yaml` (custom Dart call templates and import overrides).
 */
class L10nYamlCompletionContributor : CompletionContributor() {

    init {
        extend(
            CompletionType.BASIC,
            PlatformPatterns.psiElement().inside(YAMLFile::class.java),
            object : CompletionProvider<CompletionParameters>() {
                override fun addCompletions(
                    parameters: CompletionParameters,
                    context: ProcessingContext,
                    result: CompletionResultSet
                ) {
                    val originalVf = parameters.originalFile.virtualFile ?: return
                    val fileName = originalVf.name
                    if (fileName != "l10n.yaml" && fileName != "arb_editor.yaml") return

                    val yamlFile = parameters.position.containingFile as? YAMLFile ?: return
                    val kv = PsiTreeUtil.getParentOfType(parameters.position, YAMLKeyValue::class.java, false)

                    if (kv != null && isInsideValuePosition(kv, parameters.offset)) {
                        suggestValuesForKey(fileName, kv.keyText, originalVf, yamlFile, result)
                    } else {
                        suggestKeysForFile(fileName, yamlFile, result)
                    }
                }
            }
        )
    }

    private fun isInsideValuePosition(kv: YAMLKeyValue, offset: Int): Boolean {
        val colonIdx = kv.text.indexOf(':')
        if (colonIdx == -1) return false
        return offset >= kv.textRange.startOffset + colonIdx + 1
    }

    private fun suggestKeysForFile(fileName: String, yamlFile: YAMLFile, result: CompletionResultSet) {
        val topMapping = yamlFile.documents.firstOrNull()?.topLevelValue as? YAMLMapping
        val existingKeys = topMapping?.keyValues?.map { it.keyText }?.toSet().orEmpty()

        val options = if (fileName == "l10n.yaml") {
            L10nYamlCatalog.L10N_YAML_OPTIONS
        } else {
            L10nYamlCatalog.ARB_EDITOR_YAML_OPTIONS
        }

        for (spec in options) {
            if (spec.key in existingKeys) continue
            result.addElement(
                LookupElementBuilder.create(YamlOptionDocTopic(fileName, spec.key), spec.key)
                    .withIcon(ArbIcons.FILE)
                    .withTypeText("default: ${spec.defaultValue}", true)
                    .withInsertHandler { ctx, _ ->
                        val doc = ctx.document
                        val tail = ctx.tailOffset
                        val after = if (tail < doc.textLength) doc.charsSequence[tail] else null
                        if (after != ':') {
                            doc.insertString(tail, ": ")
                            ctx.editor.caretModel.moveToOffset(tail + 2)
                        }
                    }
            )
        }
    }

    private fun suggestValuesForKey(
        fileName: String,
        key: String,
        originalVf: VirtualFile,
        yamlFile: YAMLFile,
        result: CompletionResultSet
    ) {
        if (fileName == "arb_editor.yaml") {
            when (key) {
                "call_template" -> {
                    val presets = listOf(
                        "\"context.l10n.{key}\"",
                        "\"context.tr.{key}\"",
                        "\"AppLocalizations.of(context).{key}\"",
                        "\"AppLocalizations.of(context)!.{key}\"",
                        "\"ref.watch(l10nProvider).{key}\"",
                        "\"S.of(context).{key}\""
                    )
                    presets.forEach { preset ->
                        result.addElement(
                            LookupElementBuilder.create(YamlOptionDocTopic(fileName, key), preset)
                                .withTypeText("Call pattern preset", true)
                                .withIcon(ArbIcons.FILE)
                        )
                    }
                }
                "gen_l10n_command" -> {
                    val cmdPresets = listOf(
                        "\"flutter gen-l10n\"",
                        "\"fvm flutter gen-l10n\"",
                        "\"dart run intl_utils:generate\"",
                        "\"make l10n\""
                    )
                    cmdPresets.forEach { preset ->
                        result.addElement(
                            LookupElementBuilder.create(YamlOptionDocTopic(fileName, key), preset)
                                .withTypeText("CLI command preset", true)
                                .withIcon(ArbIcons.FILE)
                        )
                    }
                }
                "auto_run_gen_l10n", "add_stub_entries" -> addBooleans(fileName, key, result)
            }
            return
        }

        val spec = L10nYamlCatalog.findL10nOption(key) ?: return
        when (spec.valueKind) {
            YamlValueKind.BOOLEAN -> addBooleans(fileName, key, result)
            YamlValueKind.ARB_FILE -> {
                val cfg = L10nConfigParser.parseL10nYaml(yamlFile.text)
                val packageRoot = originalVf.parent
                val arbDir = packageRoot?.findFileByRelativePath(cfg.arbDir)
                val arbNames = arbDir?.children
                    ?.filter { !it.isDirectory && ArbFileType.isArbFile(it) }
                    ?.map { it.name }
                    ?.sorted()
                    .orEmpty()
                for (name in arbNames) {
                    result.addElement(
                        LookupElementBuilder.create(YamlOptionDocTopic(fileName, key), name)
                            .withIcon(ArbIcons.FILE)
                            .withTypeText("ARB file in ${cfg.arbDir}", true)
                    )
                }
            }
            else -> {
                when (key) {
                    "arb-dir" -> result.addElement(LookupElementBuilder.create("lib/l10n").withTypeText("Default", true))
                    "output-dir" -> result.addElement(LookupElementBuilder.create("lib/l10n/generated").withTypeText("Generated folder", true))
                    "output-class" -> result.addElement(LookupElementBuilder.create("AppLocalizations").withTypeText("Default", true))
                    "output-localization-file" -> result.addElement(LookupElementBuilder.create("app_localizations.dart").withTypeText("Default", true))
                }
            }
        }
    }

    private fun addBooleans(fileName: String, key: String, result: CompletionResultSet) {
        result.addElement(LookupElementBuilder.create(YamlOptionDocTopic(fileName, key), "true").withTypeText("Boolean", true))
        result.addElement(LookupElementBuilder.create(YamlOptionDocTopic(fileName, key), "false").withTypeText("Boolean", true))
    }
}
