package com.otgprintpro

import com.otgprintpro.engine.PageRangeParser
import com.otgprintpro.usb.Ieee1284Parser
import org.junit.Assert.*
import org.junit.Test

class PrintEngineTest {
    @Test
    fun parsesMultiPageRangeAndCollates() {
        val result = PageRangeParser.parse("1-3, 5", 6) as PageRangeParser.Result.Success
        assertEquals(listOf(1, 2, 3, 5), result.pages)
        assertEquals(listOf(1, 2, 3, 5, 1, 2, 3, 5), PageRangeParser.expandCopies(result.pages, 2, true))
        assertEquals(listOf(1, 1, 2, 2, 3, 3, 5, 5), PageRangeParser.expandCopies(result.pages, 2, false))
    }

    @Test
    fun rejectsColorModelMismatch() {
        val report = Ieee1284Parser.parse("MFG:Canon;MDL:iR C3225;CLS:PRINTER;CMD:UFRII,PCL6;")
        assertTrue(report.isColorMismatch)
        assertFalse(report.isCompatible)
    }

    @Test
    fun acceptsStandardIr3225NWithPcl() {
        val report = Ieee1284Parser.parse("MFG:Canon;MDL:iR3225N;CLS:PRINTER;CMD:PCL5E,PCLXL,UFRII;")
        assertTrue(report.isCompatible)
        assertTrue(report.supportsPcl5e)
        assertTrue(report.supportsPcl6)
    }
}
