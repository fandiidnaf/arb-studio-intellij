package dev.fandiidnaf.arbeditorintellij.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArbTableModelTest {

    @Test
    fun `builds multi-locale rows with missing and issue flags`() {
        val enDoc = ArbDocument(
            locale = "en",
            messages = mapOf(
                "hello" to ArbMessageEntry("hello", "Hello {name}", TextSpan(0, 5), TextSpan(7, 19)),
                "bye" to ArbMessageEntry("bye", "Goodbye", TextSpan(20, 23), TextSpan(25, 32))
            ),
            metadata = mapOf(
                "hello" to ArbMetadataDef(
                    key = "hello",
                    description = "Greeting",
                    placeholders = mapOf("name" to ArbPlaceholderDef("name", "String", span = TextSpan(35, 39))),
                    span = TextSpan(33, 40)
                )
            )
        )
        val idDoc = ArbDocument(
            locale = "id",
            messages = mapOf(
                "hello" to ArbMessageEntry("hello", "Halo", TextSpan(0, 5), TextSpan(7, 11))
            )
        )

        val rows = ArbTableModelBuilder.buildRows(
            listOf(
                ArbLocaleSnapshot("en", "app_en.arb", isTemplate = true, document = enDoc),
                ArbLocaleSnapshot("id", "app_id.arb", isTemplate = false, document = idDoc)
            )
        )

        assertEquals(listOf("hello", "bye"), rows.map { it.key })

        val helloRow = rows[0]
        assertEquals("Greeting", helloRow.description)
        assertFalse(helloRow.isMissingInAnyLocale)
        assertTrue(helloRow.hasIssues) // missing {name} placeholder in id

        val byeRow = rows[1]
        assertTrue(byeRow.isMissingInAnyLocale)
        assertEquals(null, byeRow.valuesByFileId["id"])
    }

    @Test
    fun `filters by query missing and issues`() {
        val rows = listOf(
            ArbTableRow("appTitle", "Title", mapOf("en" to "MyApp", "id" to "Aplikasiku"), false, false),
            ArbTableRow("missingKey", "Desc", mapOf("en" to "One", "id" to null), true, false),
            ArbTableRow("brokenIcu", "Err", mapOf("en" to "{c, plural, one{#}}", "id" to "x"), false, true)
        )

        assertEquals(1, ArbTableModelBuilder.filterRows(rows, ArbTableFilter(query = "aplikasi")).size)
        assertEquals(listOf("missingKey"), ArbTableModelBuilder.filterRows(rows, ArbTableFilter(onlyMissing = true)).map { it.key })
        assertEquals(listOf("brokenIcu"), ArbTableModelBuilder.filterRows(rows, ArbTableFilter(onlyIssues = true)).map { it.key })
    }
}
