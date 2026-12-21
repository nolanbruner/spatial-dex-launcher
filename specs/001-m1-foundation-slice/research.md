# Research: Milestone 1 Foundation Slice

**Date**: 2026-12-19  
**Sources**: `E:\VitureGen2Sdk` (verified on disk), legacy `E:\VitureSdk`, [VITURE Glasses SDK documentation](https://www.viture.com/developer/glasses-sdk/glasses), project constitution v1.0.0

## SDK inventory on `E:\VitureGen2Sdk` (active)

| Path | Finding |
|------|---------|
| `include/viture_glasses_provider.h` | `xr_device_provider_create(pid, file_descriptor)` (Android), lifecycle, `xr_device_provider_get_thread_id` |
| `include/viture_device.h` | `register_imu_pose_callback`, `open_imu`, `close_imu` |
| `include/viture_protocol_public.h` | `set_brightness_level`, `get_brightness_level`, `native_recenter_dof` |
| `android/arm64-v8a/libglasses.so` | Prebuilt Gen2 library (**use this ABI only**) |
| `android/arm64-v8a/libusb-1.0.so`, `libcloud_protocol.so`, `libcarina_vio.so` | Packaged deps; Carina VIO not needed for Pro 2 M1 |
| `include/viture_version.h` | SDK **2.4.3** (`VITURE_VERSION_*`) |
| `demo/glasses-demo-android.apk`, `demo-source/glasses-demo-android-src.zip` | Reference implementation |

**Decision**: Point `viture.sdk.dir` at `E:\VitureGen2Sdk` in `local.properties` (already set). Gradle/CMake import `libglasses.so` from `android/arm64-v8a/` and headers from `include/` — no copy into the repo required if paths stay stable.

**Rationale**: On-disk layout matches the official Android integration guide; headers confirm the exact M1 API surface.

## Legacy `E:\VitureSdk` (superseded)

| Artifact | Finding |
|----------|---------|
| `aar/VITURE-SDK-1.0.7.aar` | Legacy **Java/AAR** + `libsdk.so` |
| `VITURESensorDemo/` | `ArManager` / `onImu` byte buffer (roll/pitch/yaw @ 0/4/8) |

Retain only for historical USB/IMU layout comparison — **do not** link for M1.

---

## Gen2 C API lifecycle (USB file descriptor)

**Decision**: Follow VITURE documented order on Android with `UsbDeviceConnection.getFileDescriptor()`.

```c
// Android-only create (viture_glasses_provider.h)
XRDeviceProviderHandle h = xr_device_provider_create(product_id, file_descriptor);
// NULL => permission denied, invalid PID, or fd unusable

xr_device_provider_register_imu_pose_callback(h, on_pose);  // before open_imu

int rc = xr_device_provider_initialize(h, NULL, NULL);
rc = xr_device_provider_start(h);

// After start — thread IDs for priority elevation
int tids[VITURE_THREAD_ID_COUNT];  // 4 slots, unused = -1
xr_device_provider_get_thread_id(h, tids);

xr_device_provider_open_imu(h, VITURE_IMU_MODE_POSE, imu_frequency);

// Shutdown
xr_device_provider_close_imu(h, VITURE_IMU_MODE_POSE);
xr_device_provider_stop(h);
xr_device_provider_shutdown(h);
xr_device_provider_destroy(h);
```

**Kotlin/USB discovery**:

1. `UsbManager` enumerate; filter `vendorId == 0x35CA`.
2. `xr_device_provider_is_product_id_valid(pid)` before connect.
3. `UsbManager.openDevice(device)` → `connection.fileDescriptor`.
4. Pass `device.productId` + fd into JNI `create(pid, fd)`.
5. On detach: `closeImu` → `stop` → `shutdown` → `destroy`; then `UsbDeviceConnection.close()`.

**Rationale**: Android cannot open VITURE USB from native code without the Java-granted fd (official SDK guide).

**Legacy sample note** (`FullscreenActivity.java`): `ArManager.init()` hides `init_fd` / libusb inside `libsdk.so`; Gen2 C API makes the fd boundary explicit.

---

## Gen2 IMU pose callbacks

**Decision**: Use **pose mode** with quaternion-friendly layout for Filament; expose roll/pitch/yaw on Compose for telemetry.

| Item | Value |
|------|-------|
| Register | `xr_device_provider_register_imu_pose_callback(handle, VitureImuPoseCallback)` |
| Callback type | `void (*)(float* data, uint64_t timestamp)` |
| Layout | `data[0..2]` roll, pitch, yaw; `data[3..6]` qw, qx, qy, qz (NWU: X north, Y west, Z up) |
| Enable stream | `xr_device_provider_open_imu(handle, VITURE_IMU_MODE_POSE, freq)` |
| Disable | `xr_device_provider_close_imu(handle, VITURE_IMU_MODE_POSE)` |

**Pro 2 frequency choice**:

**Decision**: Prefer `VITURE_IMU_FREQUENCY_MEDIUM` (**120 Hz**) for pose mode on Pro 2.

**Rationale**: Official docs state Pro 2 pose mode supports up to MEDIUM (≤120 Hz) while raw mode allows higher rates; aligns with constitution ~120 Hz M2P target without unsupported `VITURE_IMU_FREQUENCY_HIGH` (500 Hz) in pose mode.

**Validation**: Call `xr_device_provider_is_product_support_imu_frequency(handle, VITURE_IMU_MODE_POSE, VITURE_IMU_FREQUENCY_MEDIUM)` before `open_imu`.

**Alternatives considered**: `VITURE_IMU_FREQUENCY_HIGH` — rejected for Pro 2 pose per product capability matrix.

**Pose → render thread**: IMU callback runs on SDK internal thread; copy pose into a lock-free atomic snapshot (or `std::atomic` + aligned struct) consumed by Filament `onFrame` — do not call JNI or heavy work inside callback.

---

## IMU reader thread priority elevation

**Decision**: After `xr_device_provider_start()`, call `xr_device_provider_get_thread_id()` and raise priority for each returned tid ≠ `-1` from native JNI bootstrap.

**Planned native approach** (Android):

```cpp
#include <sys/resource.h>
#include <unistd.h>

void elevate_viture_threads(const int tids[VITURE_THREAD_ID_COUNT]) {
    for (int i = 0; i < VITURE_THREAD_ID_COUNT; ++i) {
        if (tids[i] <= 0) continue;
        // Prefer FIFO within sdk thread if permitted
        struct sched_param sp = { .sched_priority = sched_get_priority_max(SCHED_FIFO) };
        if (sched_setscheduler(tids[i], SCHED_FIFO, &sp) != 0) {
            setpriority(PRIO_PROCESS, tids[i], -10);  // fallback nice
        }
    }
}
```

**Rationale**: Constitution Principle VII mandates elevated USB IMU reader priority; `get_thread_id` is the vendor-supported discovery mechanism.

**Alternatives considered**: `Process.setThreadPriority` from Kotlin without tids — rejected (cannot target SDK internal reader).

**Risk**: Raising scheduling class for non-app threads may require privileges; log `errno` and document best-effort in quickstart. Re-test on S23 after SDK updates.

---

## Brightness control (0–8)

**Decision**: Map Compose slider 0–8 directly to:

```c
int current = xr_device_provider_get_brightness_level(handle);
int rc = xr_device_provider_set_brightness_level(handle, level);  // Pro 2 range [0, 8]
```

Optional state sync: `xr_device_provider_register_state_callback(handle, GlassStateCallback)` with `glass_state_id == VITURE_CALLBACK_ID_BRIGHTNESS`.

**Rationale**: Official device table lists Viture Pro 2 brightness range [0, 8], matching spec FR-008.

**Alternatives considered**: MCU HID commands from reverse-engineered protocol — rejected for M1 (use supported SDK API).

---

## Recenter view

**Decision**: M1 uses **native DOF recenter** for Gen2:

```c
xr_device_provider_native_recenter_dof(handle);
```

Additionally maintain an app-side **view reference offset** (yaw/pitch delta applied in Filament) so the phone “Recenter View” matches user expectation even when native recenter is asynchronous over USB.

**Rationale**: Spec FR-007; Gen2 glasses support `xr_device_provider_native_recenter_dof` when native DoF is supported (`xr_device_provider_is_product_support_native_dof`).

**Alternatives considered**: Software-only offset without vendor recenter — acceptable as supplement but not sole path on Pro 2.

---

## Presentation + Filament on glasses display

**Decision**: `DisplayManager` → select secondary display → `Presentation` hosting a `SurfaceView` (or `TextureView`) whose surface drives Filament `Engine` swap chain for the external display.

**Rationale**: FR-002; keeps phone Compose UI on primary display, spatial scene on VITURE display path.

**Alternatives considered**: Single-activity fullscreen on phone — rejected (does not exercise glasses display).

---

## Compile-time mock IMU

**Decision**: Gradle product flavor `hardware` (default) vs `mockImu` setting `BuildConfig.USE_MOCK_IMU=true`; CMake `-DUSE_MOCK_IMU=1` excludes live `libglasses` link optional or stubs JNI device layer.

Mock module generates sinusoidal roll/pitch/yaw on a dedicated thread at 120 Hz into the same pose snapshot struct as live SDK.

**Rationale**: FR-009; enables Filament/Presentation verification without USB.

---

## Build environment (Windows, E: caches)

| Variable | Path |
|----------|------|
| `ANDROID_HOME` | `E:\Android\Sdk` |
| `GRADLE_USER_HOME` | `E:\GradleCache` |

**Decision**: Repo `gradle.properties` documents paths; `local.properties` sets `sdk.dir=E\:\\Android\\Sdk` and `viture.sdk.dir=E\:\\VitureGen2Sdk` (must contain `include/` and `android/arm64-v8a/libglasses.so`). See repo `local.properties.example`.

**NDK**: Pin `ndkVersion` in app module (e.g. `27.x` per VITURE Android guide); **abiFilters** `arm64-v8a` only.

**Rationale**: Constitution platform constraints; zero emulator images.

---

## Legacy `E:\VitureSdk` Java API crosswalk (informational)

| Legacy (1.0.7) | Gen2 C equivalent |
|----------------|-------------------|
| `ArManager.init()` / USB in Java | `xr_device_provider_create(pid, fd)` |
| `registerCallback` / `onImu(ts, byte[])` | `register_imu_pose_callback` + float layout |
| `setImuOn(true)` | `open_imu(POSE, freq)` |
| `Constants.IMU_FREQUENCE_120` | `VITURE_IMU_FREQUENCY_MEDIUM` |
| (no brightness in sample) | `set_brightness_level` / `get_brightness_level` |