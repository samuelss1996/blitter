package es.soutullo.blitter

import es.soutullo.blitter.ui.withLeaving
import kotlin.test.Test
import kotlin.test.assertEquals

class RowsTest {
    private fun rows(before: String, now: String) = withLeaving(before.toList(), now.toList()) { it.lowercaseChar().code }.joinToString("")

    @Test fun whatLeavesStaysInItsPlace() {
        assertEquals("abcd", rows("abcd", "acd"))
        assertEquals("abcd", rows("abcd", "bcd"))
        assertEquals("abcd", rows("abcd", "abc"))
        assertEquals("abcd", rows("abcd", "ad"))
        assertEquals("abcd", rows("abcd", ""))
    }

    @Test fun whatStaysIsTheNewOne() = assertEquals("AbC", rows("abc", "AC"))

    @Test fun whatIsNewIsAmongTheRest() {
        assertEquals("abcxd", rows("abcd", "acxd"))
        assertEquals("x", rows("", "x"))
    }
}
