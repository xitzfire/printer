package com.otgprintpro.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.otgprintpro.data.PrintJobEntity
import com.otgprintpro.ui.SelectedDocMeta
import com.otgprintpro.usb.UsbConnectionStatus
import com.otgprintpro.usb.UsbPrinterState

@Composable
fun HomeDashboardScreen(
    usbState: UsbPrinterState,
    recentDocs: List<SelectedDocMeta>,
    recentJobs: List<PrintJobEntity>,
    darkTheme: Boolean,
    onToggleTheme: () -> Unit,
    onConnectClick: () -> Unit,
    onPickPdfClick: () -> Unit,
    onPickPhotoClick: () -> Unit,
    onOpenRecentDoc: (SelectedDocMeta) -> Unit,
    onOpenQueueClick: () -> Unit,
    onOpenHistoryClick: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("OTG PRINT PRO", style = MaterialTheme.typography.headlineMedium)
                    Text("Canon imageRUNNER iR3225 · USB OTG Only", style = MaterialTheme.typography.bodySmall)
                }
                IconButton(onClick = onToggleTheme) {
                    Icon(
                        imageVector = if (darkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                        contentDescription = "Toggle theme"
                    )
                }
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (usbState.status == UsbConnectionStatus.CONNECTED_COMPATIBLE) "Printer Ready"
                            else usbState.status.name.replace('_', ' '),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Icon(Icons.Rounded.Usb, contentDescription = null)
                    }
                    Text(usbState.statusMessage, style = MaterialTheme.typography.bodySmall)
                    usbState.vendorId?.let { vid ->
                        val pidHex = usbState.productId?.let { "0x%04X".format(it) } ?: "—"
                        Text("VID 0x%04X / PID $pidHex".format(vid), style = MaterialTheme.typography.labelSmall)
                    }
                    Button(onClick = onConnectClick) { Text("Connect Printer") }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onPickPdfClick, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Print PDF")
                }
                OutlinedButton(onClick = onPickPhotoClick, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Print Photo")
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = onOpenQueueClick, modifier = Modifier.weight(1f)) { Text("Print Queue") }
                OutlinedButton(onClick = onOpenHistoryClick, modifier = Modifier.weight(1f)) { Text("Print History") }
            }
        }
        item { Text("Recent Documents", style = MaterialTheme.typography.titleMedium) }
        if (recentDocs.isEmpty()) {
            item { Text("No documents opened yet.", style = MaterialTheme.typography.bodySmall) }
        } else {
            items(recentDocs) { doc ->
                Card(Modifier.fillMaxWidth().clickable { onOpenRecentDoc(doc) }) {
                    ListItem(
                        headlineContent = { Text(doc.name) },
                        supportingContent = {
                            Text("${doc.pageCount} pg · ${formatFileSize(doc.sizeBytes)} · ${if (doc.isPdf) "PDF" else "Image"}")
                        }
                    )
                }
            }
        }
        item { Text("Recent Print Jobs", style = MaterialTheme.typography.titleMedium) }
        if (recentJobs.isEmpty()) {
            item { Text("No print jobs recorded yet.", style = MaterialTheme.typography.bodySmall) }
        } else {
            items(recentJobs.take(5)) { job ->
                ListItem(
                    headlineContent = { Text(job.documentName) },
                    supportingContent = { Text("${job.pageCount} pg · ${job.copies} copies · ${job.status}") }
                )
            }
        }
    }
}

internal fun formatFileSize(bytes: Long): String = when {
    bytes <= 0L -> "Unknown size"
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> "%.1f KB".format(bytes / 1024.0)
    else -> "%.2f MB".format(bytes / (1024.0 * 1024.0))
}
