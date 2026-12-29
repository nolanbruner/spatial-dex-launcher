# Quickstart: M5 Phase 1 desktop shell

## Build / install

```powershell
cd android
.\gradlew.bat :app:assembleHardwareDebug
& "E:\Android\Sdk\platform-tools\adb.exe" install -r app\build\outputs\apk\hardware\debug\app-hardware-debug.apk
```

## Hardware check

1. Connect VITURE, cancel DeX, open Spatial DeX.
2. Phone shows the desktop home: search, shortcuts, full app grid, bottom toolbar.
3. Glasses show the same desktop panel over the spatial background.
4. Search for an app, launch it, confirm it appears on the panel.
5. Toolbar **Home** returns to the desktop; **Recenter** still works.
6. Trackpad / BT mouse can move the cursor on the desktop home.
