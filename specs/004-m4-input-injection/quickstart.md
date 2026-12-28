# Quickstart: M4 Input Injection

## Prereq

M3 Desktop working with **ShizukuGranted** and `slots=1/2` (3D or 2D).

## Build / install

```powershell
cd android
.\gradlew.bat :app:assembleHardwareDebug
& "E:\Android\Sdk\platform-tools\adb.exe" install -r app\build\outputs\apk\hardware\debug\app-hardware-debug.apk
```

## Hardware check

1. Open Settings (or Chrome) on the panel.
2. Confirm controller shows `inject=… path=Binder` (or `Shell`) while dragging the trackpad — not `LoggedOnly`.
3. Drag / tap: UI under the pointer responds on the VirtualDisplay.
4. Prefer **Binder** path (lower latency); Shell is automatic fallback.
5. Revoke Shizuku: trackpad stays safe (`path=LoggedOnly`, no crash).

## Diagnostics

```powershell
& "E:\Android\Sdk\platform-tools\adb.exe" logcat -s InputInjector PrivilegeGateway MultiPanelManager
```
