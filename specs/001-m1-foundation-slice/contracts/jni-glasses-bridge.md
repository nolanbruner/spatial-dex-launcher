# Contract: JNI Glasses Bridge

Kotlin package: `com.spatialdex.launcher.device.viture`  
Native library: `libviture_jni.so` (C++17) linking imported `libglasses.so`

## Threading

| Call site | Thread |
|-----------|--------|
| JNI entrypoints from Kotlin | Main or background dispatcher; never Filament render thread |
| `VitureImuPoseCallback` | SDK internal — copy pose only |
| Filament `onFrame` | Presentation render thread — read atomic pose snapshot |
| USB detach handlers | Main |

## Kotlin facade (`VitureGlassesBridge`)

```kotlin
object VitureGlassesBridge {
    fun nativeInit(logLevel: Int): Int
    fun create(productId: Int, fd: Int): Boolean
    fun initialize(): Int
    fun start(): Int
    fun elevateImuThreadPriority(): Int  // wraps get_thread_id + sched_setpriority
    fun registerPoseListener(listener: (HeadPoseSnapshot) -> Unit)
    fun openImuPoseStream(frequency: Int): Int
    fun closeImuPoseStream(): Int
    fun getBrightness(): Int
    fun setBrightness(level: Int): Int
    fun nativeRecenterDof(): Int
    fun stop(): Int
    fun shutdown(): Int
    fun destroy()
}
```

`HeadPoseSnapshot` fields: `rollDeg`, `pitchDeg`, `yawDeg`, `qw`, `qx`, `qy`, `qz`, `timestampNs`.

## Native error codes

Map `VITURE_GLASSES_*` negatives to Kotlin `VitureResult` sealed class (`Success`, `ErrorCode(Int)`, `InvalidState`).

Lifecycle: calling any method except `destroy` when handle is null returns `InvalidState`.

## C++ mapping

| Kotlin | C API |
|--------|-------|
| `create(pid, fd)` | `xr_device_provider_create(pid, fd)` |
| `initialize()` | `xr_device_provider_initialize(h, NULL, NULL)` |
| `start()` | `xr_device_provider_start(h)` |
| `elevateImuThreadPriority()` | `xr_device_provider_get_thread_id(h, tids)` + platform elev |
| `openImuPoseStream(MEDIUM)` | `register_imu_pose_callback` (once) + `open_imu(POSE, MEDIUM)` |
| `closeImuPoseStream()` | `close_imu(POSE)` |
| `getBrightness()` | `get_brightness_level(h)` |
| `setBrightness(n)` | `set_brightness_level(h, n)` |
| `nativeRecenterDof()` | `xr_device_provider_native_recenter_dof(h)` |
| `stop/shutdown/destroy` | matching `xr_device_provider_*` |

## Mock build (`USE_MOCK_IMU`)

Same Kotlin API; native implementation omits `libglasses` linkage and feeds `MockImuSource` into the same pose snapshot buffer.

## USB ownership

- Kotlin owns `UsbDeviceConnection`; native must **not** close fd.
- `destroy()` must run before `connection.close()`.