# Quickstart: M4 Input Injection

## Prereq

M3 Desktop working with **ShizukuGranted** and `slots=1/2` (3D or 2D).

## Check

1. Open Settings on the panel.
2. Drag / tap the phone **Trackpad**.
3. Pass: pointer actions reach the VirtualDisplay (`InputInjector` log + UI response).
4. Revoke Shizuku: trackpad still safe (logs only, no crash).

## Diagnostics

```powershell
& "E:\Android\Sdk\platform-tools\adb.exe" logcat -s InputInjector PrivilegeGateway MultiPanelManager
```
