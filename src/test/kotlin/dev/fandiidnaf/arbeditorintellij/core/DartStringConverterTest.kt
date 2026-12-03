package dev.fandiidnaf.arbeditorintellij.core

import org.junit.Assert.assertEquals
import org.junit.Test

class DartStringConverterTest {

    @Test
    fun `converts simple and braced interpolations to ICU placeholders`() {
        val result = DartStringConverter.convert("\"Hello \$name, you have \${cart.itemsCount} items\"")
        assertEquals("Hello {name}, you have {cartItemsCount} items", result.arbMessage)
        assertEquals(
            listOf(
                ExtractedDartPlaceholder("name", "name"),
                ExtractedDartPlaceholder("cartItemsCount", "cart.itemsCount")
            ),
            result.placeholders
        )
    }

    @Test
    fun `preserves escaped dollar and raw strings`() {
        val escaped = DartStringConverter.convert("'Price: \\\$10 for \$user'")
        assertEquals("Price: \$10 for {user}", escaped.arbMessage)
        assertEquals(listOf(ExtractedDartPlaceholder("user", "user")), escaped.placeholders)

        val raw = DartStringConverter.convert("r'Price: \$10'")
        assertEquals("Price: \$10", raw.arbMessage)
        assertEquals(emptyList<ExtractedDartPlaceholder>(), raw.placeholders)
    }

    @Test
    fun `suggests unique camelCase key and builds Dart call`() {
        val key = DartStringConverter.suggestKey("Welcome back, {name}!", setOf("welcomeBack"))
        assertEquals("welcomeBack2", key)

        val genL10n = L10nConfig(outputClass = "AppLocalizations", isFlutterIntl = false)
        assertEquals(
            "AppLocalizations.of(context)!.welcomeBack2(name)",
            DartStringConverter.buildDartCall(genL10n, key, listOf(ExtractedDartPlaceholder("name", "name")))
        )

        val intl = L10nConfig(outputClass = "S", isFlutterIntl = true)
        assertEquals(
            "S.of(context).welcomeBack2",
            DartStringConverter.buildDartCall(intl, key, emptyList())
        )
    }

    @Test
    fun `respects nullable-getter false and flexible custom call templates`() {
        val nonNullableCfg = L10nConfig(outputClass = "AppLocalizations", nullableGetter = false)
        assertEquals(
            "AppLocalizations.of(context).helloWorld",
            DartStringConverter.buildDartCall(nonNullableCfg, "helloWorld", emptyList())
        )

        val args = listOf(ExtractedDartPlaceholder("name", "user.name"))
        assertEquals(
            "context.l10n.helloUser(user.name)",
            DartStringConverter.buildDartCall(
                nonNullableCfg,
                "helloUser",
                args,
                customCallTemplate = "context.l10n.{key}"
            )
        )
        assertEquals(
            "ref.watch(l10nProvider).helloWorld",
            DartStringConverter.buildDartCall(
                nonNullableCfg,
                "helloWorld",
                emptyList(),
                customCallTemplate = "ref.watch(l10nProvider).{key}"
            )
        )
        assertEquals("ref.watch(l10nProvider)", DartStringConverter.extractReceiverPrefix("ref.watch(l10nProvider).{key}"))
    }
}
