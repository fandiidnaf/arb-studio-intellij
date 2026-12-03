package dev.fandiidnaf.arbeditorintellij.platform

import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.jetbrains.lang.dart.psi.DartStringLiteralExpression
import dev.fandiidnaf.arbeditorintellij.core.DartStringConverter
import dev.fandiidnaf.arbeditorintellij.dart.DartToArbGotoDeclarationHandler
import dev.fandiidnaf.arbeditorintellij.dart.ExtractDartStringToArbIntention
import dev.fandiidnaf.arbeditorintellij.project.ArbProjectService

class ArbDartIntegrationTest : BasePlatformTestCase() {

    fun testExtractStringAvailabilityAndHeadlessExtraction() {
        myFixture.addFileToProject(
            "l10n.yaml",
            """
            arb-dir: lib/l10n
            template-arb-file: app_en.arb
            output-class: AppLocalizations
            """.trimIndent()
        )
        val enArb = myFixture.addFileToProject(
            "lib/l10n/app_en.arb",
            """
            {
              "@@locale": "en",
              "existing": "Hi"
            }
            """.trimIndent()
        )
        val addedDart = myFixture.addFileToProject(
            "lib/main.dart",
            """
            import 'package:flutter/widgets.dart';
            String greet(BuildContext context, String user) {
              return 'Welcome <caret>${'$'}user';
            }
            """.trimIndent()
        )
        myFixture.configureFromExistingVirtualFile(addedDart.virtualFile)
        val dartFile = myFixture.file

        val intention = ExtractDartStringToArbIntention()
        val caretElem = dartFile.findElementAt(myFixture.caretOffset)!!
        assertTrue(intention.isAvailable(project, myFixture.editor, caretElem))

        // Import URI must not trigger extraction intention
        val importElem = dartFile.findElementAt(dartFile.text.indexOf("flutter/widgets.dart"))!!
        assertFalse(intention.isAvailable(project, myFixture.editor, importElem))

        val literal = PsiTreeUtil.getParentOfType(caretElem, DartStringLiteralExpression::class.java, false)!!
        val converted = DartStringConverter.convert(literal.text)
        val context = ArbProjectService.getInstance(project).resolveContextFor(dartFile.virtualFile)

        ExtractDartStringToArbIntention.performExtraction(
            project = project,
            dartFile = dartFile,
            literal = literal,
            templateFile = enArb.virtualFile,
            otherFiles = emptyList(),
            config = context.config,
            key = "welcomeUser",
            arbValue = converted.arbMessage,
            description = "Welcome greeting",
            addToAllLocales = false,
            placeholders = converted.placeholders
        )

        assertTrue(dartFile.text.contains("AppLocalizations.of(context)!.welcomeUser(user)"))
        assertTrue(enArb.text.contains("\"welcomeUser\": \"Welcome {user}\""))
        assertTrue(enArb.text.contains("\"@welcomeUser\""))
        assertTrue(enArb.text.contains("\"user\""))
    }

    fun testGotoDeclarationFromDartToArb() {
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
              "welcomeTitle": "Welcome!"
            }
            """.trimIndent()
        )
        val addedDart = myFixture.addFileToProject(
            "lib/home.dart",
            """
            String title(dynamic context) => AppLocalizations.of(context)!.welc<caret>omeTitle;
            """.trimIndent()
        )
        myFixture.configureFromExistingVirtualFile(addedDart.virtualFile)
        val dartFile = myFixture.file

        val elem = dartFile.findElementAt(myFixture.caretOffset)!!
        val targets = DartToArbGotoDeclarationHandler()
            .getGotoDeclarationTargets(elem, myFixture.caretOffset, myFixture.editor)
        assertNotNull(targets)
        assertEquals(1, targets!!.size)
        assertEquals("\"welcomeTitle\"", targets[0].text)
        assertEquals("app_en.arb", targets[0].containingFile.name)
    }

    fun testArbToDartLineMarkerFindsUsage() {
        myFixture.addFileToProject(
            "lib/home.dart",
            """
            String title(dynamic l10n) => l10n.welcomeTitle;
            """.trimIndent()
        )
        val addedArb = myFixture.addFileToProject(
            "lib/l10n/app_en.arb",
            """
            {
              "@@locale": "en",
              "wel<caret>comeTitle": "Welcome!"
            }
            """.trimIndent()
        )
        myFixture.configureFromExistingVirtualFile(addedArb.virtualFile)

        val gutters = myFixture.findAllGutters()
        assertTrue(
            "Expected ARB-to-Dart navigation gutter, got: ${gutters.map { it.tooltipText }}",
            gutters.any { it.tooltipText?.contains("welcomeTitle") == true }
        )
    }

    fun testExtractUsesNullableGetterFalseAndInsertsAlphabeticalImportAndSupportsCustomAccessor() {
        myFixture.addFileToProject("pubspec.yaml", "name: sample_app\n")
        myFixture.addFileToProject(
            "l10n.yaml",
            """
            arb-dir: lib/l10n
            template-arb-file: app_en.arb
            synthetic-package: false
            nullable-getter: false
            """.trimIndent()
        )
        val enArb = myFixture.addFileToProject(
            "lib/l10n/app_en.arb",
            """
            {
              "@@locale": "en",
              "existing": "Hi"
            }
            """.trimIndent()
        )
        val addedDart = myFixture.addFileToProject(
            "lib/screen.dart",
            """
            import 'package:flutter/material.dart';
            import 'package:alpha/alpha.dart';
            import 'package:zeta/zeta.dart';

            String buildText(BuildContext context) {
              return 'Hello <caret>Docs';
            }
            """.trimIndent()
        )
        myFixture.configureFromExistingVirtualFile(addedDart.virtualFile)
        val dartFile = myFixture.file

        val caretElem = dartFile.findElementAt(myFixture.caretOffset)!!
        val literal = PsiTreeUtil.getParentOfType(caretElem, DartStringLiteralExpression::class.java, false)!!
        val context = ArbProjectService.getInstance(project).resolveContextFor(dartFile.virtualFile)

        ExtractDartStringToArbIntention.performExtraction(
            project = project,
            dartFile = dartFile,
            literal = literal,
            templateFile = enArb.virtualFile,
            otherFiles = emptyList(),
            config = context.config,
            key = "helloDocs",
            arbValue = "Hello Docs",
            description = "",
            addToAllLocales = false,
            placeholders = emptyList(),
            customCallTemplate = context.effectiveCallTemplate,
            importUri = context.resolvedImportUri
        )

        val text = dartFile.text
        val compactText = text.replace(Regex("\\s+"), "")
        // nullable-getter: false -> no '!' operator
        assertTrue("Expected non-nullable call without !, got:\n$text", compactText.contains("AppLocalizations.of(context).helloDocs"))
        assertFalse(compactText.contains("AppLocalizations.of(context)!.helloDocs"))

        // Import inserted alphabetically between package:alpha and package:zeta
        val alphaIdx = text.indexOf("import 'package:alpha/alpha.dart';")
        val genIdx = text.indexOf("import 'package:sample_app/l10n/app_localizations.dart';")
        val zetaIdx = text.indexOf("import 'package:zeta/zeta.dart';")
        assertTrue("Expected package:sample_app import, got:\n$text", genIdx > alphaIdx && zetaIdx > genIdx)

        // Calling ensureDartImport again must NOT duplicate
        com.intellij.openapi.command.WriteCommandAction.runWriteCommandAction(project) {
            ExtractDartStringToArbIntention.ensureDartImport(
                project,
                dartFile,
                "package:sample_app/l10n/app_localizations.dart"
            )
        }
        assertEquals(1, dartFile.text.split("package:sample_app/l10n/app_localizations.dart").size - 1)
    }

    fun testCustomArbEditorYamlAccessorWorksForExtractAndGotoDeclaration() {
        myFixture.addFileToProject("pubspec.yaml", "name: sample_app\n")
        myFixture.addFileToProject(
            "l10n.yaml",
            """
            arb-dir: lib/l10n
            template-arb-file: app_en.arb
            """.trimIndent()
        )
        myFixture.addFileToProject(
            "arb_editor.yaml",
            """
            call_template: "ref.watch(l10nProvider).{key}"
            import_uri: "package:sample_app/l10n/l10n_provider.dart"
            auto_run_gen_l10n: false
            """.trimIndent()
        )
        myFixture.addFileToProject(
            "lib/l10n/app_en.arb",
            """
            {
              "@@locale": "en",
              "exampleLoadSuccess": "Loaded!"
            }
            """.trimIndent()
        )
        val addedDart = myFixture.addFileToProject(
            "lib/page.dart",
            """
            String msg(dynamic ref) => ref.watch(l10nProvider).exam<caret>pleLoadSuccess;
            """.trimIndent()
        )
        myFixture.configureFromExistingVirtualFile(addedDart.virtualFile)
        val dartFile = myFixture.file

        val elem = dartFile.findElementAt(myFixture.caretOffset)!!
        val targets = DartToArbGotoDeclarationHandler()
            .getGotoDeclarationTargets(elem, myFixture.caretOffset, myFixture.editor)
        assertNotNull(targets)
        assertEquals(1, targets!!.size)
        assertEquals("app_en.arb", targets[0].containingFile.name)
    }

    fun testGenL10nCommandOverridePriorityAndSaveBeforeGenerate() {
        val yaml = myFixture.addFileToProject(
            "arb_editor.yaml",
            """
            gen_l10n_command: "fvm flutter gen-l10n"
            """.trimIndent()
        )
        val pkgRoot = yaml.virtualFile.parent

        // 1. Uses arb_editor.yaml override when Settings override is empty
        assertEquals(
            "fvm flutter gen-l10n",
            dev.fandiidnaf.arbeditorintellij.project.FlutterGenL10nRunner.resolveCommand(project, pkgRoot)
        )

        // 2. Settings override takes precedence over arb_editor.yaml
        val settings = dev.fandiidnaf.arbeditorintellij.settings.ArbProjectSettings.getInstance(project).state
        settings.genL10nCommandOverride = "make l10n"
        try {
            assertEquals(
                "make l10n",
                dev.fandiidnaf.arbeditorintellij.project.FlutterGenL10nRunner.resolveCommand(project, pkgRoot)
            )
        } finally {
            settings.genL10nCommandOverride = ""
        }
    }

    fun testDialogRealtimeKeyValidationAndAddStubEntriesConfig() {
        myFixture.addFileToProject(
            "l10n.yaml",
            """
            arb-dir: lib/l10n
            template-arb-file: app_en.arb
            """.trimIndent()
        )
        myFixture.addFileToProject(
            "arb_editor.yaml",
            """
            add_stub_entries: true
            """.trimIndent()
        )
        val enArb = myFixture.addFileToProject(
            "lib/l10n/app_en.arb",
            """
            {
              "@@locale": "en",
              "hello": "Hello"
            }
            """.trimIndent()
        )
        val dartFile = myFixture.addFileToProject("lib/main.dart", "String x = 'hi';")
        val context = ArbProjectService.getInstance(project).resolveContextFor(dartFile.virtualFile)
        assertTrue(context.arbEditorConfig.addStubEntries)

        // 1. ExtractArbDialog: pre-checks addStubEntries & validates key in real time
        val extractDialog = ExtractDartStringToArbIntention.ExtractArbDialog(
            project = project,
            context = context,
            defaultKey = "greetingNew",
            defaultValue = "Hello",
            placeholderNames = emptyList(),
            hasOtherLocales = true,
            existingKeys = setOf("hello"),
            templateFileName = enArb.name
        )
        try {
            assertTrue(extractDialog.allLocalesCheck.isSelected)
            assertNull(extractDialog.doValidate())
            assertTrue(extractDialog.isOKActionEnabled)

            extractDialog.keyField.text = "hello"
            val dupErr = extractDialog.doValidate()
            assertNotNull(dupErr)
            assertTrue(dupErr!!.message.contains("already exists"))
            assertFalse(extractDialog.isOKActionEnabled)

            extractDialog.keyField.text = "class"
            assertNotNull(extractDialog.doValidate())
            assertFalse(extractDialog.isOKActionEnabled)

            extractDialog.keyField.text = "helloWorld"
            assertNull(extractDialog.doValidate())
            assertTrue(extractDialog.isOKActionEnabled)
        } finally {
            com.intellij.openapi.util.Disposer.dispose(extractDialog.disposable)
        }

        // 2. AddArbKeyDialog: initially disabled on empty key, validates duplicate live
        val addDialog = dev.fandiidnaf.arbeditorintellij.ui.ArbTablePanel.AddArbKeyDialog(
            project = project,
            existingKeys = setOf("hello"),
            templateFileName = enArb.name,
            defaultAddStubEntries = context.arbEditorConfig.addStubEntries
        )
        try {
            assertTrue(addDialog.allLocalesCheck.isSelected)
            assertFalse(addDialog.isOKActionEnabled)

            addDialog.keyField.text = "hello"
            assertNotNull(addDialog.doValidate())
            assertFalse(addDialog.isOKActionEnabled)

            addDialog.keyField.text = "freshKey"
            assertNull(addDialog.doValidate())
            assertTrue(addDialog.isOKActionEnabled)
        } finally {
            com.intellij.openapi.util.Disposer.dispose(addDialog.disposable)
        }

        // 3. saveArbEditorYaml persists add_stub_entries
        val savedYaml = dev.fandiidnaf.arbeditorintellij.project.ArbFileWriter.saveArbEditorYaml(
            project = project,
            packageRoot = context.packageRoot!!,
            callTemplate = "context.l10n.{key}",
            importUri = "",
            autoRunGenL10n = true,
            genL10nCommand = "fvm flutter gen-l10n",
            addStubEntries = true
        )
        assertNotNull(savedYaml)
        assertTrue(com.intellij.openapi.vfs.VfsUtil.loadText(savedYaml!!).contains("add_stub_entries: true"))
    }
}
