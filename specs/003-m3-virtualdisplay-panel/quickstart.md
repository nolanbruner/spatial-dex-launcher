# Quickstart: M3 VirtualDisplay Panel

## Build / install

```powershell
cd android
.\gradlew.bat :app:assembleHardwareDebug
adb install -r app\build\outputs\apk\hardware\debug\app-hardware-debug.apk
```

## Hardware (P1)

1. S23 + Pro 2, DeX **off**, cancel DeX prompt.
2. Launch Spatial DeX; confirm HDMI display id; **3D panel** on; **Recenter**.
3. Optional: install/start **Shizuku**, tap **Grant Shizuku** on controller.
4. Under **Desktop**, tap **Settings** (or Chrome).
5. Pass: app UI on curved panel; head turn world-locks; Recenter works.
6. **Load sample clip** → Play: video replaces app without crash.
7. Unplug USB: no crash; reconnect recovers.

## Diagnostics

```powershell
adb logcat -s SpatialSession FilamentScene AppSurfaceSession PrivilegeGateway
```
