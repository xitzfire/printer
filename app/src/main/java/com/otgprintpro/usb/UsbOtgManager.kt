package com.otgprintpro.usb

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.IOException

data class UsbPrinterState(
    val status: UsbConnectionStatus = UsbConnectionStatus.DISCONNECTED,
    val deviceName: String? = null,
    val vendorId: Int? = null,
    val productId: Int? = null,
    val manufacturerName: String? = null,
    val productName: String? = null,
    val deviceIdReport: Ieee1284Report? = null,
    val statusMessage: String = "No USB printer detected. Attach Canon iR3225 via OTG cable.",
    val lastError: String? = null
)

enum class UsbConnectionStatus {
    DISCONNECTED,
    DEVICE_FOUND,
    PERMISSION_REQUESTED,
    CONNECTED_COMPATIBLE,
    CONNECTED_INCOMPATIBLE,
    ERROR
}

class UsbOtgManager(private val context: Context) {
    private val usbManager = context.getSystemService(Context.USB_SERVICE) as UsbManager
    private val actionPermission = "${context.packageName}.USB_PERMISSION"

    private val _state = MutableStateFlow(UsbPrinterState())
    val state: StateFlow<UsbPrinterState> = _state.asStateFlow()

    private var connection: UsbDeviceConnection? = null
    private var claimedInterface: UsbInterface? = null
    private var endpointOut: UsbEndpoint? = null
    private var endpointIn: UsbEndpoint? = null
    private var connectedDevice: UsbDevice? = null

    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            when (intent.action) {
                actionPermission -> {
                    val device = extractDevice(intent)
                    val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                    if (granted && device != null) {
                        openAndVerifyDevice(device)
                    } else {
                        _state.value = _state.value.copy(
                            status = UsbConnectionStatus.ERROR,
                            lastError = "USB permission denied by user.",
                            statusMessage = "Tap Reconnect to grant USB access."
                        )
                    }
                }
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> scanAndConnect()
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    val detached = extractDevice(intent)
                    if (detached == null || detached.deviceName == connectedDevice?.deviceName) {
                        disconnect("USB cable disconnected.")
                    }
                }
            }
        }
    }

    fun register() {
        val filter = IntentFilter().apply {
            addAction(actionPermission)
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(usbReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            context.registerReceiver(usbReceiver, filter)
        }
        scanAndConnect()
    }

    fun unregister() {
        runCatching { context.unregisterReceiver(usbReceiver) }
        disconnect("Manager stopped.")
    }

    fun scanAndConnect() {
        val printerDevice = usbManager.deviceList.values.firstOrNull { isPrinterCandidate(it) }
        if (printerDevice == null) {
            disconnect("No USB Printing Class device found. Check OTG adapter and printer power.")
            return
        }

        if (usbManager.hasPermission(printerDevice)) {
            openAndVerifyDevice(printerDevice)
        } else {
            _state.value = UsbPrinterState(
                status = UsbConnectionStatus.PERMISSION_REQUESTED,
                deviceName = printerDevice.deviceName,
                vendorId = printerDevice.vendorId,
                productId = printerDevice.productId,
                manufacturerName = printerDevice.manufacturerName,
                productName = printerDevice.productName,
                statusMessage = "Requesting Android USB Host permission..."
            )
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
            val permissionIntent = Intent(actionPermission).setPackage(context.packageName)
            val pending = PendingIntent.getBroadcast(context, 0, permissionIntent, flags)
            usbManager.requestPermission(printerDevice, pending)
        }
    }

    private fun isPrinterCandidate(device: UsbDevice): Boolean {
        for (i in 0 until device.interfaceCount) {
            val intf = device.getInterface(i)
            if (intf.interfaceClass == PrinterCompatibilityRegistry.USB_CLASS_PRINTER &&
                intf.interfaceSubclass == PrinterCompatibilityRegistry.USB_SUBCLASS_PRINTER
            ) {
                return true
            }
        }
        return false
    }

    private fun openAndVerifyDevice(device: UsbDevice) {
        val printerIntf = (0 until device.interfaceCount)
            .map { device.getInterface(it) }
            .firstOrNull {
                it.interfaceClass == PrinterCompatibilityRegistry.USB_CLASS_PRINTER &&
                    it.interfaceSubclass == PrinterCompatibilityRegistry.USB_SUBCLASS_PRINTER
            } ?: run {
            _state.value = _state.value.copy(
                status = UsbConnectionStatus.ERROR,
                lastError = "No USB Printer Class (0x07/0x01) interface exposed.",
                statusMessage = "Verify printer USB controller mode."
            )
            return
        }

        val conn = usbManager.openDevice(device) ?: run {
            _state.value = _state.value.copy(
                status = UsbConnectionStatus.ERROR,
                lastError = "Unable to open UsbDeviceConnection.",
                statusMessage = "Reconnect OTG cable and retry."
            )
            return
        }

        if (!conn.claimInterface(printerIntf, true)) {
            conn.close()
            _state.value = _state.value.copy(
                status = UsbConnectionStatus.ERROR,
                lastError = "Failed to claim USB Printer interface.",
                statusMessage = "Close other printing apps and reconnect."
            )
            return
        }

        var outEp: UsbEndpoint? = null
        var inEp: UsbEndpoint? = null
        for (i in 0 until printerIntf.endpointCount) {
            val ep = printerIntf.getEndpoint(i)
            if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                if (ep.direction == UsbConstants.USB_DIR_OUT) outEp = ep
                if (ep.direction == UsbConstants.USB_DIR_IN) inEp = ep
            }
        }

        if (outEp == null) {
            conn.releaseInterface(printerIntf)
            conn.close()
            _state.value = _state.value.copy(
                status = UsbConnectionStatus.ERROR,
                lastError = "Bulk OUT endpoint missing on printer interface.",
                statusMessage = "Incompatible USB descriptor."
            )
            return
        }

        connection = conn
        claimedInterface = printerIntf
        endpointOut = outEp
        endpointIn = inEp
        connectedDevice = device

        val rawId = readIeee1284DeviceId(conn, printerIntf.id)
        val report = rawId?.let { Ieee1284Parser.parse(it) }

        val compatible = report?.isCompatible == true
        _state.value = UsbPrinterState(
            status = if (compatible) UsbConnectionStatus.CONNECTED_COMPATIBLE else UsbConnectionStatus.CONNECTED_INCOMPATIBLE,
            deviceName = device.deviceName,
            vendorId = device.vendorId,
            productId = device.productId,
            manufacturerName = device.manufacturerName,
            productName = device.productName,
            deviceIdReport = report,
            statusMessage = report?.verdictTitle ?: "Connected, but IEEE 1284 Device ID returned empty.",
            lastError = if (compatible) null else report?.verdictDetail ?: "Could not verify printer PDL license."
        )
    }

    /** USB Printer Class GET_DEVICE_ID request (bmRequestType = 0xA1, bRequest = 0x00). */
    private fun readIeee1284DeviceId(conn: UsbDeviceConnection, interfaceId: Int): String? {
        val buffer = ByteArray(1024)
        val read = conn.controlTransfer(
            0xA1, // Class | Interface | Device-to-Host
            0x00, // GET_DEVICE_ID
            0,    // Config index
            interfaceId shl 8,
            buffer,
            buffer.size,
            3000
        )
        if (read <= 2) return null
        val declaredLen = ((buffer[0].toInt() and 0xFF) shl 8) or (buffer[1].toInt() and 0xFF)
        val payloadLen = minOf(read - 2, maxOf(0, declaredLen - 2))
        return if (payloadLen > 0) String(buffer, 2, payloadLen, Charsets.US_ASCII) else null
    }

    /** Queries USB Printer Class GET_PORT_STATUS (0xA1 / 0x01). */
    fun readPortStatus(): Int {
        val conn = connection ?: return -1
        val intf = claimedInterface ?: return -1
        val buf = ByteArray(1)
        val read = conn.controlTransfer(0xA1, 0x01, 0, intf.id, buf, 1, 2000)
        return if (read == 1) buf[0].toInt() and 0xFF else -1
    }

    @Throws(IOException::class)
    fun writeBulk(
        data: ByteArray,
        isCancelled: () -> Boolean = { false },
        onProgress: (sentBytes: Int, totalBytes: Int) -> Unit
    ) {
        val conn = connection ?: throw IOException("No active USB printer connection.")
        val outEp = endpointOut ?: throw IOException("USB Bulk OUT endpoint unavailable.")
        val chunkSize = minOf(16384, maxOf(outEp.maxPacketSize * 16, 4096))

        var offset = 0
        while (offset < data.size) {
            if (isCancelled()) {
                sendAbortReset()
                return
            }
            val length = minOf(chunkSize, data.size - offset)
            val chunk = if (offset == 0 && length == data.size) data else data.copyOfRange(offset, offset + length)
            val transferred = conn.bulkTransfer(outEp, chunk, chunk.size, 15000)
            if (transferred < 0) {
                throw IOException("USB bulkTransfer failed at byte $offset (code $transferred). Check cable or paper/toner state.")
            }
            offset += transferred
            onProgress(offset, data.size)
        }
    }

    /** Sends a safe PCL reset + PJL EOJ marker when aborting an in-flight print job. */
    fun sendAbortReset() {
        val conn = connection ?: return
        val outEp = endpointOut ?: return
        val abortBytes = "\u001BE\u001B%-12345X@PJL EOJ\r\n\u001B%-12345X".toByteArray(Charsets.US_ASCII)
        runCatching { conn.bulkTransfer(outEp, abortBytes, abortBytes.size, 3000) }
    }

    fun disconnect(reason: String = "Disconnected.") {
        claimedInterface?.let { runCatching { connection?.releaseInterface(it) } }
        runCatching { connection?.close() }
        connection = null
        claimedInterface = null
        endpointOut = null
        endpointIn = null
        connectedDevice = null
        _state.value = UsbPrinterState(status = UsbConnectionStatus.DISCONNECTED, statusMessage = reason)
    }

    private fun extractDevice(intent: Intent): UsbDevice? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
        }
}
