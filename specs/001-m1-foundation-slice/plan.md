# Implementation Plan: Milestone 1 Foundation Vertical Slice

**Branch**: `001-m1-foundation-slice` | **Date**: 2026-12-19 | **Spec**: [spec.md](./spec.md)

**Input**: Feature specification from `/specs/001-m1-foundation-slice/spec.md`

## Summary

Deliver a single Android app vertical slice: **Material 3 Compose controller** on the S23 primary display and a **Filament 3DoF scene** (dark studio + curved panel) on the **VITURE Pro 2 external display** via `Presentation`. Head pose comes from **VITURE Gen2 C SDK** (`libglasses.so`) over USB Host (`VID 0x35CA`) using the Android **`fileDescriptor`** create path, with **120 Hz pose mode**, **IMU thread priority elevation** via `xr_device_provider_get_thread_id`, brightness **0–8**, recenter, and a **`mockImu` Gradle flavor** for hardware-free rendering checks. JNI C++ bridges Kotlin to the vendor API; Gradle/CMake target **arm64-v8a only** with SDK caches on **E:**.

## Technical Context

**Language/Version**: Kotlin 2.x (app), C++17 (JNI shim), AGP 8.x  
**Primary Dependencies**: Jetpack Compose Material 3, Google Filament Android (`filament-android`, `filament-utils-android`), AndroidX Lifecycle/ViewModel, VITURE `libglasses.so` (vendor)  
**Storage**: N/A (no persistence M1)  
**Testing**: Manual on S23 + Pro 2 per [quickstart.md](./quickstart.md); mock flavor smoke  
**Target Platform**: Samsung Galaxy S23, Android 13+; VITURE Pro 2 secondary display  
**Project Type**: Native Android mobile app (greenfield `android/` module)  
**Performance Goals**: ~120 Hz IMU pose delivery (Pro 2 pose mode MEDIUM); Filament render matched to glasses display refresh; recenter < 500 ms; telemetry ≥ 10 Hz on phone UI  
**Constraints**: arm64-v8a only; `ANDROID_HOME=E:\Android\Sdk`, `GRADLE_USER_HOME=E:\GradleCache`; no emulator acceptance; Principle IV (zero-copy) N/A for M1 placeholder panel  
**Scale/Scope**: One activity, one Presentation, one JNI bridge, no Shizuku/ExoPlayer/virtual apps

## Constitution Check

*GATE: Passed (pre-research). Re-checked post Phase 1 design.*

| Principle | M1 compliance |
|-----------|----------------|
| I 3DoF spatial workspace | Filament camera/panel driven by IMU pose only |
| II Compose Material 3 HUD | Phone controller is Compose dark theme |
| III Filament 3D | Studio + curved mesh on Presentation surface |
| IV Zero-copy media | Out of scope M1 (solid placeholder panel); no violating capture path |
| V JNI + libglasses arm64 | `viture_jni` + imported `libglasses.so`, abiFilters arm64-v8a |
| VI Privilege boundary | No Shizuku/input injection in M1 |
| VII IMU thread priority | `get_thread_id` + native elev after `start()` |
| Platform E: / no emulator | Documented in quickstart + gradle setup |

**Post-design**: No unjustified violations. Complexity table empty.

## Project Structure

### Documentation (this feature)

```text
specs/001-m1-foundation-slice/
├── plan.md
├── research.md
├── data-model.md
├── quickstart.md
├── contracts/
│   ├── jni-glasses-bridge.md
│   └── presentation-spatial-ui.md
└── tasks.md             # /speckit-tasks
```

### Source Code (repository root — to be created in implement phase)

```text
android/
├── settings.gradle.kts
├── gradle.properties          # E: cache hints, android.useAndroidX=true
├── local.properties.example   # sdk.dir, viture.sdk.dir
├── app/
│   ├── build.gradle.kts       # flavors: hardware, mockImu; ndk arm64-only
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── java/com/spatialdex/launcher/
│       │   │   ├── MainActivity.kt
│       │   │   ├── ui/controller/ControllerScreen.kt
│       │   │   ├── ui/controller/ControllerViewModel.kt
│       │   │   ├── spatial/SpatialPresentation.kt
│       │   │   ├── spatial/FilamentScene.kt
│       │   │   ├── device/usb/UsbGlassesMonitor.kt
│       │   │   └── device/viture/VitureGlassesBridge.kt
│       │   ├── cpp/
│       │   │   ├── CMakeLists.txt
│       │   │   ├── viture_jni_bridge.cpp
│       │   │   ├── pose_snapshot.h
│       │   │   ├── thread_priority.cpp
│       │   │   └── mock_imu.cpp          # mockImu flavor only
│       │   ├── include/                  # gitignored — copy from viture.sdk.dir/include
│       │   └── jniLibs/arm64-v8a/        # gitignored — libglasses.so
│       ├── hardware/                     # optional manifest placeholders
│       └── mockImu/                      # BuildConfig USE_MOCK_IMU true
├── build.gradle.kts
└── gradle/wrapper/
```

**Structure Decision**: Single `:app` module with product flavors separates live SDK vs mock IMU without duplicating UI/render code. Vendor SDK headers/binaries stay gitignored under `app/src/main/include` and `jniLibs` per VITURE Android layout (see [research.md](./research.md)).

## Implementation phases

### Phase A — Gradle / CMake bootstrap

1. Create `android/` multi-project skeleton; set `ndkVersion`, `compileSdk`, `minSdk` ≥ 26 (USB + Presentation).
2. `defaultConfig.ndk.abiFilters += "arm64-v8a"`.
3. Read `viture.sdk.dir` from `local.properties`; fail configuration with clear message if missing (hardware flavor).
4. **CMake** (`app/src/main/cpp/CMakeLists.txt`):
   - `add_library(glasses SHARED IMPORTED)` → `${VITURE_SDK}/android/arm64-v8a/libglasses.so`
   - `add_library(viture_jni SHARED viture_jni_bridge.cpp thread_priority.cpp)`
   - `target_include_directories` → `${VITURE_SDK}/include`
   - `target_link_libraries(viture_jni glasses android log)`
   - `mockImu` flavor adds `-DUSE_MOCK_IMU=1` and links `mock_imu.cpp` instead of `glasses` (or weak stub).
5. Dependencies: Compose BOM, Material3, Filament Android artifacts (pinned versions in libs.versions.toml).
6. Document env: `GRADLE_USER_HOME`, `ANDROID_HOME` in `gradle.properties` comments.

### Phase B — USB + JNI device layer

1. `UsbGlassesMonitor`: attach/detach `BroadcastReceiver`, request permission `PendingIntent`, filter `0x35CA`, dedupe by PID.
2. Open connection → pass `(productId, fd)` to `VitureGlassesBridge.create`.
3. Implement lifecycle in native code exactly as [research.md](./research.md) sequence.
4. `register_imu_pose_callback` → atomic `PoseSnapshot` (euler + quat + timestamp).
5. After `start()`, call `xr_device_provider_get_thread_id` → `elevate_viture_threads`.
6. `open_imu(VITURE_IMU_MODE_POSE, VITURE_IMU_FREQUENCY_MEDIUM)` after capability check.
7. Brightness/get/set; optional `register_state_callback` for hardware button sync.
8. Teardown on detach: `close_imu` → `stop` → `shutdown` → `destroy` → `connection.close()`.

### Phase C — Compose controller (phone)

1. Dark M3 theme; single `ControllerScreen`.
2. Collect `StateFlow<GlassesConnection>`, `HeadPoseSnapshot`, brightness.
3. Slider `steps = 8`; Recenter triggers reference frame + `nativeRecenterDof`.
4. ViewModel uses `viewModelScope` + `collectAsState`; never block on native calls.

### Phase D — Presentation + Filament (glasses)

1. `DisplayManager.getDisplays(DISPLAY_CATEGORY_PRESENTATION)` (or appropriate category for Pro 2) — select non-default display.
2. `SpatialPresentation` with Filament `Engine`, `Renderer`, `SwapChain` from surface.
3. Load glTF or procedural curved quad; dark skybox/IBL (Filament utils).
4. Each frame: read pose snapshot → apply view reference → update camera/panel transform.
5. Handle `onDisplayRemoved` → dismiss presentation safely.

### Phase E — Mock IMU flavor

1. `mockImu` flavor: `BuildConfig.USE_MOCK_IMU = true`; skip USB requirement for pose.
2. `MockImuSource` thread @ 120 Hz feeding same snapshot layout.
3. Presentation may use phone as only display if no secondary display — show inline warning on controller (edge case).

### Phase F — Validation

Execute [quickstart.md](./quickstart.md); record SC-001–SC-006 sign-off on hardware.

## Complexity Tracking

> No constitution violations requiring justification.

| Violation | Why Needed | Simpler Alternative Rejected Because |
|-----------|------------|-------------------------------------|
| — | — | — |

## Artifact index

| File | Purpose |
|------|---------|
| [research.md](./research.md) | SDK inspection, exact C API calls, `E:\VitureGen2Sdk` (v2.4.3) |
| [data-model.md](./data-model.md) | Runtime entities and state |
| [contracts/jni-glasses-bridge.md](./contracts/jni-glasses-bridge.md) | Kotlin ↔ native ↔ libglasses |
| [contracts/presentation-spatial-ui.md](./contracts/presentation-spatial-ui.md) | UI/display lifecycle |
| [quickstart.md](./quickstart.md) | Build & manual test scenarios |