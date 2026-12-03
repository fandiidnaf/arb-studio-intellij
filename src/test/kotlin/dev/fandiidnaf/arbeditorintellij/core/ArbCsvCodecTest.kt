package dev.fandiidnaf.arbeditorintellij.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ArbCsvCodecTest {

    @Test
    fun `roundtrips quotes commas and multiline translations with UTF8 BOM`() {
        val localeCols = listOf("en" to "app_en.arb", "id" to "app_id.arb")
        val rows = listOf(
            ArbTableRow(
                key = "greeting",
                description = "Main \"hello\", multiline",
                valuesByFileId = mapOf("en" to "Hello, {name}!\nLine 2", "id" to "Halo, {name}!"),
                isMissingInAnyLocale = false,
                hasIssues = false
            )
        )

        val csv = ArbCsvCodec.export(localeCols, rows)
        assertTrue(csv.startsWith(ArbCsvCodec.UTF8_BOM))

        val parsed = ArbCsvCodec.parse(csv)
        assertTrue(parsed.warnings.isEmpty())
        assertEquals(listOf("app_en.arb", "app_id.arb"), parsed.localeFileColumns)
        assertEquals(1, parsed.rows.size)
        assertEquals("greeting", parsed.rows[0].key)
        assertEquals("Main \"hello\", multiline", parsed.rows[0].description)
        assertEquals("Hello, {name}!\nLine 2", parsed.rows[0].translationsByFileName["app_en.arb"])
        assertEquals("Halo, {name}!", parsed.rows[0].translationsByFileName["app_id.arb"])
    }
}
