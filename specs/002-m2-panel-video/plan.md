# Implementation Plan: M2 Panel Video (Zero-Copy OES)

**Branch**: `002-m2-panel-video` | **Date**: 2026-12-23 | **Spec**: [spec.md](./spec.md)

**Input**: Feature specification from `/specs/002-m2-panel-video/spec.md`

## Summary

Extend the M1 vertical slice so the **curved Filament panel** shows **H.264 video** from a **bundled MP4**, decoded by **Media3 ExoPlayer** and composited via **SurfaceTexture → external OES** into a dedicated Filament material. **Play/pause** and status live on the **Compose controller**; **3DoF**, USB/VITURE, brightness, recenter, **`mockImu`**, and **Presentation** lifecycle stay unchanged. No Shizuku or VirtualDisplay in this milestone.

## Technical Context

**Language/Version**: Kotlin 2.x (app), C++17 (JNI unchanged), AGP 8.x  
**Primary Dependencies**: Media3 ExoPlayer, Jetpack Compose Material 3, Filament 1.56 (`filament-android`, `filament-utils-android`), M1 stack (`libglasses.so`, Filament scene)  
**Storage**: Bundled `res/raw` sample MP4 only (no persistence)  
**Testing**: Manual per [quickstart.md](./quickstart.md); mock flavor 5-minute soak  
**Target Platform**: Samsung Galaxy S23, Android 13+; VITURE Pro 2 secondary display  
**Project Type**: Native Android mobile app (`android/` single module)  
**Performance Goals**: Smooth 60 s playback (SC-001); play/pause UI → glasses &lt;200 ms (SC-003); no unbounded memory over 5 min loop (SC-005); IMU thread priority unchanged from M1  
**Constraints**: arm64-v8a; Principle IV OES-only steady state; `ANDROID_HOME` / `GRADLE_USER_HOME` on E:; presentation teardown on pause/background (M1)  
**Scale/Scope**: One sample source, one panel material mode, transport controls only—no app grid or streaming

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-checked post Phase 1 design.*

| Principle | M2 compliance |
|-----------|----------------|
| I 3DoF spatial workspace | Head pose still drives camera; video is texture on world-locked panel |
| II Compose Material 3 HUD | Play/pause + playback state on controller only |
| III Filament 3D | Video on existing curved mesh; OES material via Filament `Stream` |
| IV Zero-copy media | ExoPlayer → `Surface` → `SurfaceTexture` → `SAMPLER_EXTERNAL`; no ImageReader steady state |
| V JNI + libglasses arm64 | No change to JNI surface for M2 |
| VI Privilege boundary | No Shizuku / VirtualDisplay (FR-007) |
| VII IMU thread priority | ExoPlayer on separate handler thread; `updateTexImage` on render thread only |

**Post-design**: All NEEDS CLARIFICATION resolved in [research.md](./research.md). No unjustified violations; complexity table empty.

## Project Structure

### Documentation (this feature)

```text
specs/002-m2-panel-video/
├── plan.md              # This file
├── research.md
├── data-model.md
├── quickstart.md
├── contracts/
│   ├── media-panel-playback.md
│   └── filament-oes-panel.md
└── tasks.md             # /speckit-tasks
```

### Source Code (repository root — delta on M1)

```text
android/
├── gradle/libs.versions.toml    # + media3 exoplayer version
├── app/
│   ├── build.gradle.kts         # implementation media3-exoplayer
│   └── src/main/
│       ├── res/raw/
│       │   └── spatial_m2_sample.mp4
│       ├── assets/materials/
│       │   └── video_panel.filamat
│       ├── materials/
│       │   └── video_panel.mat
│       └── java/com/spatialdex/launcher/
│           ├── media/
│           │   ├── PanelVideoPlayer.kt
│           │   └── PanelVideoSource.kt
│           ├── spatial/
│           │   ├── FilamentScene.kt      # OES mode + updateTexImage
│           │   └── SpatialSession.kt     # pause/resume player with lifecycle
│           └── ui/controller/
│               ├── ControllerScreen.kt   # transport + MediaPlaybackState
│               └── ControllerViewModel.kt
```

**Structure Decision**: Reuse single `:app` module and M1 packages; add `media/` for ExoPlayer isolation. Filament changes stay in `FilamentScene`; contracts document thread boundaries ([contracts/media-panel-playback.md](./contracts/media-panel-playback.md), [contracts/filament-oes-panel.md](./contracts/filament-oes-panel.md)).

## Implementation phases

### Phase A — Dependencies & assets

1. Add Media3 ExoPlayer to `libs.versions.toml` and `app/build.gradle.kts`.
2. Add bundled `spatial_m2_sample.mp4` (H.264/AAC, ≤720p, short loop).
3. Author `video_panel.mat`; compile `video_panel.filamat` into assets (see quickstart).

### Phase B — PanelVideoPlayer

1. Implement [PanelVideoPlayer](./contracts/media-panel-playback.md) on `HandlerThread`.
2. Expose `StateFlow<MediaPlaybackState>`; default source `PanelVideoSource` from `R.raw`.
3. `attachSurface` / `release` hooks for Filament lifecycle; loop sample on `STATE_ENDED` for soak tests.

### Phase C — Filament OES integration

1. On scene init (video mode): create `SurfaceTexture`, `Stream`, external `Texture`, load `video_panel` material on panel entity.
2. Each `onFrame`: `updateTexImage`, UV transform, then existing `HeadPoseCamera` + render.
3. Teardown order per [filament-oes-panel.md](./contracts/filament-oes-panel.md).
4. Optional compile-time or runtime flag to keep M1 blue placeholder until first `play()` (minimize risk).

### Phase D — Session & controller wiring

1. `SpatialSession`: pause player on presentation dismiss; re-attach surface when `FilamentScene` recreates after display hot-swap.
2. `ControllerViewModel` + `ControllerScreen`: play/pause, show `MediaPlaybackState` and errors.
3. Recenter: unchanged native call; must not stop player (US1).

### Phase E — Validation

Execute [quickstart.md](./quickstart.md); sign off SC-001–SC-005 and M1 3DoF regression (SC-002).

## Complexity Tracking

| Violation | Why Needed | Simpler Alternative Rejected Because |
|-----------|------------|-------------------------------------|
| — | — | — |

## Artifact index

| File | Purpose |
|------|---------|
| [research.md](./research.md) | ExoPlayer + Filament OES decisions |
| [data-model.md](./data-model.md) | `MediaPlaybackState`, `OesVideoSurface` |
| [contracts/media-panel-playback.md](./contracts/media-panel-playback.md) | Kotlin playback API |
| [contracts/filament-oes-panel.md](./contracts/filament-oes-panel.md) | Material and GL lifecycle |
| [quickstart.md](./quickstart.md) | Build & manual test scenarios |