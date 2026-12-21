package com.spatialdex.launcher.device.usb

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbManager
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class UsbGlassesMonitor(
    private val context: Context,
) {
    interface Listener {
        fun onDeviceAttached(device: UsbDevice)
        fun onDeviceDetached(device: UsbDevice)
        fun onPermissionGranted(device: UsbDevice, connection: UsbDeviceConnection)
        fun onPermissionDenied(device: UsbDevice)
    }

    private val usbManager = context.getSystemService(Context.USB_SERVICE) as UsbManager
    private var listener: Listener? = null

    private val _attached = MutableStateFlow(false)
    val usbAttached: StateFlow<Boolean> = _attached.asStateFlow()

    private val permissionReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            if (ACTION_USB_PERMISSION != intent.action) return
            val device = intent.getParcelableDevice() ?: return
            if (intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)) {
                val conn = usbManager.openDevice(device)
                if (conn != null) listener?.onPermissionGranted(device, conn)
            } else {
                listener?.onPermissionDenied(device)
            }
        }
    }

    private val attachReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            val device = intent.getParcelableDevice() ?: return
            when (intent.action) {
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
                    if (isVitureDevice(device)) {
                        _attached.value = true
                        listener?.onDeviceAttached(device)
                    }
                }
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    if (isVitureDevice(device)) {
                        _attached.value = false
                        listener?.onDeviceDetached(device)
                    }
                }
            }
        }
    }

    fun setListener(l: Listener) {
        listener = l
    }

    fun start() {
        val permFilter = IntentFilter(ACTION_USB_PERMISSION)
        val attachFilter = IntentFilter().apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(permissionReceiver, permFilter, Context.RECEIVER_NOT_EXPORTED)
            context.registerReceiver(attachReceiver, attachFilter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            context.registerReceiver(permissionReceiver, permFilter)
            @Suppress("UnspecifiedRegisterReceiverFlag")
            context.registerReceiver(attachReceiver, attachFilter)
        }
        refreshAttached()
    }

    fun stop() {
        runCatching { context.unregisterReceiver(permissionReceiver) }
        runCatching { context.unregisterReceiver(attachReceiver) }
    }

    fun refreshAttached() {
        val any = usbManager.deviceList.values.any { isVitureDevice(it) }
        _attached.value = any
    }

    fun findVitureDevice(): UsbDevice? =
        usbManager.deviceList.values.firstOrNull { isVitureDevice(it) }

    fun requestPermission(device: UsbDevice) {
        if (usbManager.hasPermission(device)) {
            usbManager.openDevice(device)?.let { listener?.onPermissionGranted(device, it) }
            return
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        val intent = PendingIntent.getBroadcast(
            context,
            0,
            Intent(ACTION_USB_PERMISSION).setPackage(context.packageName),
            flags,
        )
        usbManager.requestPermission(device, intent)
    }

    private fun Intent.getParcelableDevice(): UsbDevice? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            getParcelableExtra(UsbManager.EXTRA_DEVICE)
        }

    companion object {
        private const val ACTION_USB_PERMISSION = "com.spatialdex.launcher.USB_PERMISSION"
        const val VITURE_VID = 0x35CA

        private val KNOWN_PIDS = setOf(
            0x1011, 0x1013, 0x1015, 0x1017, 0x1019, 0x101B, 0x101D,
            0x1101, 0x1104, 0x1121, 0x1131, 0x1141, 0x1151,
            0x1201, 0x1211, 0x1221, 0x1301,
        )

        fun isVitureDevice(device: UsbDevice): Boolean =
            device.vendorId == VITURE_VID && device.productId in KNOWN_PIDS
    }
}