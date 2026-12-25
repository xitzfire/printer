package com.otgprintpro.engine

import com.otgprintpro.data.DuplexMode
import com.otgprintpro.data.Orientation
import com.otgprintpro.data.PaperTray
import com.otgprintpro.data.PrintSettings
import java.io.ByteArrayOutputStream

object Pcl5eEncoder {
    private const val ESC = "\u001B"

    fun encode(documentName: String, pages: List<Raster1BitPage>, settings: PrintSettings): ByteArray {
        val out = ByteArrayOutputStream(pages.sumOf { it.packedBytes.size } + 1024)
        val dpi = if (settings.qualityDpi == 1200) 600 else settings.qualityDpi
        val orient = if (settings.orientation == Orientation.LANDSCAPE) 1 else 0
        val tray = when (settings.paperTray) {
            PaperTray.AUTO -> 7
            PaperTray.CASSETTE_1 -> 1
            PaperTray.CASSETTE_2 -> 4
            PaperTray.BYPASS -> 3
        }
        val duplex = when (settings.duplex) {
            DuplexMode.SIMPLEX -> 0
            DuplexMode.DUPLEX_LONG_EDGE -> 1
            DuplexMode.DUPLEX_SHORT_EDGE -> 2
        }

        out.write(PjlJobBuilder.buildPrefix(documentName, settings, "PCL").toByteArray(Charsets.US_ASCII))
        out.write("${ESC}E${ESC}&l${settings.paperSize.pcl5eCode}A${ESC}&l${tray}H${ESC}&l${orient}O${ESC}&l${duplex}S${ESC}&l1X${ESC}*t${dpi}R".toByteArray(Charsets.US_ASCII))

        for (page in pages) {
            out.write("${ESC}*p0x0Y${ESC}*r${page.width}S${ESC}*r${page.height}T${ESC}*r1A${ESC}*b0M".toByteArray(Charsets.US_ASCII))
            for (row in 0 until page.height) {
                val start = row * page.bytesPerRow
                val rowHeader = "${ESC}*b${page.bytesPerRow}W".toByteArray(Charsets.US_ASCII)
                out.write(rowHeader)
                out.write(page.packedBytes, start, page.bytesPerRow)
            }
            out.write("${ESC}*rC\u000C".toByteArray(Charsets.US_ASCII))
        }

        out.write("${ESC}E".toByteArray(Charsets.US_ASCII))
        out.write(PjlJobBuilder.buildSuffix().toByteArray(Charsets.US_ASCII))
        return out.toByteArray()
    }
}
