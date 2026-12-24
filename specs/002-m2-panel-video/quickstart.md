# Quickstart: M2 Panel Video

Prerequisites: M1 hardware path working ([001 quickstart](../001-m1-foundation-slice/quickstart.md)), Filament `matc` on PATH or documented prebuilt `.filamat` in repo.

## Build

```powershell
cd android
$env:ANDROID_HOME = "E:\Android\Sdk"
$env:GRADLE_USER_HOME = "E:\GradleCache"
.\gradlew.bat :app:assembleHardwareDebug :app:assembleMockImuDebug
```

Install hardware APK on S23; connect VITURE Pro 2 (DeX off, cancel DeX prompt).

## Scenario A — Video on glasses (P1)

1. Launch Spatial DeX; confirm controller shows USB ready and HDMI display id.
2. Tap **Play** (transport control); within 2 s, glasses curved panel shows **moving video** (not solid blue).
3. Rotate head; panel stays world-locked (same as M1 arc test).
4. Tap **Recenter** while playing; view resets without crash; video continues.
5. Tap **Pause**; motion freezes on panel.

**Pass**: SC-001, SC-002, SC-003 from [spec.md](./spec.md).

## Scenario B — Phone-only controls (P2)

1. With video playing, use only phone screen (do not touch glasses).
2. Pause and play from controller; observe glasses within ~200 ms.

## Scenario C — Mock IMU (P3)

1. Install `app-mockImu-debug.apk`.
2. Start sample playback; run 5 minutes (loop enabled).
3. Confirm no crash; pose line updates; video visible if secondary display present.

## Scenario D — HDMI churn

1. During playback, trigger display reconnect (unplug/replug glasses USB once).
2. App must not crash; user can tap play again after session recovers.

## Diagnostics

```powershell
adb logcat -s SpatialPresentation PanelVideoPlayer FilamentScene
adb exec-out screencap -d <hdmi_display_id> -p > glasses.png
adb shell dumpsys meminfo com.spatialdex.launcher
```

## Dev: compile OES material (once per mat change)

```powershell
# Filament v1.56.0 matc (from filament-v1.56.0-windows.tgz bin/matc.exe)
matc -o android/app/src/main/assets/materials/video_panel.filamat android/app/src/main/materials/video_panel.mat
```

Prebuilt `video_panel.filamat` is committed; re-run `matc` only after editing `video_panel.mat`.

## Sign-off checklist

| Scenario | Device | Pass |
|----------|--------|------|
| A Video + 3DoF | S23 + Pro 2 | [ ] |
| C Mock 5 min | S23 | [ ] |