package com.nguyennquan.rr2autofarmer.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CupTextParserTest {
    @Test fun `plain numbers`() {
        assertEquals(0, CupTextParser.parse("0"))
        assertEquals(499, CupTextParser.parse(" 499 "))
    }

    @Test fun `thousand separators of any locale are digits groups, not decimals`() {
        assertEquals(1234, CupTextParser.parse("1,234"))
        assertEquals(1234, CupTextParser.parse("1.234"))
        assertEquals(1234, CupTextParser.parse("1 234"))
        assertEquals(1234, CupTextParser.parse("1\u00A0234"))
        assertEquals(1234567, CupTextParser.parse("1,234,567"))
    }

    @Test fun `a broken group is unknown because a digit was probably lost`() {
        assertNull(CupTextParser.parse("1,23"))
        assertNull(CupTextParser.parse("12,3456"))
    }

    @Test fun `text that is not a number is unknown and never zero`() {
        assertNull(CupTextParser.parse(""))
        assertNull(CupTextParser.parse("   "))
        assertNull(CupTextParser.parse(null))
        assertNull(CupTextParser.parse("O"))
        assertNull(CupTextParser.parse("4O9"))
        assertNull(CupTextParser.parse("abc"))
        assertNull(CupTextParser.parse("12K"))
    }

    @Test fun `negative numbers keep their sign so the validator can reject them`() {
        assertEquals(-5, CupTextParser.parse("-5"))
        assertEquals(-5, CupTextParser.parse("\u22125"))
    }

    @Test fun `numbers too long for a cup are unknown`() = assertNull(CupTextParser.parse("99999999999"))
}
