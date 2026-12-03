package dev.fandiidnaf.arbeditorintellij.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IcuMessageParserTest {

    @Test
    fun `parses plain text with standalone apostrophe without error`() {
        val result = IcuMessageParser("You're offline. Don't worry!").parse()
        assertTrue(result.diagnostics.isEmpty())
        assertTrue(result.placeholders.isEmpty())
        assertEquals(1, result.nodes.size)
        assertEquals("You're offline. Don't worry!", (result.nodes[0] as IcuLiteralNode).text)
    }

    @Test
    fun `parses quoted braces as literal text`() {
        val result = IcuMessageParser("Use '{count}' for placeholders").parse()
        assertTrue(result.diagnostics.isEmpty())
        assertTrue(result.placeholders.isEmpty())
    }

    @Test
    fun `parses simple and typed placeholders`() {
        val input = "Hello {name}, total {amount, number, currency}"
        val result = IcuMessageParser(input).parse()
        assertTrue(result.diagnostics.isEmpty())
        assertEquals(setOf("name", "amount"), result.placeholders)

        val nodes = result.nodes.filterIsInstance<IcuPlaceholderNode>()
        assertEquals(2, nodes.size)
        assertEquals("name", nodes[0].name)
        assertEquals(TextSpan(6, 12), nodes[0].span)
        assertEquals("amount", nodes[1].name)
        assertEquals("number", nodes[1].argType)
        assertEquals("currency", nodes[1].style)
    }

    @Test
    fun `parses nested plural and select with pound`() {
        val input = "{gender, select, male{{count, plural, =0{No items} one{# item} other{# items}}} other{Other}}"
        val result = IcuMessageParser(input).parse()
        assertTrue(result.diagnostics.isEmpty())
        assertEquals(setOf("gender", "count"), result.placeholders)
    }

    @Test
    fun `reports missing other clause in plural`() {
        val input = "{count, plural, =0{None} one{One}}"
        val result = IcuMessageParser(input).parse()
        assertEquals(1, result.diagnostics.size)
        assertEquals(ArbDiagnosticCode.ICU_MISSING_OTHER_CLAUSE, result.diagnostics[0].code)
    }

    @Test
    fun `reports invalid plural category`() {
        val input = "{count, plural, single{One} other{Many}}"
        val result = IcuMessageParser(input).parse()
        assertEquals(1, result.diagnostics.size)
        assertEquals(ArbDiagnosticCode.ICU_INVALID_PLURAL_CATEGORY, result.diagnostics[0].code)
        assertEquals("single", input.substring(result.diagnostics[0].span.start, result.diagnostics[0].span.end))
    }

    @Test
    fun `reports unknown format type`() {
        val input = "{count, currency}"
        val result = IcuMessageParser(input).parse()
        assertEquals(1, result.diagnostics.size)
        assertEquals(ArbDiagnosticCode.ICU_UNKNOWN_FORMAT_TYPE, result.diagnostics[0].code)
    }

    @Test
    fun `reports unclosed brace and empty placeholder`() {
        val r1 = IcuMessageParser("Hello {name").parse()
        assertTrue(r1.diagnostics.any { it.code == ArbDiagnosticCode.ICU_SYNTAX_ERROR })

        val r2 = IcuMessageParser("Hello {}").parse()
        assertTrue(r2.diagnostics.any { it.code == ArbDiagnosticCode.ICU_SYNTAX_ERROR })
    }
}
