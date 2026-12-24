---
description: "Task list for Milestone 2 Panel Video (Zero-Copy OES)"
---

# Tasks: M2 Panel Video (Zero-Copy OES)

**Input**: Design documents from `/specs/002-m2-panel-video/`

**Prerequisites**: plan.md, spec.md, research.md, data-model.md, contracts/; M1 implementation on branch `002-m2-panel-video`

**Tests**: Not requested in spec — manual validation via [quickstart.md](./quickstart.md) only.

**Organization**: Tasks grouped by user story (P1 → P3) after shared setup and foundation.

## Format: `[ID] [P?] [Story] Description`

## Path Conventions

- Android app root: `android/`
- Kotlin sources: `android/app/src/main/java/com/spatialdex/launcher/`
- Materials: `android/app/src/main/materials/`, `android/app/src/main/assets/materials/`
- Sample media: `android/app/src/main/res/raw/`

---

## Phase 1: Setup (Shared Infrastructure)

**Purpose**: Media3, bundled asset, and Filament OES material pipeline.

- [X] T001 Add Media3 ExoPlayer version catalog entry in `android/gradle/libs.versions.toml` and `implementation` dependency in `android/app/build.gradle.kts` per `plan.md`
- [X] T002 [P] Add bundled H.264/AAC sample `spatial_m2_sample.mp4` at `android/app/src/main/res/raw/spatial_m2_sample.mp4` (short loop, ≤720p, &lt;5 MB per `research.md`)
- [X] T003 [P] Author external-sampler material `android/app/src/main/materials/video_panel.mat` per `contracts/filament-oes-panel.md`
- [X] T004 Compile `android/app/src/main/assets/materials/video_panel.filamat` from `video_panel.mat` (document `matc` command in `specs/002-m2-panel-video/quickstart.md` if not automating in Gradle)
- [X] T005 Run `android/gradlew.bat :app:assembleHardwareDebug` and fix dependency or resource errors until success

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Playback domain types, ExoPlayer service, and scene/session hooks — **blocks all user stories**.

**⚠️ CRITICAL**: No user story work until this phase completes.

- [X] T006 [P] Create `MediaPlaybackPhase` enum and `MediaPlaybackState` data class in `android/app/src/main/java/com/spatialdex/launcher/domain/MediaPlaybackState.kt` (`phase`, `title`, `positionMs`, `durationMs`, `errorMessage` per `data-model.md` `MediaPlaybackState`)
- [X] T007 [P] Create `PanelVideoKind` enum and `PanelVideoSource` in `android/app/src/main/java/com/spatialdex/launcher/media/PanelVideoSource.kt` (`uri`, `kind` per `data-model.md` `PanelVideoSource`; default `BundledRaw` → `R.raw.spatial_m2_sample`)
- [X] T008 [P] Create `PanelContentMode` enum (`PlaceholderSolid`, `VideoOes`) in `android/app/src/main/java/com/spatialdex/launcher/domain/PanelContentMode.kt` per `data-model.md` `SpatialSceneState.panelMode`
- [X] T009 Extend `android/app/src/main/java/com/spatialdex/launcher/domain/SpatialSceneState.kt` with `panelMode` only (`PlaceholderSolid` default) per `data-model.md` `SpatialSceneState` — omit optional `playback` mirror unless a later task wires it
- [X] T010 Implement `PanelVideoPlayer` in `android/app/src/main/java/com/spatialdex/launcher/media/PanelVideoPlayer.kt` per `contracts/media-panel-playback.md` (`StateFlow<MediaPlaybackState>`, `HandlerThread`, `prepare`/`play`/`pause`/`stop`/`attachSurface`/`release`; map `Player.Listener` to `phase` transitions per `data-model.md` `MediaPlaybackState`)
- [X] T011 In `PanelVideoPlayer.kt`, set invalid/missing bundled URI to `MediaPlaybackState.phase` = `Error` with `errorMessage` per `data-model.md` `PanelVideoSource` validation rule
- [X] T012 Wire `PanelVideoPlayer` lifecycle in `android/app/src/main/java/com/spatialdex/launcher/MainActivity.kt` (create on start, `release()` on destroy; do not block UI thread on ExoPlayer)
- [X] T013 Pass `PanelVideoPlayer` into `android/app/src/main/java/com/spatialdex/launcher/spatial/SpatialSession.kt` constructor or setter for presentation coordination per `data-model.md` relationships

**Checkpoint**: Foundation ready — user stories can start.

---

## Phase 3: User Story 1 — Watch Video on Curved Panel (Priority: P1) 🎯 MVP

**Goal**: Moving video on the curved Filament panel with M1 world-locked 3DoF; recenter without stopping playback; **play from phone controller** (spec US1).

**Independent Test**: Glasses connected → tap play on controller → video on arc within 2 s; head motion world-locked; recenter works while playing (`spec.md` US1).

### Implementation for User Story 1

- [X] T014 [P] [US1] Create `OesVideoSurface` holder in `android/app/src/main/java/com/spatialdex/launcher/spatial/OesVideoSurface.kt` (`surfaceTexture`, `surface`, `filamentStream`, `filamentTexture`, `ready` per `data-model.md` `OesVideoSurface`)
- [X] T015 [US1] Load `video_panel.filamat` and bind external `Stream`/`Texture` (`SAMPLER_EXTERNAL`) on existing panel entity in `android/app/src/main/java/com/spatialdex/launcher/spatial/FilamentScene.kt` per `contracts/filament-oes-panel.md`
- [X] T016 [US1] In `FilamentScene.kt`, prepare OES material/`Stream` wiring but keep **M1 blue ubershader visible** and `SpatialSceneState.panelMode` = `PlaceholderSolid` until first `play()` (no `attachSurface` yet)
- [X] T017 [US1] In `FilamentScene.kt` frame loop when `panelMode == VideoOes`, call `surfaceTexture.updateTexImage()` and apply `getTransformMatrix` to material UV transform only on render thread per `contracts/media-panel-playback.md` (then existing `HeadPoseCamera` + `render`)
- [X] T018 [US1] Implement destroy order in `FilamentScene.kt`: pause/detach surface → destroy Stream/Texture/material instance → existing engine teardown per `contracts/filament-oes-panel.md`
- [X] T019 [US1] Set `OesVideoSurface.ready` true after first valid frame or known surface dimensions per `data-model.md` `OesVideoSurface.ready`
- [X] T020 [US1] On first `PanelVideoPlayer.play()` from `SpatialSession.kt`/`FilamentScene.kt`: create `SurfaceTexture`/`Surface`, `attachSurface(surface)`, swap panel to OES material, set `SpatialSceneState.panelMode` to `VideoOes` per `plan.md` Phase C
- [X] T021 [US1] Wire `PanelVideoPlayer` into `android/app/src/main/java/com/spatialdex/launcher/ui/controller/ControllerViewModel.kt`, auto-`prepare` bundled `PanelVideoSource` when session ready (FR-005), expose `StateFlow<MediaPlaybackState>`
- [X] T022 [US1] Add play/pause `IconButton` in `android/app/src/main/java/com/spatialdex/launcher/ui/controller/ControllerScreen.kt` calling ViewModel toggle (Material 3; no `Surface`/`ExoPlayer` in Compose per `contracts/media-panel-playback.md`)
- [X] T023 [US1] Implement play/pause toggle in `ControllerViewModel.kt` (`Playing` ↔ `Paused` per `data-model.md` `MediaPlaybackState`) so US1 acceptance scenarios 1–3 are reachable from phone
- [X] T024 [US1] Verify `ControllerViewModel` recenter path does not call `PanelVideoPlayer.pause()` (3DoF + playback coexist per US1 acceptance scenario 3)

**Checkpoint**: P1 + minimal transport demonstrable on S23 + Pro 2 (quickstart scenario A steps 1–4).

---

## Phase 4: User Story 2 — Control Playback from Phone (Priority: P2)

**Goal**: Richer “now playing” state and error UX alongside M1 diagnostics (transport already in US1 for P1).

**Independent Test**: Phone-only play/pause; glasses reflect state within ~200 ms (`spec.md` US2).

### Implementation for User Story 2

- [X] T025 [US2] Show `MediaPlaybackState.title` and `phase` in `ControllerScreen.kt` below transport controls (clear now-playing row per US2)
- [X] T026 [US2] Surface `MediaPlaybackState.errorMessage` on controller when `phase == Error` with dismiss/retry via `stop()` → `Idle` per `data-model.md`

**Checkpoint**: P2 acceptance scenarios pass (latency SC-003 validated in Phase 6).

---

## Phase 5: User Story 3 — Mock / Offline Verification (Priority: P3)

**Goal**: `mockImu` flavor uses the same ExoPlayer + OES path without USB glasses.

**Independent Test**: `mockImuDebug` APK plays bundled sample 5 minutes without crash (`spec.md` US3, SC-004).

### Implementation for User Story 3

- [X] T027 [US3] Enable playback loop on `STATE_ENDED` in `PanelVideoPlayer.kt` (`Idle`/`Ended` → replay) for soak testing per `research.md`
- [X] T028 [US3] Confirm `BuildConfig.USE_MOCK_IMU` path in `GlassesRepository.kt` does not skip or duplicate `PanelVideoPlayer` wiring in `MainActivity.kt` / `SpatialSession.kt`
- [X] T029 [US3] Run `android/gradlew.bat :app:assembleMockImuDebug` and smoke-test video + synthetic pose on available display

**Checkpoint**: SC-004 five-minute mock smoke on S23.

---

## Phase 6: Polish & Cross-Cutting Concerns

**Purpose**: Lifecycle edge cases, teardown, hardware sign-off.

- [X] T030 Pause `PanelVideoPlayer` and `attachSurface(null)` when `SpatialSession.kt` dismisses presentation on `onPause` / display lost per `research.md` and M1 presentation contract
- [X] T031 On `onResume` / presentation restored in `SpatialSession.kt`, re-create `OesVideoSurface` consumer if needed, `attachSurface` when `panelMode` was `VideoOes`, leave user in `Paused`/`Idle` with controller hint to tap play again (spec edge: resume or replay)
- [X] T032 Re-bind `OesVideoSurface` and `attachSurface` when presentation recreates after HDMI display id churn in `SpatialSession.kt` (no process crash per spec edge cases)
- [X] T033 On USB disconnect in `GlassesRepository.kt`, call `PanelVideoPlayer.stop()` and reset `MediaPlaybackState` to `Idle` while updating connection UI
- [X] T034 Map `PlaybackException` to sanitized `MediaPlaybackState.errorMessage` in `PanelVideoPlayer.kt` (no native crash on bad media)
- [X] T035 [P] Regression: when `GlassesConnection.displayAvailable` is false, confirm spatial-unavailable message still shows on `ControllerScreen.kt` with media row present (FR-008)
- [X] T036 [P] Add log tags `PanelVideoPlayer`, `OesVideoSurface` in Kotlin files for `quickstart.md` logcat filters
- [ ] T037 Execute scenarios A–B in `specs/002-m2-panel-video/quickstart.md` on S23 + Pro 2; record SC-001–SC-003 (include brightness slider + pose telemetry during playback for FR-004 spot-check)
- [ ] T038 Execute scenarios C–D in `specs/002-m2-panel-video/quickstart.md` (mock soak + HDMI churn); record SC-004–SC-005

---

## Dependencies & Execution Order

### Phase Dependencies

- **Phase 1** → **Phase 2** → **Phase 3 (US1)** → **Phase 4 (US2)** recommended for single developer
- **Phase 5 (US3)** after Phase 2; can overlap late US1 once `PanelVideoPlayer` exists
- **Phase 6** after US1–US3 (or after US1 + polish T030–T032 if deferring mock soak)

### User Story Dependencies

| Story | Depends on | Notes |
|-------|------------|-------|
| US1 (P1) | Phase 2 | OES render + **controller play/pause** (T021–T023) |
| US2 (P2) | US1 transport | Error + now-playing polish only |
| US3 (P3) | Phase 2 | Same media path; mock IMU unchanged |

### Parallel Opportunities

- **Phase 1**: T002 ∥ T003 (asset ∥ mat source); T004 after T003
- **Phase 2**: T006 ∥ T007 ∥ T008 domain types; T010 after T006–T007
- **US1**: T014 ∥ early T015 review; T021 ∥ T022 after T020
- **Phase 6**: T035 ∥ T036

### Parallel Example: Phase 2 domain/media types

```text
T006 MediaPlaybackState.kt
T007 PanelVideoSource.kt
T008 PanelContentMode.kt
```

---

## Implementation Strategy

### MVP First (User Story 1)

1. Complete Phase 1–2
2. Complete Phase 3 (US1), including T021–T023 (controller transport)
3. **STOP** and validate scenario A in `quickstart.md` on S23 + Pro 2

### Incremental Delivery

1. US1 → video on curved panel with 3DoF + play/pause on phone
2. US2 → error UI + now-playing row
3. US3 → mock flavor parity
4. Phase 6 → edge cases + sign-off

### Suggested MVP Scope

**Phase 1 + Phase 2 + Phase 3 (US1)** — includes phone **Play** required by spec US1.

---

## Notes

- Constitution Principle IV: no steady-state `ImageReader`/bitmap path
- FR-007: no Shizuku or VirtualDisplay in this milestone
- Lazy video: blue placeholder until first `play()` (T016 + T020)
- Vendor SDK path unchanged: `viture.sdk.dir` for hardware flavor only
- Optional `SpatialSceneState.playback` mirror removed from scope (U1); use `MediaPlaybackState` flow in ViewModel only