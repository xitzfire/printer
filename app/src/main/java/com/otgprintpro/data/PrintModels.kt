package com.otgprintpro.data

enum class PrinterVariant(val displayName: String) {
    IR3225("Canon iR3225"),
    IR3225N("Canon iR3225N"),
    IR3225I("Canon iR3225i")
}

enum class PrintLanguage(val label: String) {
    PCL5E("PCL 5e"),
    PCL6_XL("PCL 6 / PCL-XL"),
    UFR_II("UFR II (Closed)"),
    PS3("PostScript 3 (Optional Kit)")
}

enum class PaperSize(val label: String, val widthMm: Int, val heightMm: Int, val pcl5eCode: Int) {
    A3("A3 (297×420 mm)", 297, 420, 27),
    A4("A4 (210×297 mm)", 210, 297, 26),
    A5("A5 (148×210 mm)", 148, 210, 25),
    LETTER("Letter (216×279 mm)", 216, 279, 2),
    CUSTOM("Custom (Bypass)", 210, 297, 101)
}

enum class Orientation { PORTRAIT, LANDSCAPE }
enum class DuplexMode { SIMPLEX, DUPLEX_LONG_EDGE, DUPLEX_SHORT_EDGE }
enum class PaperTray { AUTO, CASSETTE_1, CASSETTE_2, BYPASS }
enum class ScaleMode { FIT, ACTUAL, CUSTOM }

data class PrintSettings(
    val variant: PrinterVariant = PrinterVariant.IR3225,
    val customRangeText: String = "",
    val copies: Int = 1,
    val collated: Boolean = true,
    val scaleMode: ScaleMode = ScaleMode.FIT,
    val scalePercent: Int = 100,
    val paperSize: PaperSize = PaperSize.A4,
    val paperWidthMm: Int = 210,
    val paperHeightMm: Int = 297,
    val orientation: Orientation = Orientation.PORTRAIT,
    val duplex: DuplexMode = DuplexMode.SIMPLEX,
    val qualityDpi: Int = 600,
    val paperTray: PaperTray = PaperTray.AUTO,
    val language: PrintLanguage = PrintLanguage.PCL5E,
    val nUpPagesPerSheet: Int = 1,
    val nUpBorders: Boolean = true,
    val watermarkText: String = "",
    val watermarkOpacity: Int = 24,
    val watermarkAngleDeg: Int = -45,
    val watermarkSizePt: Int = 48
) {
    fun selectedRangeText(totalPages: Int): String =
        customRangeText.ifBlank { "1-$totalPages" }
}
