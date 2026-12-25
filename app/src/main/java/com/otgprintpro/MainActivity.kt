package com.otgprintpro

import android.Manifest
import android.content.Intent
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.otgprintpro.ui.MainViewModel
import com.otgprintpro.ui.screens.*
import com.otgprintpro.ui.theme.OtgPrintProTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val vm: MainViewModel = viewModel()
            val usb by vm.usbState.collectAsState()
            val history by vm.history.collectAsState()
            val queueItems by vm.queueItems.collectAsState()
            val settings by vm.settings.collectAsState()
            val selectedDoc by vm.selectedDoc.collectAsState()
            val recentDocs by vm.recentDocs.collectAsState()
            var darkTheme by remember { mutableStateOf(true) }
            var tab by remember { mutableIntStateOf(0) }
            var showHistory by remember { mutableStateOf(false) }

            val notifLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { /* Foreground service still runs even if user declines optional notification banner */ }

            LaunchedEffect(Unit) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }

            val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                uri?.let { vm.selectDocument(it, "document.pdf", true); tab = 1; showHistory = false }
            }
            val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                uri?.let { vm.selectDocument(it, "photo.jpg", false); tab = 1; showHistory = false }
            }

            val navItems = listOf(
                Triple("Home", Icons.Rounded.Home, 0),
                Triple("Preview", Icons.Rounded.Description, 1),
                Triple("Settings", Icons.Rounded.Tune, 2),
                Triple("Queue", Icons.Rounded.Print, 3),
                Triple("USB", Icons.Rounded.Usb, 4)
            )

            OtgPrintProTheme(darkTheme = darkTheme) {
                Scaffold(
                    bottomBar = {
                        NavigationBar {
                            navItems.forEach { (title, icon, idx) ->
                                NavigationBarItem(
                                    selected = tab == idx,
                                    onClick = { tab = idx; showHistory = false },
                                    icon = { Icon(icon, contentDescription = title) },
                                    label = { Text(title) }
                                )
                            }
                        }
                    }
                ) { padding ->
                    Surface(Modifier.padding(padding)) {
                        when (tab) {
                            0 -> HomeDashboardScreen(
                                usbState = usb,
                                recentDocs = recentDocs,
                                recentJobs = history,
                                darkTheme = darkTheme,
                                onToggleTheme = { darkTheme = !darkTheme },
                                onConnectClick = { vm.usbManager.scanAndConnect(); tab = 4 },
                                onPickPdfClick = { pdfPicker.launch(arrayOf("application/pdf")) },
                                onPickPhotoClick = { photoPicker.launch(arrayOf("image/jpeg", "image/png")) },
                                onOpenRecentDoc = { doc -> vm.reopenDocument(doc); tab = 1 },
                                onOpenQueueClick = { tab = 3; showHistory = false },
                                onOpenHistoryClick = { tab = 3; showHistory = true }
                            )
                            1 -> DocumentPreviewScreen(
                                doc = selectedDoc,
                                settings = settings,
                                renderSheet = vm::renderPreviewSheet,
                                onPickPdf = { pdfPicker.launch(arrayOf("application/pdf")) },
                                onPickPhoto = { photoPicker.launch(arrayOf("image/jpeg", "image/png")) },
                                onOpenSettings = { tab = 2 },
                                onPrintNow = { vm.enqueueCurrentPrint(); tab = 3; showHistory = false }
                            )
                            2 -> PrintSettingsScreen(settings, usbState = usb, onUpdate = vm::updateSettings)
                            3 -> if (showHistory) {
                                PrintHistoryScreen(
                                    jobs = history,
                                    onBackToQueue = { showHistory = false },
                                    onClear = vm::clearHistory
                                )
                            } else {
                                PrintQueueScreen(
                                    queueItems = queueItems,
                                    onCancelJob = vm::cancelQueueJob,
                                    onRetryJob = vm::retryQueueJob,
                                    onClearFinished = vm::clearFinishedQueue,
                                    onOpenHistory = { showHistory = true }
                                )
                            }
                            else -> PrinterConnectionScreen(usb, onReconnect = { vm.usbManager.scanAndConnect() })
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == UsbManager.ACTION_USB_DEVICE_ATTACHED) {
            val vm = ViewModelProvider(this)[MainViewModel::class.java]
            vm.usbManager.scanAndConnect()
        }
    }
}
