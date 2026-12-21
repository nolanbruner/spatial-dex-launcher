# Quickstart: Milestone 1 validation

Prove the foundation vertical slice on **Galaxy S23 + VITURE Pro 2** (or mock flavor on S23 alone).

## Prerequisites

- Windows dev machine with `ANDROID_HOME=E:\Android\Sdk`, `GRADLE_USER_HOME=E:\GradleCache`
- `JAVA_HOME` pointing at JDK 17+ (e.g. Microsoft OpenJDK 17 at `C:\Program Files\Microsoft\jdk-17.0.21.103-hotspot`)
- Android NDK **27.2.12479018** (must match `ndkVersion` in `android/app/build.gradle.kts`):

```powershell
$env:ANDROID_HOME = "E:\Android\Sdk"
& "$env:ANDROID_HOME\cmdline-tools\latest\bin\sdkmanager.bat" "ndk;27.2.12479018" "platforms;android-35" "build-tools;35.0.0"
```

Confirm `E:\Android\Sdk\ndk\27.2.12479018\source.properties` exists before building.
- Physical S23 with USB debugging; **no emulator**
- VITURE **C SDK** installed locally (not the 1.0.7 AAR alone):
  - `include/viture_glasses_provider.h`, `include/viture_device.h`, …
  - `android/arm64-v8a/libglasses.so`
- `local.properties` (gitignored):

```properties
sdk.dir=E\:\\Android\\Sdk
viture.sdk.dir=E\:\\VitureGen2Sdk
```

## Build

From repository root (once `android/` module exists):

```powershell
$env:ANDROID_HOME = "E:\Android\Sdk"
$env:GRADLE_USER_HOME = "E:\GradleCache"
cd android
.\gradlew :app:assembleHardwareDebug :app:assembleMockImuDebug
```

Install hardware build:

```powershell
adb install -r app\build\outputs\apk\hardware\debug\app-hardware-debug.apk
```

## Scenario A — Phone controller (P2)

1. Launch **Spatial DeX Launcher** on the phone display.
2. Confirm dark Material 3 controller shows connection status, roll/pitch/yaw, Recenter, brightness 0–8.
3. Without glasses: status shows disconnected; UI remains responsive.

**Pass**: All controls visible; no crash.

## Scenario B — Live head tracking (P1)

1. Connect VITURE Pro 2 via USB; grant USB permission when prompted.
2. Confirm connection status **Connected**; telemetry updates smoothly (≥10 Hz visible).
3. Put spatial view on glasses display (Presentation should start when secondary display appears).
4. Observe dark studio + curved panel; rotate head — panel stays world-locked.
5. Tap **Recenter View** — forward view resets within ~500 ms.
6. Move brightness slider — glasses brightness changes within ~2 s.

**Pass**: Spec SC-001–SC-004 and P1/P2 acceptance scenarios.

## Scenario C — Mock IMU (P3)

1. Install mock flavor: `app-mockImu-debug.apk`.
2. Launch without glasses attached.
3. Run 5 minutes: curved panel animates from synthetic pose; Recenter resets motion baseline.

**Pass**: SC-005 (no crash, continuous motion).

## Diagnostics

- Log tag filter: `VitureJni`, `SpatialPresentation`, `Filament`
- Verify IMU thread priority attempt logged after `get_thread_id` (tids listed)
- On USB detach: no native crash; status returns disconnected

## Hardware sign-off (T047 / T048)

Record results on device (not automatable in CI):

| Scenario | Date | Device | Pass? | Notes |
|----------|------|--------|-------|-------|
| A – Controller | | S23 | [ ] | |
| B – Live tracking | | S23 + Pro 2 | [ ] | SC-001–SC-004 |
| C – Mock IMU | | S23 | [ ] | SC-005 |

## References

- API sequence: [research.md](./research.md)
- JNI contract: [contracts/jni-glasses-bridge.md](./contracts/jni-glasses-bridge.md)