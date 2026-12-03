package dev.fandiidnaf.arbeditorintellij.platform

import com.intellij.testFramework.fixtures.BasePlatformTestCase
import dev.fandiidnaf.arbeditorintellij.inspection.ArbInspection

class ArbInspectionAndQuickFixTest : BasePlatformTestCase() {

    override fun setUp() {
        super.setUp()
        myFixture.enableInspections(ArbInspection::class.java)
    }

    fun testUndefinedPlaceholderHighlightsAndAppliesQuickFix() {
        myFixture.configureByText(
            "app_en.arb",
            """
            {
              "@@locale": "en",
              "greeting": "Hello {<warning descr="Placeholder '{name}' is not declared in '@greeting.placeholders'">na<caret>me</warning>}"
            }
            """.trimIndent()
        )
        myFixture.checkHighlighting(true, false, false)

        val fix = myFixture.findSingleIntention("Declare placeholder 'name' in '@greeting'")
        myFixture.launchAction(fix)

        val updated = myFixture.file.text
        assertTrue(updated.contains("\"@greeting\""))
        assertTrue(updated.contains("\"placeholders\""))
        assertTrue(updated.contains("\"name\""))
    }

    fun testIcuMissingOtherClauseReportsError() {
        myFixture.configureByText(
            "app_en.arb",
            """
            {
              "@@locale": "en",
              "items": "{count, <error descr="ICU plural for 'count' must include an 'other' clause">plural</error>, =0{None} one{One}}",
              "@items": {
                "placeholders": {
                  "count": { "type": "int" }
                }
              }
            }
            """.trimIndent()
        )
        myFixture.checkHighlighting(true, false, false)
    }

    fun testCrossFileMissingKeysAndQuickFix() {
        myFixture.addFileToProject(
            "l10n.yaml",
            """
            arb-dir: lib/l10n
            template-arb-file: app_en.arb
            """.trimIndent()
        )
        myFixture.addFileToProject(
            "lib/l10n/app_en.arb",
            """
            {
              "@@locale": "en",
              "hello": "Hello",
              "bye": "Goodbye"
            }
            """.trimIndent()
        )
        val idFile = myFixture.addFileToProject(
            "lib/l10n/app_id.arb",
            """
            {
              <warning descr="Missing 1 translation key(s) from 'app_en.arb': bye">"<caret>@@locale"</warning>: "id",
              "hello": "Halo"
            }
            """.trimIndent()
        )

        myFixture.configureFromExistingVirtualFile(idFile.virtualFile)
        myFixture.checkHighlighting(true, false, false)

        val fix = myFixture.findSingleIntention("Add missing keys from 'app_en.arb'")
        myFixture.launchAction(fix)

        val updated = myFixture.file.text
        assertTrue(updated.contains("\"bye\""))
        assertTrue(updated.contains("\"Goodbye\""))
    }

    fun testPrimaryIdTemplateSuppressesPlaceholderWarningInEnAndKeyNavigatesToTemplate() {
        myFixture.addFileToProject(
            "l10n.yaml",
            """
            arb-dir: lib/l10n
            template-arb-file: app_id.arb
            """.trimIndent()
        )
        myFixture.addFileToProject(
            "lib/l10n/app_id.arb",
            """
            {
              "@@locale": "id",
              "errorCodeLabel": "Galat {code}",
              "@errorCodeLabel": {
                "description": "Label kode error",
                "placeholders": {
                  "code": { "type": "String" }
                }
              }
            }
            """.trimIndent()
        )
        val enFile = myFixture.addFileToProject(
            "lib/l10n/app_en.arb",
            """
            {
              "@@locale": "en",
              "error<caret>CodeLabel": "Error {code}"
            }
            """.trimIndent()
        )

        myFixture.configureFromExistingVirtualFile(enFile.virtualFile)
        // Must have zero warnings/errors because @errorCodeLabel is declared in primary template app_id.arb
        myFixture.checkHighlighting(true, false, false)

        val elemAtCaret = myFixture.file.findElementAt(myFixture.caretOffset)!!
        assertTrue(dev.fandiidnaf.arbeditorintellij.schema.ArbJsonSchemaGotoDeclarationSuppressor().shouldSuppressGtd(elemAtCaret))

        val targets = dev.fandiidnaf.arbeditorintellij.lang.ArbKeyGotoDeclarationHandler()
            .getGotoDeclarationTargets(elemAtCaret, myFixture.caretOffset, myFixture.editor)
        assertNotNull(targets)
        assertEquals(1, targets!!.size)
        assertEquals("app_id.arb", targets[0].containingFile.name)
    }

    fun testIncompatibleFormatAndOptionalParameterQuickFixes() {
        myFixture.configureByText(
            "app_en.arb",
            """
            {
              "@@locale": "en",
              "eventDate": "On {d}",
              "@eventDate": {
                "placeholders": {
                  "d": {
                    "type": "int",
                    "format": <warning descr="Format 'yMd' requires type DateTime (current type: 'int')">"yM<caret>d"</warning>,
                    "optionalParameters": {
                      <warning descr="optionalParameters 'decimalDigits' is not supported by format 'yMd' (type 'int')">"decimalDigits"</warning>: 2
                    }
                  }
                }
              }
            }
            """.trimIndent()
        )
        myFixture.checkHighlighting(true, false, false)

        val typeFix = myFixture.findSingleIntention("Change placeholder 'd' type to 'DateTime'")
        myFixture.launchAction(typeFix)
        assertTrue(myFixture.file.text.contains("\"type\": \"DateTime\""))
    }
}
