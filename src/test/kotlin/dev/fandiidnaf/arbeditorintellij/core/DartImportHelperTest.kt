package dev.fandiidnaf.arbeditorintellij.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DartImportHelperTest {

    @Test
    fun `resolves import URI for synthetic package, output-dir, and custom override`() {
        val legacyCfg = L10nConfig(syntheticPackage = true, outputLocalizationFile = "app_localizations.dart")
        assertEquals(
            "package:flutter_gen/gen_l10n/app_localizations.dart",
            DartImportHelper.resolveImportUri(legacyCfg, "my_app", null)
        )

        val modernCfg = L10nConfig(
            arbDir = "lib/l10n",
            outputDir = "lib/l10n/generated",
            syntheticPackage = false,
            outputLocalizationFile = "app_localizations.dart"
        )
        assertEquals(
            "package:my_app/l10n/generated/app_localizations.dart",
            DartImportHelper.resolveImportUri(modernCfg, "my_app", null)
        )

        assertEquals(
            "package:my_app/core/l10n_ext.dart",
            DartImportHelper.resolveImportUri(modernCfg, "my_app", "package:my_app/core/l10n_ext.dart")
        )
    }

    @Test
    fun `computes alphabetical Dart directives insertion index and skips duplicates`() {
        val existing = listOf(
            "dart:async",
            "package:flutter/material.dart",
            "package:alpha/alpha.dart",
            "package:zeta/zeta.dart",
            "../utils.dart"
        )

        val idx = DartImportHelper.computeInsertionIndex(existing, "package:my_app/l10n/app_localizations.dart")
        assertEquals(3, idx) // after package:alpha/alpha.dart, before package:zeta/zeta.dart

        assertNull(DartImportHelper.computeInsertionIndex(existing, "package:alpha/alpha.dart"))
    }
}
