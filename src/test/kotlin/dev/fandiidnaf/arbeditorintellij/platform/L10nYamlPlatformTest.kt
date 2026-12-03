package dev.fandiidnaf.arbeditorintellij.platform

import com.intellij.testFramework.fixtures.BasePlatformTestCase
import dev.fandiidnaf.arbeditorintellij.yaml.L10nYamlDocumentationProvider
import dev.fandiidnaf.arbeditorintellij.yaml.L10nYamlInspection

class L10nYamlPlatformTest : BasePlatformTestCase() {

    fun testL10nYamlCompletionAndDocsPopup() {
        myFixture.configureByText(
            "l10n.yaml",
            """
            arb-dir: lib/l10n
            use-<caret>
            """.trimIndent()
        )

        val items = myFixture.completeBasic()
        val lookupStrings = items?.map { it.lookupString }.orEmpty()
        assertTrue("Expected use-escaping completion, got: $lookupStrings", "use-escaping" in lookupStrings)
        assertTrue("Expected use-deferred-loading completion, got: $lookupStrings", "use-deferred-loading" in lookupStrings)
        assertFalse("Should not re-suggest existing arb-dir key", "arb-dir" in lookupStrings)

        val item = items!!.first { it.lookupString == "use-escaping" }
        val docProvider = L10nYamlDocumentationProvider()
        val docElem = docProvider.getDocumentationElementForLookupItem(
            psiManager,
            item.`object`,
            myFixture.file.findElementAt((myFixture.caretOffset - 1).coerceAtLeast(0))
        )
        val html = docProvider.generateDoc(docElem, null)
        assertNotNull(html)
        assertTrue(html!!.contains("use-escaping"))
        assertTrue(html.contains("escaping"))
    }

    fun testArbEditorYamlCompletionAndL10nYamlUnknownKeyInspection() {
        myFixture.enableInspections(L10nYamlInspection::class.java)
        myFixture.addFileToProject("lib/l10n/app_en.arb", "{\"@@locale\": \"en\"}")
        val l10nFile = myFixture.addFileToProject(
            "l10n.yaml",
            """
            arb-dir: lib/l10n
            template-arb-file: app_en.arb
            <warning descr="Unknown l10n.yaml option 'custom_plugin_key'. flutter gen-l10n rejects unknown keys (put custom ARB Studio settings in arb_editor.yaml).">custom_plugin_key</warning>: foo
            """.trimIndent()
        )
        myFixture.configureFromExistingVirtualFile(l10nFile.virtualFile)
        myFixture.checkHighlighting(true, false, false)

        myFixture.configureByText(
            "arb_editor.yaml",
            """
            call_<caret>
            """.trimIndent()
        )
        // Single match auto-inserts `call_template: `
        myFixture.completeBasic()
        assertTrue("Expected call_template: auto-insertion, got: ${myFixture.file.text}", myFixture.file.text.contains("call_template: "))

        myFixture.configureByText(
            "arb_editor.yaml",
            """
            gen_l10n_<caret>
            """.trimIndent()
        )
        myFixture.completeBasic()
        assertTrue("Expected gen_l10n_command: auto-insertion, got: ${myFixture.file.text}", myFixture.file.text.contains("gen_l10n_command: "))

        myFixture.configureByText(
            "arb_editor.yaml",
            """
            add_stub_<caret>
            """.trimIndent()
        )
        myFixture.completeBasic()
        assertTrue("Expected add_stub_entries: auto-insertion, got: ${myFixture.file.text}", myFixture.file.text.contains("add_stub_entries: "))
    }
}
