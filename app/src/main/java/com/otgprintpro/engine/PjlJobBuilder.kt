package com.otgprintpro.engine

import com.otgprintpro.data.DuplexMode
import com.otgprintpro.data.PrintSettings

object PjlJobBuilder {
    private const val UEL = "\u001B%-12345X"

    fun buildPrefix(jobName: String, settings: PrintSettings, languageTag: String): String {
        val safeName = jobName.replace("\"", "").replace("\r", "").replace("\n", "").take(48)
        val dpi = if (settings.qualityDpi == 1200) 600 else settings.qualityDpi
        return buildString {
            append("${UEL}@PJL JOB NAME=\"$safeName\"\r\n")
            append("@PJL COMMENT=\"OTG PRINT PRO Canon ${settings.variant.displayName}\"\r\n")
            append("@PJL SET COPIES=1\r\n")
            append("@PJL SET RESOLUTION=$dpi\r\n")
            append("@PJL SET DUPLEX=").append(if (settings.duplex == DuplexMode.SIMPLEX) "OFF" else "ON").append("\r\n")
            if (settings.duplex != DuplexMode.SIMPLEX) {
                val binding = if (settings.duplex == DuplexMode.DUPLEX_LONG_EDGE) "LONGEDGE" else "SHORTEDGE"
                append("@PJL SET BINDING=$binding\r\n")
            }
            append("@PJL ENTER LANGUAGE = $languageTag\r\n")
        }
    }

    fun buildSuffix(): String = "${UEL}@PJL EOJ\r\n${UEL}"
}
