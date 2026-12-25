package com.otgprintpro.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.otgprintpro.data.PrintSettings
import com.otgprintpro.ui.SelectedDocMeta

@Composable
fun DocumentPreviewScreen(
    doc: SelectedDocMeta?,
    settings: PrintSettings,
    renderSheet: suspend (SelectedDocMeta, List<Int>, PrintSettings) -> Bitmap,
    onPickPdf: () -> Unit,
    onPickPhoto: () -> Unit,
    onOpenSettings: () -> Unit,
    onPrintNow: () -> Unit
) {
    if (doc == null) {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("No document selected", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            Text("Choose a PDF, JPG, JPEG, or PNG from Android storage to preview.", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = onPickPdf) { Text("Pick PDF") }
                OutlinedButton(onClick = onPickPhoto) { Text("Pick Photo") }
            }
        }
        return
    }

    val nUp = if (doc.isPdf) settings.nUpPagesPerSheet.coerceIn(1, 9) else 1
    val totalSheets = remember(doc.pageCount, nUp) { ((doc.pageCount + nUp - 1) / nUp).coerceAtLeast(1) }
    var sheetIndex by remember(doc.uri, nUp) { mutableIntStateOf(0) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var renderError by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(false) }

    val sheetPages = remember(sheetIndex, nUp, doc.pageCount) {
        val start = sheetIndex * nUp + 1
        (start until minOf(start + nUp, doc.pageCount + 1)).toList()
    }

    LaunchedEffect(doc.uri, sheetPages, settings.nUpPagesPerSheet, settings.nUpBorders, settings.orientation, settings.paperWidthMm, settings.paperHeightMm, settings.watermarkText, settings.watermarkOpacity, settings.watermarkAngleDeg, settings.watermarkSizePt, settings.scaleMode, settings.scalePercent) {
        isLoading = true
        renderError = null
        val previous = previewBitmap
        runCatching { renderSheet(doc, sheetPages, settings) }
            .onSuccess { bmp ->
                previewBitmap = bmp
                previous?.recycle()
            }
            .onFailure { ex ->
                renderError = ex.message ?: "Unable to render preview."
            }
        isLoading = false
    }

    DisposableEffect(Unit) {
        onDispose {
            previewBitmap?.recycle()
            previewBitmap = null
        }
    }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(doc.name, style = MaterialTheme.typography.titleMedium, maxLines = 1)
        Text(
            "${doc.pageCount} pg · ${formatFileSize(doc.sizeBytes)} · Sheet ${sheetIndex + 1}/$totalSheets · ${(zoom * 100).toInt()}%",
            style = MaterialTheme.typography.bodySmall
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clipToBounds()
                .background(Color(0xFF0A1120))
                .pointerInput(Unit) {
                    detectTransformGestures { _, _, gestureZoom, _ ->
                        zoom = (zoom * gestureZoom).coerceIn(0.5f, 3f)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            when {
                isLoading && previewBitmap == null -> CircularProgressIndicator()
                renderError != null -> Text(renderError ?: "Error", color = MaterialTheme.colorScheme.error)
                previewBitmap != null -> {
                    val img = previewBitmap!!.asImageBitmap()
                    Image(
                        bitmap = img,
                        contentDescription = "Rendered page preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(12.dp)
                            .graphicsLayer(scaleX = zoom, scaleY = zoom)
                    )
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { if (sheetIndex > 0) sheetIndex-- }, enabled = sheetIndex > 0) { Text("Prev") }
            OutlinedButton(onClick = { if (sheetIndex + 1 < totalSheets) sheetIndex++ }, enabled = sheetIndex + 1 < totalSheets) { Text("Next") }
            OutlinedButton(onClick = { zoom = (zoom - 0.25f).coerceAtLeast(0.5f) }) { Text("-") }
            OutlinedButton(onClick = { zoom = (zoom + 0.25f).coerceAtMost(3f) }) { Text("+") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = onOpenSettings, modifier = Modifier.weight(1f)) { Text("Settings") }
            Button(onClick = onPrintNow, modifier = Modifier.weight(1f)) { Text("Add to Print Queue") }
        }
    }
}
