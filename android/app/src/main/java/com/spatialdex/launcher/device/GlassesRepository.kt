package com.spatialdex.launcher.device

import android.content.Context
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.util.Log
import com.spatialdex.launcher.BuildConfig
import com.spatialdex.launcher.domain.BrightnessLevel
import com.spatialdex.launcher.domain.ConnectionPhase
import com.spatialdex.launcher.domain.GlassesConnection
import com.spatialdex.launcher.domain.HeadPoseSnapshot
import com.spatialdex.launcher.domain.PoseSource
import com.spatialdex.launcher.device.usb.UsbGlassesMonitor
import com.spatialdex.launcher.device.viture.VitureGlassesBridge
import com.spatialdex.launcher.device.viture.VitureResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class GlassesRepository(
    context: Context,
    private val scope: CoroutineScope,
) : UsbGlassesMonitor.Listener {

    private val usb = UsbGlassesMonitor(context.applicationContext)
    private var usbConnection: UsbDeviceConnection? = null
    private var poseJob: Job? = null
    private var lastPoseFreshNanos = 0L
    private var lastPoseFingerprint = ""
    private var usbStarted = false
    private var teardownJob: Job? = null
    private var detachDebounceJob: Job? = null
    private val imuLock = Any()
    private var imuGeneration = 0
    private var lastLoggedPoseSource: PoseSource? = null

    private val _connection = MutableStateFlow(GlassesConnection())
    val connection: StateFlow<GlassesConnection> = _connection.asStateFlow()

    private val _pose = MutableStateFlow(HeadPoseSnapshot.Stale)
    val pose: StateFlow<HeadPoseSnapshot> = _pose.asStateFlow()

    private val _brightness = MutableStateFlow(BrightnessLevel())
    val brightness: StateFlow<BrightnessLevel> = _brightness.asStateFlow()

    private val useMock = BuildConfig.USE_MOCK_IMU

    fun start() {
        if (useMock) {
            if (_connection.value.sdkHandleAlive) return
            startMockSession()
            return
        }
        usb.setListener(this)
        if (!usbStarted) {
            usb.start()
            usbStarted = true
        }
        usb.refreshAttached()
        updateConnection { it.copy(usbAttached = usb.usbAttached.value) }
        // Idempotent while the SDK handle is actually alive / opening.
        if (_connection.value.sdkHandleAlive ||
            _connection.value.connectionPhase == ConnectionPhase.Opening
        ) {
            return
        }
        // Recover after false USB detach (BT mouse / hub re-enumerate) or cold start.
        usb.findVitureDevice()?.let { onDeviceAttached(it) }
    }

    fun stop() {
        poseJob?.cancel()
        teardownSdk()
        if (usbStarted) {
            usb.stop()
            usbStarted = false
        }
    }

    /**
     * Activity pause: keep the IMU stream while the glasses SDK is alive.
     * USB attach recreates can pause this Activity before the Presentation is
     * showing; closing IMU here races a later resume and kills head tracking.
     */
    fun pauseImuForActivity() {
        if (_connection.value.sdkHandleAlive || _connection.value.usbAttached) {
            Log.i(TAG, "pauseImu skipped — glasses session still attached")
            return
        }
        poseJob?.cancel()
        poseJob = null
        lastPoseFingerprint = ""
        lastPoseFreshNanos = 0L
        val gen = synchronized(imuLock) { ++imuGeneration }
        scope.launch(Dispatchers.IO) {
            synchronized(imuLock) {
                if (gen != imuGeneration) return@launch
                VitureGlassesBridge.closeImuPoseStream()
            }
        }
    }

    /** Activity resume: reopen IMU and polling when session is ready. */
    fun resumeImuForActivity() {
        if (!_connection.value.isReady && !_connection.value.sdkHandleAlive) return
        val gen = synchronized(imuLock) { ++imuGeneration }
        scope.launch(Dispatchers.IO) {
            synchronized(imuLock) {
                if (gen != imuGeneration) return@launch
                if (!useMock) VitureGlassesBridge.openImuPoseStream()
            }
            startPosePolling()
        }
    }

    fun setDisplayAvailable(available: Boolean) {
        updateConnection { it.copy(displayAvailable = available) }
    }

    fun requestUsbPermission() {
        usb.findVitureDevice()?.let { usb.requestPermission(it) }
    }

    fun setBrightness(level: Int) {
        val clamped = level.coerceIn(0, 8)
        _brightness.value = BrightnessLevel(clamped, pending = true)
        scope.launch(Dispatchers.IO) {
            VitureGlassesBridge.setBrightness(clamped)
            _brightness.value = BrightnessLevel(clamped, pending = false)
        }
    }

    fun refreshBrightness() {
        scope.launch(Dispatchers.IO) {
            val b = VitureGlassesBridge.getBrightness()
            if (b >= 0) _brightness.value = BrightnessLevel(b.coerceIn(0, 8))
        }
    }

    fun recenterDof() {
        scope.launch(Dispatchers.IO) { VitureGlassesBridge.recenterDof() }
    }

    override fun onDeviceAttached(device: UsbDevice) {
        detachDebounceJob?.cancel()
        detachDebounceJob = null
        if (_connection.value.sdkHandleAlive &&
            _connection.value.productId == device.productId
        ) {
            updateConnection { it.copy(usbAttached = true) }
            return
        }
        updateConnection {
            it.copy(
                usbAttached = true,
                productId = device.productId,
                connectionPhase = ConnectionPhase.AwaitingPermission,
            )
        }
        usb.requestPermission(device)
    }

    override fun onDeviceDetached(device: UsbDevice) {
        // BT mice / USB hubs often re-enumerate and emit a brief DETACHED for the glasses.
        // Debounce before tearing the SDK down so the session survives.
        detachDebounceJob?.cancel()
        detachDebounceJob =
            scope.launch(Dispatchers.IO) {
                delay(1_500)
                val stillGone = usb.findVitureDevice() == null
                if (!stillGone) {
                    usb.refreshAttached()
                    updateConnection { it.copy(usbAttached = true) }
                    if (!_connection.value.sdkHandleAlive) {
                        usb.findVitureDevice()?.let { onDeviceAttached(it) }
                    }
                    return@launch
                }
                teardownSdk()
                updateConnection {
                    GlassesConnection(
                        usbAttached = false,
                        connectionPhase = ConnectionPhase.Disconnected,
                        displayAvailable = it.displayAvailable,
                    )
                }
                _pose.value = HeadPoseSnapshot.Stale
            }
    }

    override fun onPermissionGranted(device: UsbDevice, conn: UsbDeviceConnection) {
        if (_connection.value.sdkHandleAlive) {
            // Already open — keep existing handle (avoid Pure virtual destroy race).
            conn.close()
            return
        }
        usbConnection = conn
        updateConnection {
            it.copy(permissionGranted = true, connectionPhase = ConnectionPhase.Opening)
        }
        scope.launch(Dispatchers.IO) { openSdk(device, conn) }
    }

    override fun onPermissionDenied(device: UsbDevice) {
        updateConnection { it.copy(connectionPhase = ConnectionPhase.Error, permissionGranted = false) }
    }

    private suspend fun openSdk(device: UsbDevice, conn: UsbDeviceConnection) {
        // Finish any in-flight teardown before creating a new handle.
        teardownJob?.join()
        teardownJob = null
        val fd = conn.fileDescriptor
        if (!VitureGlassesBridge.create(device.productId, fd)) {
            updateConnection { it.copy(connectionPhase = ConnectionPhase.Error) }
            return
        }
        if (VitureGlassesBridge.initialize() !is VitureResult.Success) {
            updateConnection { it.copy(connectionPhase = ConnectionPhase.Error) }
            return
        }
        if (VitureGlassesBridge.start() !is VitureResult.Success) {
            updateConnection { it.copy(connectionPhase = ConnectionPhase.Error) }
            return
        }
        VitureGlassesBridge.elevateImuThreadPriority()
        VitureGlassesBridge.openImuPoseStream()
        refreshBrightness()
        updateConnection {
            it.copy(sdkHandleAlive = true, connectionPhase = ConnectionPhase.Ready)
        }
        startPosePolling()
    }

    private fun startMockSession() {
        updateConnection {
            it.copy(
                sdkHandleAlive = true,
                connectionPhase = ConnectionPhase.Ready,
                usbAttached = false,
                permissionGranted = false,
            )
        }
        VitureGlassesBridge.create(0, 0)
        VitureGlassesBridge.start()
        startPosePolling()
    }

    private fun startPosePolling() {
        poseJob?.cancel()
        poseJob = scope.launch(Dispatchers.Default) {
            while (isActive) {
                val raw = VitureGlassesBridge.readPose(useMock)
                if (raw.source == PoseSource.Stale) {
                    publishPose(raw)
                    delay(8)
                    continue
                }
                val now = System.nanoTime()
                val fingerprint =
                    "${raw.rollDeg},${raw.pitchDeg},${raw.yawDeg},${raw.timestampNs}"
                if (fingerprint != lastPoseFingerprint) {
                    lastPoseFingerprint = fingerprint
                    lastPoseFreshNanos = now
                }
                val staleMs = (now - lastPoseFreshNanos) / 1_000_000
                val snapshot =
                    if (_connection.value.isReady && staleMs > 100 && !useMock) {
                        raw.copy(source = PoseSource.Stale)
                    } else {
                        raw
                    }
                publishPose(snapshot)
                delay(8)
            }
        }
    }

    private fun publishPose(snapshot: HeadPoseSnapshot) {
        _pose.value = snapshot
        if (snapshot.source != lastLoggedPoseSource) {
            lastLoggedPoseSource = snapshot.source
            Log.i(
                TAG,
                "pose source=${snapshot.source} r=${snapshot.rollDeg} " +
                    "p=${snapshot.pitchDeg} y=${snapshot.yawDeg}",
            )
        }
    }

    private fun teardownSdk() {
        poseJob?.cancel()
        poseJob = null
        synchronized(imuLock) { ++imuGeneration }
        lastLoggedPoseSource = null
        updateConnection {
            it.copy(sdkHandleAlive = false, permissionGranted = false, connectionPhase = ConnectionPhase.Disconnected)
        }
        val existing = teardownJob
        teardownJob =
            scope.launch(Dispatchers.IO) {
                existing?.join()
                VitureGlassesBridge.closeImuPoseStream()
                VitureGlassesBridge.stop()
                VitureGlassesBridge.shutdown()
                VitureGlassesBridge.destroy()
                usbConnection?.close()
                usbConnection = null
            }
    }

    private inline fun updateConnection(transform: (GlassesConnection) -> GlassesConnection) {
        _connection.value = transform(_connection.value)
    }

    companion object {
        private const val TAG = "GlassesRepository"
    }
}