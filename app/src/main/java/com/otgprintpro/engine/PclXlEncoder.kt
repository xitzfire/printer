package com.otgprintpro.engine

import com.otgprintpro.data.DuplexMode
import com.otgprintpro.data.Orientation
import com.otgprintpro.data.PaperSize
import com.otgprintpro.data.PrintSettings
import java.io.ByteArrayOutputStream

object PclXlEncoder {
    fun encode(documentName: String, pages: List<Raster1BitPage>, settings: PrintSettings): ByteArray {
        val out = ByteArrayOutputStream(pages.sumOf { it.packedBytes.size } + 1024)
        val dpi = if (settings.qualityDpi == 1200) 600 else settings.qualityDpi

        out.write(PjlJobBuilder.buildPrefix(documentName, settings, "PCLXL").toByteArray(Charsets.US_ASCII))
        out.write(") HP-PCL XL;2;1;Comment OTG PRINT PRO\r\n".toByteArray(Charsets.US_ASCII))

        // BeginSession (0x41)
        writeUInt16XY(out, 0x89, dpi, dpi)
        writeUByte(out, 0x86, 0x00)
        writeUByte(out, 0x8F, 0x03)
        out.write(0x41)

        // OpenDataSource (0x48)
        writeUByte(out, 0x88, 0x00)
        writeUByte(out, 0x82, 0x00)
        out.write(0x48)

        for (page in pages) {
            val orient = if (settings.orientation == Orientation.LANDSCAPE) 1 else 0
            val media = when (settings.paperSize) {
                PaperSize.A3 -> 5
                PaperSize.A4 -> 2
                PaperSize.A5 -> 16
                PaperSize.LETTER -> 0
                PaperSize.CUSTOM -> 2
            }
            val duplex = when (settings.duplex) {
                DuplexMode.SIMPLEX -> 0
                DuplexMode.DUPLEX_LONG_EDGE -> 2
                DuplexMode.DUPLEX_SHORT_EDGE -> 1
            }

            writeUByte(out, 0x28, orient)
            writeUByte(out, 0x25, media)
            writeUByte(out, 0x35, duplex)
            out.write(0x43) // BeginPage

            writeUByte(out, 0x03, 0x01) // Grayscale
            writeUByte(out, 0x62, 0x00) // 1bpp
            writeUInt16(out, 0x6C, page.width)
            writeUInt16(out, 0x6A, page.height)
            writeUInt16XY(out, 0x67, page.width, page.height)
            out.write(0xB0) // BeginImage

            writeUInt16(out, 0x6D, 0)
            writeUInt16(out, 0x5D, page.height)
            writeUByte(out, 0x69, 0x00) // Uncompressed
            out.write(0xB1) // ReadImage
            out.write(0xFA) // EmbeddedData tag
            writeUInt32LE(out, page.packedBytes.size)
            out.write(page.packedBytes)
            out.write(0xB2) // EndImage
            out.write(0x44) // EndPage
        }

        out.write(byteArrayOf(0x49, 0x42)) // CloseDataSource + EndSession
        out.write(PjlJobBuilder.buildSuffix().toByteArray(Charsets.US_ASCII))
        return out.toByteArray()
    }

    private fun writeUByte(out: ByteArrayOutputStream, attr: Int, v: Int) {
        out.write(byteArrayOf(0xC0.toByte(), v.toByte(), 0xF8.toByte(), attr.toByte()))
    }

    private fun writeUInt16(out: ByteArrayOutputStream, attr: Int, v: Int) {
        out.write(byteArrayOf(0xC1.toByte(), (v and 0xFF).toByte(), ((v ushr 8) and 0xFF).toByte(), 0xF8.toByte(), attr.toByte()))
    }

    private fun writeUInt16XY(out: ByteArrayOutputStream, attr: Int, x: Int, y: Int) {
        out.write(byteArrayOf(
            0xD1.toByte(),
            (x and 0xFF).toByte(), ((x ushr 8) and 0xFF).toByte(),
            (y and 0xFF).toByte(), ((y ushr 8) and 0xFF).toByte(),
            0xF8.toByte(), attr.toByte()
        ))
    }

    private fun writeUInt32LE(out: ByteArrayOutputStream, v: Int) {
        out.write(byteArrayOf(
            (v and 0xFF).toByte(),
            ((v ushr 8) and 0xFF).toByte(),
            ((v ushr 16) and 0xFF).toByte(),
            ((v ushr 24) and 0xFF).toByte()
        ))
    }
}
