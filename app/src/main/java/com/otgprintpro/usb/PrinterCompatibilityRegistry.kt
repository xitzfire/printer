package com.otgprintpro.usb

import com.otgprintpro.data.PaperSize
import com.otgprintpro.data.PrintLanguage
import com.otgprintpro.data.PrinterVariant

object PrinterCompatibilityRegistry {
    const val CANON_VENDOR_ID = 0x04A9 // 1193 decimal
    const val USB_CLASS_PRINTER = 0x07
    const val USB_SUBCLASS_PRINTER = 0x01

    const val CUSTOM_MIN_WIDTH_MM = 99
    const val CUSTOM_MAX_WIDTH_MM = 297
    const val CUSTOM_MIN_HEIGHT_MM = 148
    const val CUSTOM_MAX_HEIGHT_MM = 432

    fun supportedLanguages(report: Ieee1284Report): Set<PrintLanguage> = buildSet {
        if (report.supportsPcl5e) add(PrintLanguage.PCL5E)
        if (report.supportsPcl6) add(PrintLanguage.PCL6_XL)
        if (report.hasPs3) add(PrintLanguage.PS3)
    }

    fun supportsDuplex(paperSize: PaperSize): Boolean = paperSize != PaperSize.CUSTOM

    fun defaultDescription(variant: PrinterVariant): String = when (variant) {
        PrinterVariant.IR3225 -> "Base unit ships with proprietary UFR II; requires optional PCL Printer Kit-AA1 for open PCL printing."
        PrinterVariant.IR3225N -> "Network variant typically pre-equipped with UFR II and PCL 5e/6; verify via IEEE 1284."
        PrinterVariant.IR3225I -> "Integrated send/network variant typically bundling UFR II and PCL 5e/6; verify via IEEE 1284."
    }
}
