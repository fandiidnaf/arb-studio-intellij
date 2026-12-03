package dev.fandiidnaf.arbeditorintellij.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArbValidatorTest {

    @Test
    fun `detects undefined and unused placeholders`() {
        val doc = ArbDocument(
            locale = "en",
            messages = mapOf(
                "greet" to ArbMessageEntry(
                    key = "greet",
                    value = "Hello {firstName}",
                    keySpan = TextSpan(1, 8),
                    valueSpan = TextSpan(11, 28)
                )
            ),
            metadata = mapOf(
                "greet" to ArbMetadataDef(
                    key = "greet",
                    description = "Greeting",
                    placeholders = mapOf(
                        "lastName" to ArbPlaceholderDef("lastName", "String", span = TextSpan(40, 50))
                    ),
                    span = TextSpan(30, 55)
                )
            )
        )

        val result = ArbValidator.validate(doc)
        val codes = result.diagnostics.map { it.code }.toSet()
        assertTrue(ArbDiagnosticCode.UNDEFINED_PLACEHOLDER in codes)
        assertTrue(ArbDiagnosticCode.UNUSED_PLACEHOLDER in codes)
    }

    @Test
    fun `detects orphan metadata and invalid dart key name`() {
        val doc = ArbDocument(
            locale = "en",
            messages = mapOf(
                "class" to ArbMessageEntry("class", "Hi", TextSpan(0, 5), TextSpan(7, 9))
            ),
            metadata = mapOf(
                "orphanKey" to ArbMetadataDef("orphanKey", span = TextSpan(20, 30))
            )
        )

        val result = ArbValidator.validate(doc)
        val codes = result.diagnostics.map { it.code }.toSet()
        assertTrue(ArbDiagnosticCode.INVALID_KEY_NAME in codes)
        assertTrue(ArbDiagnosticCode.ORPHAN_METADATA in codes)
    }

    @Test
    fun `cross-file validator finds missing extra and mismatched placeholders`() {
        val template = ArbDocument(
            locale = "en",
            messages = mapOf(
                "welcome" to ArbMessageEntry("welcome", "Hi {name}", TextSpan(0, 7), TextSpan(10, 19)),
                "bye" to ArbMessageEntry("bye", "Bye", TextSpan(20, 23), TextSpan(25, 28))
            )
        )
        val target = ArbDocument(
            locale = "id",
            messages = mapOf(
                "welcome" to ArbMessageEntry("welcome", "Halo {nama}", TextSpan(0, 7), TextSpan(10, 21)),
                "legacy" to ArbMessageEntry("legacy", "Lama", TextSpan(22, 28), TextSpan(30, 34))
            )
        )

        val diags = ArbCrossFileValidator.validateAgainstTemplate(
            template = template,
            target = target,
            templateFileName = "app_en.arb",
            targetAnchorSpan = TextSpan(0, 1)
        )
        val codes = diags.map { it.code }.toSet()
        assertEquals(
            setOf(
                ArbDiagnosticCode.MISSING_KEY_IN_LOCALE,
                ArbDiagnosticCode.EXTRA_KEY_IN_LOCALE,
                ArbDiagnosticCode.MISMATCHED_PLACEHOLDERS_IN_LOCALE
            ),
            codes
        )
    }

    @Test
    fun `non-template locale does not require local placeholder declarations`() {
        val enTranslationDoc = ArbDocument(
            locale = "en",
            messages = mapOf(
                "errorCodeLabel" to ArbMessageEntry(
                    key = "errorCodeLabel",
                    value = "Error {code}",
                    keySpan = TextSpan(1, 15),
                    valueSpan = TextSpan(18, 30)
                )
            )
        )

        val result = ArbValidator.validate(
            enTranslationDoc,
            ArbValidationOptions(isTemplateFile = false, requireMetadataForKeys = true)
        )
        assertTrue(result.diagnostics.isEmpty())
    }

    @Test
    fun `detects incompatible placeholder format and unsupported optionalParameters`() {
        val doc = ArbDocument(
            locale = "en",
            messages = mapOf(
                "price" to ArbMessageEntry("price", "Total {amount}", TextSpan(1, 6), TextSpan(9, 23))
            ),
            metadata = mapOf(
                "price" to ArbMetadataDef(
                    key = "price",
                    placeholders = mapOf(
                        "amount" to ArbPlaceholderDef(
                            name = "amount",
                            type = "String",
                            format = "currency",
                            span = TextSpan(30, 36),
                            formatSpan = TextSpan(50, 60),
                            optionalParameters = mapOf("decimalDigits" to TextSpan(70, 83))
                        )
                    ),
                    span = TextSpan(25, 90)
                )
            )
        )

        val codes = ArbValidator.validate(doc).diagnostics.map { it.code }.toSet()
        assertTrue(ArbDiagnosticCode.INCOMPATIBLE_PLACEHOLDER_FORMAT in codes)
        assertTrue(ArbDiagnosticCode.UNSUPPORTED_OPTIONAL_PARAMETER in codes)
    }

    @Test
    fun `validateKeyInput checks empty, dart identifier, duplicate, and rename`() {
        val existing = setOf("hello", "welcomeUser")

        assertNotNull(ArbValidator.validateKeyInput("   ", existing, "app_en.arb"))
        assertNotNull(ArbValidator.validateKeyInput("1badKey", existing, "app_en.arb"))
        assertNotNull(ArbValidator.validateKeyInput("class", existing, "app_en.arb"))
        val dup = ArbValidator.validateKeyInput("hello", existing, "app_en.arb")
        assertNotNull(dup)
        assertTrue(dup!!.contains("already exists"))
        assertTrue(dup.contains("app_en.arb"))

        // Rename to same original key is permitted, rename to another existing key is blocked
        assertNull(ArbValidator.validateKeyInput("hello", existing, "app_en.arb", originalKey = "hello"))
        assertNotNull(ArbValidator.validateKeyInput("welcomeUser", existing, "app_en.arb", originalKey = "hello"))

        // Fresh valid key passes
        assertNull(ArbValidator.validateKeyInput("newGreeting", existing, "app_en.arb"))
    }
}
