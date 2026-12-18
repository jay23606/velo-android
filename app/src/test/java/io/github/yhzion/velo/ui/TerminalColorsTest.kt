package io.github.yhzion.velo.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TerminalColorsTest {
    @Test fun hexAcceptsSixDigitsWithOrWithoutTheHash() {
        assertEquals(0x7FA6F5, parseHex("#7FA6F5"))
        assertEquals(0x7FA6F5, parseHex(" 7fa6f5 "))
        assertNull(parseHex("#7FA6F"))
        assertNull(parseHex("#7FA6F5A"))
        assertNull(parseHex("#GGGGGG"))
        assertNull(parseHex(""))
        assertEquals("#0A84FF", hexOf(0x0A84FF))
    }
}
