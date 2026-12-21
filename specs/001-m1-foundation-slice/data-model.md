# Data Model: Milestone 1

Logical entities for the foundation slice (runtime Kotlin/native types mirror these names).

## GlassesConnection

| Field | Type | Notes |
|-------|------|-------|
| `usbAttached` | Boolean | VID 0x35CA device present |
| `permissionGranted` | Boolean | User granted USB permission |
| `productId` | Int? | From `UsbDevice`; validated via SDK |
| `sdkHandleAlive` | Boolean | Native provider created + initialized |
| `displayAvailable` | Boolean | Secondary display for Presentation |
| `connectionPhase` | Enum | `Disconnected`, `AwaitingPermission`, `Opening`, `Ready`, `Error` |

**Transitions**: USB attach → permission → open fd → native `create`/`initialize`/`start` → `Ready`. Detach forces `Disconnected` and native teardown.

## HeadPoseSnapshot

| Field | Type | Notes |
|-------|------|-------|
| `rollDeg` | Float | NWU euler from SDK pose callback |
| `pitchDeg` | Float | |
| `yawDeg` | Float | |
| `qw`, `qx`, `qy`, `qz` | Float | Optional; preferred for Filament camera |
| `timestampNs` | Long | Device timebase from callback |
| `source` | Enum | `LiveSdk`, `Mock`, `Stale` |

**Validation**: NaN/Inf discarded; `Stale` if no update > 100 ms while connected.

## ViewReferenceFrame

| Field | Type | Notes |
|-------|------|-------|
| `offsetYawDeg` | Float | Applied after SDK pose for world-lock |
| `offsetPitchDeg` | Float | |
| `offsetRollDeg` | Float | Usually 0 for recenter |

**Rules**: Recenter sets offsets so current head pose maps to identity forward; does not mutate raw SDK calibration permanently unless native recenter invoked.

## BrightnessLevel

| Field | Type | Notes |
|-------|------|-------|
| `level` | Int | UI + SDK range 0–8 (Pro 2) |
| `pending` | Boolean | Optimistic UI while USB command in flight |

## SpatialSceneState

| Field | Type | Notes |
|-------|------|-------|
| `presentationActive` | Boolean | Glasses display showing scene |
| `filamentReady` | Boolean | Engine + swap chain valid |
| `panelTransform` | 4×4 matrix | Curved screen in world space |
| `lastFrameNs` | Long | Render loop timing |

## Relationships

```text
GlassesConnection 1 ── * HeadPoseSnapshot (stream)
ViewReferenceFrame 1 ── 1 HeadPoseSnapshot (derived display pose)
GlassesConnection 1 ── 1 BrightnessLevel
SpatialSceneState 1 ── 1 derived pose (reference ⊕ snapshot)
```