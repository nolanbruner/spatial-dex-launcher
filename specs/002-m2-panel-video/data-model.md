# Data Model: M2 Panel Video

Logical entities for the video-on-panel milestone. Kotlin types should mirror these names under `com.spatialdex.launcher`.

## MediaPlaybackState

| Field | Type | Notes |
|-------|------|-------|
| `phase` | Enum | `Idle`, `Buffering`, `Playing`, `Paused`, `Ended`, `Error` |
| `title` | String | User-visible label e.g. "Sample clip" |
| `positionMs` | Long | Current playback position (optional UI) |
| `durationMs` | Long | Known duration; 0 if unknown |
| `errorMessage` | String? | Set when `phase == Error` |

**Transitions**:

- `Idle` → `Buffering` → `Playing` on successful `play()`
- `Playing` ↔ `Paused` via transport
- `*` → `Ended` when ExoPlayer `STATE_ENDED`
- `*` → `Error` on `Player.Listener.onPlayerError`
- `Error` → `Idle` on `stop()` / user retry

**Rules**: UI updates from this model only; never block IMU or Filament threads waiting on ExoPlayer.

## PanelVideoSource

| Field | Type | Notes |
|-------|------|-------|
| `uri` | Android `Uri` | `android.resource://…/raw/spatial_m2_sample` for default |
| `kind` | Enum | `BundledRaw` (M2); `ContentUri` reserved |

**Validation**: Bundled source MUST exist at build time; invalid URI → `MediaPlaybackState.Error`.

## OesVideoSurface (logical bridge)

| Field | Type | Notes |
|-------|------|-------|
| `surfaceTexture` | `SurfaceTexture` | Consumer for ExoPlayer |
| `surface` | `Surface` | Passed to `ExoPlayer.setVideoSurface` |
| `filamentStream` | Filament `Stream` | Bound to external texture |
| `filamentTexture` | Filament `Texture` | `SAMPLER_EXTERNAL` |
| `ready` | Boolean | True after first valid frame / surface dimensions known |

**Lifecycle**: Created when `FilamentScene` attaches video mode; released before `Engine.destroy()`.

## SpatialSceneState (extended from M1)

Extend existing `SpatialSceneState`:

| Field | Type | Notes |
|-------|------|-------|
| `panelMode` | Enum | `PlaceholderSolid` (M1 blue), `VideoOes` (M2) |

Optional `playback` mirror on `SpatialSceneState` is deferred; controller observes `PanelVideoPlayer` / `MediaPlaybackState` directly.

## Relationships

```text
ControllerViewModel ──observes──► MediaPlaybackState
PanelVideoPlayer ──owns──► PanelVideoSource, OesVideoSurface
FilamentScene ──reads──► OesVideoSurface each frame
SpatialSession ──coordinates──► presentation lifecycle + pause/resume player
GlassesConnection (M1) unchanged
HeadPoseSnapshot (M1) unchanged — camera still world-locked during video
```

## Constitution alignment

- No new JNI entities (Principle V unchanged).
- No Shizuku / VirtualDisplay entities (FR-007).