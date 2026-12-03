package dev.fandiidnaf.arbeditorintellij.platform

import com.intellij.openapi.fileEditor.TextEditorWithPreview
import com.intellij.openapi.util.Disposer
import com.intellij.testFramework.PlatformTestUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import dev.fandiidnaf.arbeditorintellij.core.ArbCsvImportRow
import dev.fandiidnaf.arbeditorintellij.core.L10nConfigParser
import dev.fandiidnaf.arbeditorintellij.project.ArbFileWriter
import dev.fandiidnaf.arbeditorintellij.project.EditablePlaceholder
import dev.fandiidnaf.arbeditorintellij.ui.ArbSplitEditor
import dev.fandiidnaf.arbeditorintellij.ui.ArbTableFileEditorProvider

class ArbTableEditorPlatformTest : BasePlatformTestCase() {

    fun testSplitEditorProviderAcceptsArbAndCreatesTextEditorWithPreview() {
        val arbFile = myFixture.addFileToProject(
            "lib/l10n/app_en.arb",
            """
            {
              "@@locale": "en",
              "hello": "Hello"
            }
            """.trimIndent()
        )
        val jsonFile = myFixture.addFileToProject("package.json", "{}")

        val provider = ArbTableFileEditorProvider()
        assertTrue(provider.accept(project, arbFile.virtualFile))
        assertFalse(provider.accept(project, jsonFile.virtualFile))

        val editor = provider.createEditor(project, arbFile.virtualFile)
        PlatformTestUtil.dispatchAllInvocationEventsInIdeEventQueue()
        assertTrue(editor is ArbSplitEditor)
        Disposer.dispose(editor)
        PlatformTestUtil.dispatchAllInvocationEventsInIdeEventQueue()
    }

    fun testArbFileWriterUpsertsAndSyncs() {
        myFixture.addFileToProject(
            "l10n.yaml",
            """
            arb-dir: lib/l10n
            template-arb-file: app_en.arb
            """.trimIndent()
        )
        val enFile = myFixture.addFileToProject(
            "lib/l10n/app_en.arb",
            """
            {
              "@@locale": "en",
              "hello": "Hello"
            }
            """.trimIndent()
        )
        val idFile = myFixture.addFileToProject(
            "lib/l10n/app_id.arb",
            """
            {
              "@@locale": "id"
            }
            """.trimIndent()
        )

        ArbFileWriter.upsertMessage(project, enFile.virtualFile, "hello", "Hello World")
        ArbFileWriter.upsertDescription(project, enFile.virtualFile, "hello", "Main greeting")
        ArbFileWriter.addNewKey(
            project = project,
            templateFile = enFile.virtualFile,
            otherFiles = listOf(idFile.virtualFile),
            key = "bye",
            value = "Goodbye",
            description = "Farewell",
            addToAllLocales = false
        )
        val syncedCount = ArbFileWriter.syncMissingKeysFromTemplate(
            project,
            enFile.virtualFile,
            listOf(enFile.virtualFile, idFile.virtualFile)
        )

        assertEquals(2, syncedCount)
        assertTrue(enFile.text.contains("\"Hello World\""))
        assertTrue(enFile.text.contains("\"Main greeting\""))
        assertTrue(enFile.text.contains("\"bye\""))
        assertTrue(idFile.text.contains("\"bye\""))
        assertTrue(idFile.text.contains("\"Hello World\""))
    }

    fun testPhase5LocaleCreationRenameDeletePlaceholdersL10nAndCsvImport() {
        val yamlFile = myFixture.addFileToProject(
            "l10n.yaml",
            """
            arb-dir: lib/l10n
            template-arb-file: app_id.arb
            """.trimIndent()
        )
        val idFile = myFixture.addFileToProject(
            "lib/l10n/app_id.arb",
            """
            {
              "@@locale": "id",
              "greet": "Halo {name}"
            }
            """.trimIndent()
        )
        val enFile = myFixture.addFileToProject(
            "lib/l10n/app_en.arb",
            """
            {
              "@@locale": "en",
              "greet": "Hello {name}"
            }
            """.trimIndent()
        )

        // 1. Placeholders metadata update
        ArbFileWriter.upsertPlaceholdersMetadata(
            project = project,
            templateFile = idFile.virtualFile,
            key = "greet",
            description = "User greeting",
            placeholders = listOf(EditablePlaceholder("name", "String", example = "Budi"))
        )
        assertTrue(idFile.text.contains("\"@greet\""))
        assertTrue(idFile.text.contains("\"Budi\""))

        // 2. Rename & delete across all locales
        val allFiles = listOf(idFile.virtualFile, enFile.virtualFile)
        assertTrue(ArbFileWriter.renameKeyAcrossFiles(project, allFiles, "greet", "welcomeUser"))
        assertTrue(idFile.text.contains("\"welcomeUser\""))
        assertTrue(idFile.text.contains("\"@welcomeUser\""))
        assertTrue(enFile.text.contains("\"welcomeUser\""))

        // 3. Create new locale file
        val jaVf = ArbFileWriter.createLocaleFile(
            project = project,
            arbDir = idFile.virtualFile.parent,
            fileName = "app_ja.arb",
            localeCode = "ja",
            templateFile = idFile.virtualFile,
            copyKeysFromTemplate = true
        )
        assertNotNull(jaVf)
        val jaText = com.intellij.openapi.vfs.VfsUtil.loadText(jaVf!!)
        assertTrue(jaText.contains("\"@@locale\": \"ja\""))
        assertTrue(jaText.contains("\"welcomeUser\""))

        // 4. CSV import
        val updatedCells = ArbFileWriter.applyCsvImport(
            project = project,
            localeFilesByName = mapOf("app_id.arb" to idFile.virtualFile, "app_en.arb" to enFile.virtualFile),
            templateFile = idFile.virtualFile,
            rows = listOf(
                ArbCsvImportRow(
                    key = "welcomeUser",
                    description = "Updated greeting",
                    translationsByFileName = mapOf("app_en.arb" to "Hi {name}")
                )
            )
        )
        assertEquals(1, updatedCells)
        assertTrue(enFile.text.contains("\"Hi {name}\""))
        assertTrue(idFile.text.contains("\"Updated greeting\""))

        // 5. Delete key across locales
        ArbFileWriter.deleteKeyAcrossFiles(project, listOf(idFile.virtualFile, enFile.virtualFile, jaVf), "welcomeUser")
        assertFalse(idFile.text.contains("\"welcomeUser\""))
        assertFalse(enFile.text.contains("\"welcomeUser\""))

        // 6. Save l10n.yaml
        ArbFileWriter.saveL10nYaml(
            project = project,
            packageRoot = yamlFile.virtualFile.parent,
            arbDir = "lib/l10n",
            templateArbFile = "app_en.arb",
            outputClass = "AppLoc",
            useEscaping = true
        )
        val parsedYaml = L10nConfigParser.parseL10nYaml(com.intellij.openapi.vfs.VfsUtil.loadText(yamlFile.virtualFile))
        assertEquals("app_en.arb", parsedYaml.templateArbFile)
        assertEquals("AppLoc", parsedYaml.outputClass)
        assertTrue(parsedYaml.useEscaping)
    }
}
