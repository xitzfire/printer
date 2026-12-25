package com.otgprintpro.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.otgprintpro.usb.UsbPrinterState

@Composable
fun PrinterConnectionScreen(state: UsbPrinterState, onReconnect: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Printer Connection", style = MaterialTheme.typography.headlineSmall)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Status: ${state.status.name.replace('_', ' ')}", style = MaterialTheme.typography.titleMedium)
                Text("VID / PID: ${state.vendorId?.let { "0x%04X".format(it) } ?: "—"} / ${state.productId?.let { "0x%04X".format(it) } ?: "—"}")
                Text("Manufacturer: ${state.manufacturerName ?: "—"}")
                Text("Product: ${state.productName ?: "—"}")
                Text(state.statusMessage, style = MaterialTheme.typography.bodySmall)
                state.deviceIdReport?.let { report ->
                    HorizontalDivider(Modifier.padding(vertical = 4.dp))
                    Text("IEEE 1284: ${report.raw}", style = MaterialTheme.typography.bodySmall)
                    Text("Commands: ${report.commands.joinToString(", ").ifBlank { "NONE" }}", style = MaterialTheme.typography.labelSmall)
                    report.warnings.forEach { warn ->
                        Text(warn, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        Button(onClick = onReconnect) { Text("Scan & Reconnect USB") }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Troubleshooting", style = MaterialTheme.typography.titleSmall)
                Text("• Use a USB OTG adapter with a standard USB-A to USB-B cable.", style = MaterialTheme.typography.bodySmall)
                Text("• Base Canon iR3225 requires PCL Printer Kit-AA1 for open PCL 5e/6 USB printing.", style = MaterialTheme.typography.bodySmall)
                Text("• Wi-Fi, Bluetooth, and cloud printing are strictly disabled.", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
