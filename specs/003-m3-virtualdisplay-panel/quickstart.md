# Quickstart: M3 VirtualDisplay Panel

## Build / install

```powershell
cd android
.\gradlew.bat :app:assembleHardwareDebug
& "E:\Android\Sdk\platform-tools\adb.exe" install -r app\build\outputs\apk\hardware\debug\app-hardware-debug.apk
```

## Hardware (P1) — 3D

1. S23 + Pro 2, DeX **off**, cancel DeX prompt.
2. Launch Spatial DeX; confirm HDMI display id; **3D panel** on; **Recenter**.
3. Install/start **Shizuku**, tap **Grant Shizuku** until `ShizukuGranted`.
4. Under **Desktop**, tap **Settings** (or Chrome).
5. Pass: app UI on curved panel (LTR text); head turn world-locks; Recenter works.
6. **Load sample clip** → Play: video replaces app without crash.
7. Unplug USB: no crash; reconnect recovers.

## Hardware — 2D Desktop

1. Toggle **3D panel** **off** (2D fullscreen Presentation).
2. With Shizuku granted, tap **Settings** under Desktop.
3. Pass: Settings fills the glasses HDMI surface (no Filament); trackpad ready for M4.
4. Toggle **3D** back on: curved panel returns; re-launch Settings if needed.

## Diagnostics

```powershell
& "E:\Android\Sdk\platform-tools\adb.exe" logcat -s SpatialSession FilamentScene VideoPresentation2D AppSurfaceSession PrivilegeGateway InputInjector
```
