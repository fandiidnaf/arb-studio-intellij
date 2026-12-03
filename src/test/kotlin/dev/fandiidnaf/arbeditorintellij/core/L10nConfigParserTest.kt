package dev.fandiidnaf.arbeditorintellij.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class L10nConfigParserTest {

    @Test
    fun `parses l10n yaml with comments and quotes`() {
        val yaml = """
            arb-dir: "./lib/localization/" # folder
            template-arb-file: lib/localization/intl_id.arb
            output-localization-file: 'app_localizations.dart'
            output-class: MyAppLocalizations
            use-escaping: true
            synthetic-package: false
            nullable-getter: false
            required-resource-attributes: true
        """.trimIndent()

        val cfg = L10nConfigParser.parseL10nYaml(yaml)
        assertEquals("lib/localization", cfg.arbDir)
        assertEquals("intl_id.arb", cfg.templateArbFile)
        assertEquals("app_localizations.dart", cfg.outputLocalizationFile)
        assertEquals("MyAppLocalizations", cfg.outputClass)
        assertEquals(true, cfg.useEscaping)
        assertEquals(false, cfg.syntheticPackage)
        assertEquals(false, cfg.nullableGetter)
        assertEquals(true, cfg.requiredResourceAttributes)
        assertEquals(ConfigSource.L10N_YAML, cfg.source)
    }

    @Test
    fun `parses flutter_intl from pubspec`() {
        val pubspec = """
            name: sample_app
            dependencies:
              flutter:
                sdk: flutter
            flutter_intl:
              enabled: true
              class_name: S
              main_locale: id
              arb_dir: lib/i18n
        """.trimIndent()

        val cfg = L10nConfigParser.parseFlutterIntlFromPubspec(pubspec)
        assertNotNull(cfg)
        assertEquals("lib/i18n", cfg!!.arbDir)
        assertEquals("intl_id.arb", cfg.templateArbFile)
        assertEquals("S", cfg.outputClass)
        assertEquals(true, cfg.isFlutterIntl)
    }

    @Test
    fun `returns null when flutter_intl is disabled`() {
        val pubspec = """
            name: sample_app
            flutter_intl:
              enabled: false
        """.trimIndent()
        assertNull(L10nConfigParser.parseFlutterIntlFromPubspec(pubspec))
        assertEquals("sample_app", L10nConfigParser.parsePubspecName(pubspec))
    }

    @Test
    fun `parses arb_editor yaml overrides and receiver patterns`() {
        val yaml = """
            call_template: "context.l10n.{key}"
            import_uri: "package:sample_app/l10n/l10n_ext.dart"
            gen_l10n_command: "fvm flutter gen-l10n"
            auto_run_gen_l10n: false
            add_stub_entries: true
            receiver_patterns:
              - context.l10n
              - ref.watch(l10nProvider)
        """.trimIndent()

        val cfg = L10nConfigParser.parseArbEditorYaml(yaml)
        assertEquals("context.l10n.{key}", cfg.callTemplate)
        assertEquals("package:sample_app/l10n/l10n_ext.dart", cfg.importUri)
        assertEquals("fvm flutter gen-l10n", cfg.genL10nCommand)
        assertEquals(false, cfg.autoRunGenL10n)
        assertEquals(true, cfg.addStubEntries)
        assertEquals(listOf("context.l10n", "ref.watch(l10nProvider)"), cfg.receiverPatterns)

        val defaultCfg = L10nConfigParser.parseArbEditorYaml("call_template: \"context.l10n.{key}\"")
        assertEquals(false, defaultCfg.addStubEntries)
    }
}
