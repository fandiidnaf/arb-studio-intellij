package dev.fandiidnaf.arbeditorintellij.core

/**
 * Zero-dependency parser for Flutter `l10n.yaml` and `pubspec.yaml` (`flutter_intl:` block).
 */
object L10nConfigParser {

    fun parseL10nYaml(content: String): L10nConfig {
        val values = parseFlatYamlKeys(content)
        val rawDir = (values["arb-dir"] ?: "lib/l10n")
            .trim()
            .replace('\\', '/')
            .removePrefix("./")
            .trimEnd('/')
            .ifEmpty { "lib/l10n" }
        val rawTemplate = (values["template-arb-file"] ?: "app_en.arb")
            .trim()
            .replace('\\', '/')
            .substringAfterLast('/')
            .ifEmpty { "app_en.arb" }
        val rawOutputDir = values["output-dir"]
            ?.trim()
            ?.replace('\\', '/')
            ?.removePrefix("./")
            ?.trimEnd('/')
            ?.ifEmpty { null }
        return L10nConfig(
            arbDir = rawDir,
            templateArbFile = rawTemplate,
            outputClass = values["output-class"] ?: "AppLocalizations",
            outputLocalizationFile = values["output-localization-file"] ?: "app_localizations.dart",
            outputDir = rawOutputDir,
            useEscaping = values["use-escaping"]?.equals("true", ignoreCase = true) == true,
            syntheticPackage = values["synthetic-package"]?.equals("false", ignoreCase = true) != true,
            nullableGetter = values["nullable-getter"]?.equals("false", ignoreCase = true) != true,
            requiredResourceAttributes = values["required-resource-attributes"]?.equals("true", ignoreCase = true) == true,
            isFlutterIntl = false,
            source = ConfigSource.L10N_YAML
        )
    }

    fun parsePubspecName(pubspecContent: String): String? {
        for (rawLine in pubspecContent.lines()) {
            if (rawLine.isNotEmpty() && rawLine.first().isWhitespace()) continue
            val clean = stripInlineComment(rawLine).trim()
            if (clean.startsWith("name:")) {
                return clean.substringAfter(':')
                    .trim()
                    .removeSurrounding("\"")
                    .removeSurrounding("'")
                    .ifEmpty { null }
            }
        }
        return null
    }

    fun parseArbEditorYaml(content: String): ArbEditorConfig {
        val values = parseFlatYamlKeys(content)
        val receivers = mutableListOf<String>()
        var inReceiverList = false
        for (rawLine in content.lines()) {
            val clean = stripInlineComment(rawLine)
            val trimmed = clean.trim()
            if (trimmed.isEmpty()) continue
            if (trimmed.startsWith("receiver_patterns:") || trimmed.startsWith("receiver-patterns:")) {
                inReceiverList = true
                val inlineVal = trimmed.substringAfter(':').trim()
                if (inlineVal.startsWith("[") && inlineVal.endsWith("]")) {
                    inlineVal.removeSurrounding("[", "]")
                        .split(',')
                        .map { it.trim().removeSurrounding("\"").removeSurrounding("'") }
                        .filter { it.isNotEmpty() }
                        .let { receivers.addAll(it) }
                    inReceiverList = false
                }
                continue
            }
            if (inReceiverList) {
                if (trimmed.startsWith("-")) {
                    val item = trimmed.removePrefix("-")
                        .trim()
                        .removeSurrounding("\"")
                        .removeSurrounding("'")
                    if (item.isNotEmpty()) receivers += item
                } else if (!clean.first().isWhitespace() || ':' in trimmed) {
                    inReceiverList = false
                }
            }
        }

        val callTpl = (values["call_template"] ?: values["call-template"])?.ifBlank { null }
        val impUri = (values["import_uri"] ?: values["import-uri"])?.ifBlank { null }
        val genCmd = (values["gen_l10n_command"] ?: values["gen-l10n-command"])?.ifBlank { null }
        val autoRunStr = values["auto_run_gen_l10n"] ?: values["auto-run-gen-l10n"]
        val addStubStr = values["add_stub_entries"] ?: values["add-stub-entries"]
        return ArbEditorConfig(
            callTemplate = callTpl,
            importUri = impUri,
            autoRunGenL10n = autoRunStr?.equals("false", ignoreCase = true) != true,
            genL10nCommand = genCmd,
            addStubEntries = addStubStr?.equals("true", ignoreCase = true) == true,
            receiverPatterns = receivers.distinct()
        )
    }

    fun parseFlutterIntlFromPubspec(pubspecContent: String): L10nConfig? {
        val lines = pubspecContent.lines()
        val blockStart = lines.indexOfFirst { it.trimStart() == "flutter_intl:" && !it.startsWith(" ") }
        if (blockStart == -1) return null

        val blockLines = mutableListOf<String>()
        for (i in (blockStart + 1) until lines.size) {
            val line = lines[i]
            if (line.isBlank() || line.trimStart().startsWith("#")) continue
            if (!line.first().isWhitespace()) break
            blockLines += line
        }

        val values = parseFlatYamlKeys(blockLines.joinToString("\n"))
        if (values["enabled"]?.equals("true", ignoreCase = true) != true) return null

        val arbDir = values["arb_dir"] ?: "lib/l10n"
        val mainLocale = values["main_locale"] ?: "en"
        val className = values["class_name"] ?: "S"

        return L10nConfig(
            arbDir = arbDir,
            templateArbFile = "intl_$mainLocale.arb",
            outputClass = className,
            outputLocalizationFile = "l10n.dart",
            isFlutterIntl = true,
            source = ConfigSource.FLUTTER_INTL_PUBSPEC
        )
    }

    private fun parseFlatYamlKeys(content: String): Map<String, String> {
        val result = linkedMapOf<String, String>()
        for (rawLine in content.lines()) {
            val withoutComment = stripInlineComment(rawLine).trim()
            if (withoutComment.isEmpty() || withoutComment.startsWith("-")) continue
            val colonIdx = withoutComment.indexOf(':')
            if (colonIdx <= 0) continue
            val key = withoutComment.substring(0, colonIdx).trim()
            val value = withoutComment.substring(colonIdx + 1)
                .trim()
                .removeSurrounding("\"")
                .removeSurrounding("'")
            if (value.isNotEmpty()) {
                result[key] = value
            }
        }
        return result
    }

    private fun stripInlineComment(line: String): String {
        var inSingle = false
        var inDouble = false
        for (i in line.indices) {
            when (line[i]) {
                '\'' -> if (!inDouble) inSingle = !inSingle
                '"' -> if (!inSingle) inDouble = !inDouble
                '#' -> if (!inSingle && !inDouble) return line.substring(0, i)
            }
        }
        return line
    }
}
