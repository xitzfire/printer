package com.otgprintpro.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.otgprintpro.data.PrintJobEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun PrintHistoryScreen(
    jobs: List<PrintJobEntity>,
    onBackToQueue: () -> Unit,
    onClear: () -> Unit
) {
    val fmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Print History", style = MaterialTheme.typography.headlineSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onBackToQueue) { Text("Queue") }
                TextButton(onClick = onClear, enabled = jobs.isNotEmpty()) { Text("Clear") }
            }
        }
        if (jobs.isEmpty()) {
            Text("No print jobs recorded yet.", style = MaterialTheme.typography.bodySmall)
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(jobs, key = { it.id }) { job ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(job.documentName, style = MaterialTheme.typography.titleMedium)
                            Text("${job.pageCount} pg · ${job.copies}× · ${job.paperSize} · ${job.language}")
                            Text(
                                "${fmt.format(Date(job.timestampMillis))} · ${formatFileSize(job.bytesTransferred.toLong())}",
                                style = MaterialTheme.typography.labelSmall
                            )
                            Text("${job.status}: ${job.statusReason}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}
