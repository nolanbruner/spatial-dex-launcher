# Implementation Plan: M3 VirtualDisplay Panel

**Branch**: `003-vr-desktop-prep` | **Date**: 2026-12-23

## Summary

Extend the M2 OES panel into a generic external-texture slot. Create `:privilege` for VirtualDisplay + Shizuku gateway. Phone app picker launches one activity onto the VirtualDisplay feeding Filament. Material XR tokens on the controller.

## Constitution mapping

| Principle | How |
|-----------|-----|
| III Filament | App pixels on existing curved panel entity |
| IV Zero-copy | VirtualDisplay → Surface → `ExternalPanelSurface` OES |
| VI Privilege | `PrivilegeGateway` / `AppSurfaceSession` in `:privilege` only |
| VII MTP | Presentation frame loop unchanged; no IMU starvation |

## Architecture

```mermaid
flowchart TB
  Phone[Compose_Controller]
  Session[SpatialSession]
  Pres[SpatialPresentation]
  Filament[FilamentScene_ExternalPanelSurface]
  Priv[privilege_module]
  VD[VirtualDisplay]
  App[Foreign_Activity]

  Phone --> Session
  Session --> Pres
  Pres --> Filament
  Session --> Priv
  Priv --> VD
  VD --> Filament
  Phone -->|launch_displayId| App
  App --> VD
```

## Module layout

| Path | Role |
|------|------|
| [`android/privilege/`](../../android/privilege/) | Gateway, catalog, AppSurfaceSession, InputInjector stub, MultiPanelManager |
| [`ExternalPanelSurface.kt`](../../android/app/src/main/java/com/spatialdex/launcher/spatial/ExternalPanelSurface.kt) | Shared OES slot |
| [`SpatialSession.kt`](../../android/app/src/main/java/com/spatialdex/launcher/spatial/SpatialSession.kt) | activateAppPanel / launchAppOnPanel |
| [`ControllerScreen.kt`](../../android/app/src/main/java/com/spatialdex/launcher/ui/controller/ControllerScreen.kt) | Desktop section + XR targets |

## Implementation status

Scaffold **done** on branch. Remaining for M3 exit: hardware sign-off (SC-001–003), fix any launch failures on S23, optional allowlist for first apps.

## Test / quickstart

See [quickstart.md](./quickstart.md).
