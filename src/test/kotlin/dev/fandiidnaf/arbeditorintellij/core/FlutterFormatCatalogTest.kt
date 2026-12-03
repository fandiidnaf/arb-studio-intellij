package dev.fandiidnaf.arbeditorintellij.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FlutterFormatCatalogTest {

    @Test
    fun `filters formats strictly by placeholder type`() {
        val numericFormats = FlutterFormatCatalog.formatsForType("int").map { it.name }
        assertTrue("currency" in numericFormats)
        assertTrue("compact" in numericFormats)
        assertFalse("yMd" in numericFormats)

        val dateFormats = FlutterFormatCatalog.formatsForType("DateTime").map { it.name }
        assertTrue("yMd" in dateFormats)
        assertTrue("jm" in dateFormats)
        assertFalse("currency" in dateFormats)

        assertTrue(FlutterFormatCatalog.formatsForType("String").isEmpty())
    }

    @Test
    fun `validates optionalParameters compatibility per format`() {
        assertTrue(FlutterFormatCatalog.isOptionalParamSupported("double", "currency", "decimalDigits"))
        assertTrue(FlutterFormatCatalog.isOptionalParamSupported("double", "currency", "customPattern"))
        assertFalse(FlutterFormatCatalog.isOptionalParamSupported("int", "compact", "decimalDigits"))
        assertFalse(FlutterFormatCatalog.isOptionalParamSupported("DateTime", "yMd", "decimalDigits"))
        assertEquals("DateTime", FlutterFormatCatalog.suggestedTypeForFormat("yMMMd"))
    }
}
