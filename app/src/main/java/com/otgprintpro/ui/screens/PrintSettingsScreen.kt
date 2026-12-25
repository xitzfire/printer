package com.otgprintpro.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.otgprintpro.data.*
import com.otgprintpro.usb.UsbPrinterState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PrintSettingsScreen(
    settings: PrintSettings,
    usbState: UsbPrinterState,
    onUpdate: ((PrintSettings) -> PrintSettings) -> Unit
) {
    val report = usbState.deviceIdReport
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Print Settings — Canon iR3225", style = MaterialTheme.typography.headlineSmall)

        Text("Printer Variant", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PrinterVariant.entries.forEach { variant ->
                FilterChip(
                    selected = settings.variant == variant,
                    onClick = { onUpdate { it.copy(variant = variant) } },
                    label = { Text(variant.displayName.removePrefix("Canon ")) }
                )
            }
        }

        OutlinedTextField(
            value = settings.customRangeText,
            onValueChange = { text -> onUpdate { it.copy(customRangeText = text) } },
            label = { Text("Page Ranges (blank = All, e.g. 1-3, 5)") },
            modifier = Modifier.fillMaxWidth()
        )

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Copies: ${settings.copies} (${if (settings.collated) "Collated" else "Uncollated"})")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = { onUpdate { it.copy(copies = (it.copies - 1).coerceAtLeast(1)) } }) { Text("-") }
                OutlinedButton(onClick = { onUpdate { it.copy(copies = (it.copies + 1).coerceAtMost(99)) } }) { Text("+") }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Switch(checked = settings.collated, onCheckedChange = { c -> onUpdate { it.copy(collated = c) } })
            Text("Collated copy sets")
        }

        Text("Scaling Mode", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ScaleMode.entries.forEach { mode ->
                FilterChip(
                    selected = settings.scaleMode == mode,
                    onClick = { onUpdate { it.copy(scaleMode = mode) } },
                    label = { Text(mode.name.lowercase().replaceFirstChar(Char::uppercase)) }
                )
            }
        }
        if (settings.scaleMode == ScaleMode.CUSTOM) {
            Text("Custom Scale: ${settings.scalePercent}%")
            Slider(
                value = settings.scalePercent.toFloat(),
                onValueChange = { pct -> onUpdate { it.copy(scalePercent = pct.toInt()) } },
                valueRange = 25f..200f
            )
        }

        Text("Paper Size", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaperSize.entries.forEach { paper ->
                FilterChip(
                    selected = settings.paperSize == paper,
                    onClick = {
                        onUpdate {
                            it.copy(
                                paperSize = paper,
                                paperWidthMm = if (paper == PaperSize.CUSTOM) it.paperWidthMm else paper.widthMm,
                                paperHeightMm = if (paper == PaperSize.CUSTOM) it.paperHeightMm else paper.heightMm,
                                duplex = if (paper == PaperSize.CUSTOM) DuplexMode.SIMPLEX else it.duplex
                            )
                        }
                    },
                    label = { Text(if (paper == PaperSize.CUSTOM) "Custom" else paper.name) }
                )
            }
        }
        if (settings.paperSize == PaperSize.CUSTOM) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = settings.paperWidthMm.toString(),
                    onValueChange = { v ->
                        v.toIntOrNull()?.let { mm -> onUpdate { it.copy(paperWidthMm = mm.coerceIn(99, 297)) } }
                    },
                    label = { Text("Width mm (99–297)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = settings.paperHeightMm.toString(),
                    onValueChange = { v ->
                        v.toIntOrNull()?.let { mm -> onUpdate { it.copy(paperHeightMm = mm.coerceIn(148, 432)) } }
                    },
                    label = { Text("Height mm (148–432)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Text("Paper Tray", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaperTray.entries.forEach { tray ->
                FilterChip(
                    selected = settings.paperTray == tray,
                    onClick = { onUpdate { it.copy(paperTray = tray) } },
                    label = { Text(tray.name.replace('_', ' ')) }
                )
            }
        }

        Text("Orientation & Duplex", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Orientation.entries.forEach { o ->
                FilterChip(
                    selected = settings.orientation == o,
                    onClick = { onUpdate { it.copy(orientation = o) } },
                    label = { Text(o.name.lowercase().replaceFirstChar(Char::uppercase)) }
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DuplexMode.entries.forEach { d ->
                FilterChip(
                    selected = settings.duplex == d,
                    enabled = settings.paperSize != PaperSize.CUSTOM || d == DuplexMode.SIMPLEX,
                    onClick = { onUpdate { it.copy(duplex = d) } },
                    label = {
                        Text(
                            when (d) {
                                DuplexMode.SIMPLEX -> "Single-sided"
                                DuplexMode.DUPLEX_LONG_EDGE -> "Duplex Long-Edge"
                                DuplexMode.DUPLEX_SHORT_EDGE -> "Duplex Short-Edge"
                            }
                        )
                    }
                )
            }
        }

        Text("Print Quality & Language (PDL)", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(300, 600, 1200).forEach { dpi ->
                FilterChip(
                    selected = settings.qualityDpi == dpi,
                    enabled = dpi != 1200 || settings.language == PrintLanguage.PCL6_XL,
                    onClick = { onUpdate { it.copy(qualityDpi = dpi) } },
                    label = { Text("$dpi dpi") }
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val pcl5Enabled = report == null || report.supportsPcl5e
            val pcl6Enabled = report == null || report.supportsPcl6
            FilterChip(
                selected = settings.language == PrintLanguage.PCL5E,
                enabled = pcl5Enabled,
                onClick = { onUpdate { it.copy(language = PrintLanguage.PCL5E, qualityDpi = if (it.qualityDpi == 1200) 600 else it.qualityDpi) } },
                label = { Text("PCL 5e") }
            )
            FilterChip(
                selected = settings.language == PrintLanguage.PCL6_XL,
                enabled = pcl6Enabled,
                onClick = { onUpdate { it.copy(language = PrintLanguage.PCL6_XL) } },
                label = { Text("PCL 6 / PCL-XL") }
            )
        }

        Text("Pages per Sheet (N-up): ${settings.nUpPagesPerSheet}-up", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(1, 2, 4, 6, 9).forEach { count ->
                FilterChip(
                    selected = settings.nUpPagesPerSheet == count,
                    onClick = { onUpdate { it.copy(nUpPagesPerSheet = count) } },
                    label = { Text("${count}-up") }
                )
            }
        }
        if (settings.nUpPagesPerSheet > 1) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Switch(checked = settings.nUpBorders, onCheckedChange = { b -> onUpdate { it.copy(nUpBorders = b) } })
                Text("Draw N-up cell borders")
            }
        }

        OutlinedTextField(
            value = settings.watermarkText,
            onValueChange = { text -> onUpdate { it.copy(watermarkText = text) } },
            label = { Text("Watermark Text (optional)") },
            modifier = Modifier.fillMaxWidth()
        )
        if (settings.watermarkText.isNotBlank()) {
            Text("Watermark Opacity: ${settings.watermarkOpacity}%")
            Slider(
                value = settings.watermarkOpacity.toFloat(),
                onValueChange = { pct -> onUpdate { it.copy(watermarkOpacity = pct.toInt()) } },
                valueRange = 5f..90f
            )
            Text("Watermark Angle: ${settings.watermarkAngleDeg}°")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(-45, 0, 45).forEach { angle ->
                    FilterChip(
                        selected = settings.watermarkAngleDeg == angle,
                        onClick = { onUpdate { it.copy(watermarkAngleDeg = angle) } },
                        label = { Text("$angle°") }
                    )
                }
            }
            Text("Watermark Size: ${settings.watermarkSizePt} pt")
            Slider(
                value = settings.watermarkSizePt.toFloat(),
                onValueChange = { pt -> onUpdate { it.copy(watermarkSizePt = pt.toInt()) } },
                valueRange = 18f..96f
            )
        }
    }
}
