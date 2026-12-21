# Contract: Spatial Presentation UI

## Phone primary display

- Single activity; root composable `ControllerScreen` (Material 3 dark).
- State hoisted in `ControllerViewModel` from `GlassesRepository` (USB + JNI) and `SpatialSession` (presentation lifecycle).

### Controller bindings

| UI control | Action |
|------------|--------|
| Connection chip | Read-only `GlassesConnection.connectionPhase` |
| Roll / pitch / yaw text | Latest `HeadPoseSnapshot` (live or mock) |
| Recenter View | `ViewReferenceFrame.reset()` + `VitureGlassesBridge.nativeRecenterDof()` |
| Brightness slider 0–8 | Debounced `setBrightness`; initial `getBrightness` on connect |

## Secondary display (VITURE)

- `SpatialPresentation(display, theme)` shown when `displayAvailable`.
- Hosts `FilamentSurfaceView` implementing `Display.FrameCallback` or Choreographer-driven loop.
- Scene: dark IBL/skybox + one curved quad mesh (Filament `RenderableManager`).

### Pose application

Display rotation = `inverse(referenceQuaternion * headQuaternion)` applied to camera or parent transform so panel appears world-locked (3DoF).

## Lifecycle

```text
onStart → register USB receiver
onResume → register pose listener; try show Presentation
onPause → dismiss Presentation; close IMU
onStop → unregister USB
onDestroy → JNI destroy; release Filament
```

USB detach while Presentation visible → dismiss + user-visible disconnected state on phone.