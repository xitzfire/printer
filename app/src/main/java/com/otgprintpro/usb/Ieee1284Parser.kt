package com.otgprintpro.usb

import com.otgprintpro.data.PrinterVariant

data class Ieee1284Report(
    val raw: String,
    val manufacturer: String,
    val model: String,
    val deviceClass: String,
    val commands: List<String>,
    val detectedVariant: PrinterVariant?,
    val isColorMismatch: Boolean,
    val isCompatible: Boolean,
    val supportsPcl5e: Boolean,
    val supportsPcl6: Boolean,
    val hasUfrIi: Boolean,
    val hasPs3: Boolean,
    val verdictTitle: String,
    val verdictDetail: String,
    val warnings: List<String>
)

object Ieee1284Parser {
    fun parse(rawInput: String): Ieee1284Report {
        val cleaned = rawInput.trim().trim('\u0000')
        val fields = mutableMapOf<String, String>()

        cleaned.split(';').forEach { segment ->
            val sep = segment.indexOf(':')
            if (sep > 0) {
                val key = segment.substring(0, sep).trim().uppercase()
                val value = segment.substring(sep + 1).trim()
                fields[key] = value
            }
        }

        val mfg = fields["MFG"] ?: fields["MANUFACTURER"] ?: "Unknown"
        val mdl = fields["MDL"] ?: fields["MODEL"] ?: "Unknown"
        val cls = fields["CLS"] ?: fields["CLASS"] ?: "Unknown"
        val cmdRaw = fields["CMD"] ?: fields["COMMAND"] ?: ""
        val commands = cmdRaw.split(',')
            .map { it.trim().uppercase() }
            .filter { it.isNotEmpty() && it != "NONE" }

        val isCanon = mfg.uppercase().contains("CANON")
        val upperModel = mdl.uppercase()
        val pcl5e = commands.any { it.contains("PCL5") || it == "PCL" }
        val pcl6 = commands.any { it.contains("PCLXL") || it.contains("PCL6") }
        val ufrIi = commands.any { it.contains("UFR") }
        val ps3 = commands.any { it.contains("POSTSCRIPT") || it == "PS" || it == "PS3" }
        val warnings = mutableListOf<String>()

        val colorMismatch = isCanon && Regex("\\bIR\\s*C\\s*\\d+|IMAGERUNNER\\s*C\\s*\\d+").containsMatchIn(upperModel)
        if (colorMismatch) {
            warnings += "Detected color Canon model '$mdl'. This app only targets monochrome iR3225 / iR3225N / iR3225i."
            return Ieee1284Report(
                raw = cleaned,
                manufacturer = mfg,
                model = mdl,
                deviceClass = cls,
                commands = commands,
                detectedVariant = null,
                isColorMismatch = true,
                isCompatible = false,
                supportsPcl5e = pcl5e,
                supportsPcl6 = pcl6,
                hasUfrIi = ufrIi,
                hasPs3 = ps3,
                verdictTitle = "Model mismatch — Color model ($mdl)",
                verdictDetail = "Do not send monochrome iR3225 PJL/PCL jobs to a color imageRUNNER MFP.",
                warnings = warnings
            )
        }

        val variant = when {
            isCanon && Regex("3225I\\b").containsMatchIn(upperModel) -> PrinterVariant.IR3225I
            isCanon && Regex("3225N\\b").containsMatchIn(upperModel) -> PrinterVariant.IR3225N
            isCanon && Regex("3225\\b").containsMatchIn(upperModel) -> PrinterVariant.IR3225
            else -> null
        }

        if (variant == null) {
            warnings += "Model did not match Canon iR3225, iR3225N, or iR3225i."
            return Ieee1284Report(
                cleaned, mfg, mdl, cls, commands, null, false, false,
                pcl5e, pcl6, ufrIi, ps3,
                "Unverified printer model",
                "Printing stays locked until a compatible Canon iR3225 Device ID is verified.",
                warnings
            )
        }

        if (!pcl5e && !pcl6) {
            warnings += "No PCL 5e or PCL-XL language reported. Base iR3225 requires optional PCL Printer Kit-AA1 for open PCL printing."
            return Ieee1284Report(
                cleaned, mfg, mdl, cls, commands, variant, false, false,
                pcl5e, pcl6, ufrIi, ps3,
                "${variant.displayName} — PCL Printer Kit-AA1 missing",
                "Only proprietary UFR II or no PCL command set was reported. Install PCL Printer Kit-AA1 to enable open PCL USB printing.",
                warnings
            )
        }

        if (ufrIi) {
            warnings += "UFR II is proprietary (closed-source). Printing uses open PCL 5e or PCL-XL raster streams."
        }

        return Ieee1284Report(
            raw = cleaned,
            manufacturer = mfg,
            model = mdl,
            deviceClass = cls,
            commands = commands,
            detectedVariant = variant,
            isColorMismatch = false,
            isCompatible = true,
            supportsPcl5e = pcl5e,
            supportsPcl6 = pcl6,
            hasUfrIi = ufrIi,
            hasPs3 = ps3,
            verdictTitle = "${variant.displayName} verified",
            verdictDetail = "Ready for USB OTG printing using " +
                listOfNotNull("PCL 5e".takeIf { pcl5e }, "PCL-XL".takeIf { pcl6 }).joinToString(" / "),
            warnings = warnings
        )
    }
}
