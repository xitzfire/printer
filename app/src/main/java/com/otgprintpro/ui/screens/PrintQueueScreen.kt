package com.otgprintpro.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.otgprintpro.data.PrintQueueEntity
import com.otgprintpro.data.QueueStatus

@Composable
fun PrintQueueScreen(
    queueItems: List<PrintQueueEntity>,
    onCancelJob: (Long) -> Unit,
    onRetryJob: (Long) -> Unit,
    onClearFinished: () -> Unit,
    onOpenHistory: () -> Unit
) {
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Print Queue", style = MaterialTheme.typography.headlineSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onOpenHistory) { Text("History") }
                TextButton(onClick = onClearFinished) { Text("Clear Finished") }
            }
        }
        if (queueItems.isEmpty()) {
            Text("Queue is empty. Select a document and tap Add to Print Queue.")
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(queueItems, key = { it.id }) { item ->
                    val isActive = item.status in setOf(QueueStatus.RASTERIZING, QueueStatus.ENCODING, QueueStatus.TRANSFERRING)
                    val isCancellable = isActive || item.status == QueueStatus.QUEUED
                    val isRetryable = item.status == QueueStatus.FAILED || item.status == QueueStatus.CANCELLED

                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(item.documentName, style = MaterialTheme.typography.titleMedium)
                            val nUpLabel = if (item.nUpPagesPerSheet > 1) " · ${item.nUpPagesPerSheet}-up" else ""
                            val wmLabel = if (item.watermarkText.isNotBlank()) " · Watermark" else ""
                            Text("${item.status} · ${item.progressPercent}% · ${item.paperSize} · ${item.language}$nUpLabel$wmLabel")
                            if (isActive || item.status == QueueStatus.QUEUED) {
                                LinearProgressIndicator(
                                    progress = { item.progressPercent / 100f },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            if (item.totalBytes > 0) {
                                Text("${item.sentBytes} / ${item.totalBytes} bytes · Retries: ${item.retryCount}", style = MaterialTheme.typography.bodySmall)
                            }
                            item.errorReason?.let {
                                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (isCancellable) {
                                    OutlinedButton(onClick = { onCancelJob(item.id) }) { Text("Cancel") }
                                }
                                if (isRetryable) {
                                    Button(onClick = { onRetryJob(item.id) }) { Text("Retry") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
