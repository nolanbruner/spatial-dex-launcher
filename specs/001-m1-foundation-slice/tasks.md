---
description: "Task list for Milestone 1 Foundation Vertical Slice"
---

# Tasks: Milestone 1 Foundation Vertical Slice

**Input**: Design documents from `/specs/001-m1-foundation-slice/`

**Prerequisites**: plan.md, spec.md, research.md, data-model.md, contracts/

**Tests**: Not requested in spec — manual validation via quickstart.md only.

**Organization**: Tasks grouped by user story (P1 → P3) after shared setup and foundation.

## Format: `[ID] [P?] [Story] Description`

## Path Conventions

- Android app root: `android/`
- Kotlin sources: `android/app/src/main/java/com/spatialdex/launcher/`
- Native: `android/app/src/main/cpp/`
- VITURE SDK (external): `E:\VitureGen2Sdk` via `viture.sdk.dir` → `android/arm64-v8a/libglasses.so`

---

## Phase 1: Setup (Shared Infrastructure)

**Purpose**: Gradle/CMake bootstrap aligned with Gen2 SDK layout and constitution arm64-only rule.

- [X] T001 Verify `hardware` / `mockImu` flavors and `viture.sdk.dir` paths in `android/app/build.gradle.kts` resolve to `E:/VitureGen2Sdk/android/arm64-v8a/libglasses.so` (not `libs/arm64-v8a`)
- [X] T002 Confirm `android/app/src/main/cpp/CMakeLists.txt` uses `${VITURE_SDK_DIR}/android/${ANDROID_ABI}/libglasses.so` and `${VITURE_SDK_DIR}/include`
- [X] T003 [P] Add Google Filament (`filament-android`, `filament-utils-android`) dependencies in `android/app/build.gradle.kts`
- [X] T004 [P] Add `android/.gitignore` and root `.gitignore` entries for `.gradle/`, `app/build/`, `app/.cxx/`, `local.properties`
- [X] T005 Install NDK (match `ndkVersion` in `android/app/build.gradle.kts`) via `sdkmanager` under `E:\Android\Sdk`; document `JAVA_HOME` + `GRADLE_USER_HOME=E:\GradleCache` in `specs/001-m1-foundation-slice/quickstart.md`
- [X] T006 Run `android/gradlew.bat :app:assembleHardwareDebug` and fix configuration errors until success

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Domain model, JNI bridge, USB, and session coordination — **blocks all user stories**.

**⚠️ CRITICAL**: No user story work until this phase completes.

- [X] T007 Create atomic pose storage in `android/app/src/main/cpp/pose_snapshot.h` (euler, quaternion, timestamp)
- [X] T008 [P] Create `ConnectionPhase` enum in `android/app/src/main/java/com/spatialdex/launcher/domain/ConnectionPhase.kt` per `data-model.md` `GlassesConnection.connectionPhase`
- [X] T009 [P] Create `GlassesConnection` data class in `android/app/src/main/java/com/spatialdex/launcher/domain/GlassesConnection.kt` (`usbAttached`, `permissionGranted`, `productId`, `sdkHandleAlive`, `displayAvailable`, `connectionPhase` per `data-model.md`)
- [X] T010 [P] Create `PoseSource` enum and `HeadPoseSnapshot` in `android/app/src/main/java/com/spatialdex/launcher/domain/HeadPoseSnapshot.kt` (`rollDeg`, `pitchDeg`, `yawDeg`, `qw`–`qz`, `timestampNs`, `source` per `data-model.md`)
- [X] T011 [P] Create `ViewReferenceFrame` in `android/app/src/main/java/com/spatialdex/launcher/domain/ViewReferenceFrame.kt` (`offsetYawDeg`, `offsetPitchDeg`, `offsetRollDeg` per `data-model.md`)
- [X] T012 [P] Create `BrightnessLevel` in `android/app/src/main/java/com/spatialdex/launcher/domain/BrightnessLevel.kt` (`level` 0–8, `pending` per `data-model.md`)
- [X] T013 [P] Create `SpatialSceneState` in `android/app/src/main/java/com/spatialdex/launcher/domain/SpatialSceneState.kt` (`presentationActive`, `filamentReady`, `panelTransform`, `lastFrameNs` per `data-model.md`)
- [X] T014 Create `VitureResult` sealed types in `android/app/src/main/java/com/spatialdex/launcher/device/viture/VitureResult.kt` per `contracts/jni-glasses-bridge.md`
- [X] T015 Implement full Gen2 lifecycle + IMU pose callback in `android/app/src/main/cpp/viture_jni_bridge.cpp` (`create`/`initialize`/`start`/`open_imu`/`close_imu`/`stop`/`shutdown`/`destroy`, brightness, recenter) per `research.md`
- [X] T016 Implement `xr_device_provider_get_thread_id` elevation in `android/app/src/main/cpp/thread_priority.cpp`
- [X] T017 Expand `android/app/src/main/java/com/spatialdex/launcher/device/viture/VitureGlassesBridge.kt` to match `contracts/jni-glasses-bridge.md` (JNI load + all external methods)
- [X] T018 Implement USB attach/permission/open-fd for VID `0x35CA` in `android/app/src/main/java/com/spatialdex/launcher/device/usb/UsbGlassesMonitor.kt`
- [X] T019 Implement `android/app/src/main/java/com/spatialdex/launcher/device/GlassesRepository.kt` wiring `UsbGlassesMonitor` → `VitureGlassesBridge` lifecycle and `StateFlow<GlassesConnection>`
- [X] T020 Implement secondary display probing in `android/app/src/main/java/com/spatialdex/launcher/spatial/DisplayDiscovery.kt` updating `GlassesConnection.displayAvailable`
- [X] T021 Create `android/app/src/main/java/com/spatialdex/launcher/spatial/SpatialSession.kt` coordinating display, presentation, and pose streams
- [X] T022 Refactor `android/app/src/main/java/com/spatialdex/launcher/MainActivity.kt` to host `SpatialSession` and root navigation shell

**Checkpoint**: Foundation ready — user stories can start.

---

## Phase 3: User Story 1 — Head-Tracked Curved Screen in Glasses (Priority: P1) 🎯 MVP

**Goal**: Filament 3DoF curved panel on VITURE external display driven by live IMU pose.

**Independent Test**: USB glasses connected → Presentation shows dark studio + world-locked curved screen on head motion (spec P1).

### Implementation for User Story 1

- [X] T023 [P] [US1] Create `android/app/src/main/java/com/spatialdex/launcher/spatial/FilamentScene.kt` (Engine, dark studio environment, curved panel mesh)
- [X] T024 [US1] Create `android/app/src/main/java/com/spatialdex/launcher/spatial/SpatialPresentation.kt` per `contracts/presentation-spatial-ui.md`
- [X] T025 [US1] Apply `ViewReferenceFrame` offsets to head quaternion in `FilamentScene.kt` for world-locked 3DoF
- [X] T026 [US1] Read atomic pose snapshots in Filament frame loop from `HeadPoseSnapshot` (`qw`–`qz` preferred per `data-model.md`)
- [X] T027 [US1] Mark `HeadPoseSnapshot.source` as `Stale` when no sample > 100 ms while connected (validation rule in `data-model.md`)
- [X] T028 [US1] Dismiss or error-state `SpatialPresentation.kt` on USB detach / `displayAvailable` false without process crash
- [X] T029 [US1] Integrate `SpatialSession.kt` to show Presentation when `GlassesConnection.connectionPhase` is `Ready` and display exists

**Checkpoint**: P1 demonstrable on S23 + Pro 2 hardware.

---

## Phase 4: User Story 2 — Phone Controller Dashboard (Priority: P2)

**Goal**: Dark Compose controller with status, telemetry, recenter, brightness 0–8.

**Independent Test**: Controller renders all controls; with glasses, brightness/recenter/telemetry work (spec P2).

### Implementation for User Story 2

- [X] T030 [P] [US2] Create dark Material 3 theme in `android/app/src/main/java/com/spatialdex/launcher/ui/theme/ControllerTheme.kt`
- [X] T031 [P] [US2] Create `android/app/src/main/java/com/spatialdex/launcher/ui/controller/ControllerScreen.kt` (status, RPY, Recenter, brightness slider)
- [X] T032 [US2] Create `android/app/src/main/java/com/spatialdex/launcher/ui/controller/ControllerViewModel.kt` exposing `StateFlow` for connection, pose, brightness
- [X] T033 [US2] Bind `GlassesConnection.connectionPhase` and USB status chip in `ControllerScreen.kt`
- [X] T034 [US2] Display live `HeadPoseSnapshot.rollDeg` / `pitchDeg` / `yawDeg` in `ControllerScreen.kt` (≥10 Hz while connected per SC-002)
- [X] T035 [US2] Wire Recenter to `ViewReferenceFrame` reset + `VitureGlassesBridge.nativeRecenterDof()` in `ControllerViewModel.kt`
- [X] T036 [US2] Implement brightness slider `0..8` mapping to `BrightnessLevel.level` with `pending` optimistic UI and `setBrightness`/`getBrightness` in `ControllerViewModel.kt`
- [X] T037 [US2] Replace `MainActivity.kt` placeholder `setContent` with `ControllerScreen` + `ControllerViewModel`

**Checkpoint**: P1 + P2 acceptance scenarios pass on hardware.

---

## Phase 5: User Story 3 — Bench Verification Without Glasses (Priority: P3)

**Goal**: `mockImu` flavor with synthetic 120 Hz pose for Filament without USB glasses.

**Independent Test**: Install `mockImuDebug` APK, no glasses → curved panel animates; recenter resets (spec P3).

### Implementation for User Story 3

- [X] T038 [P] [US3] Implement `MockImuSource` at ~120 Hz in `android/app/src/main/cpp/mock_imu.cpp` writing same layout as live pose callback
- [X] T039 [US3] Branch `GlassesRepository.kt` on `BuildConfig.USE_MOCK_IMU` to skip USB and consume mock pose stream
- [X] T040 [US3] Align mock recenter semantics in `ViewReferenceFrame.kt` / `ControllerViewModel.kt` with hardware path
- [X] T041 [US3] In `android/app/build.gradle.kts`, prevent `mockImu` flavor from requiring `libglasses.so` at runtime (CMake `USE_MOCK_IMU=ON`; optional: omit vendor `jniLibs` for mock flavor)
- [X] T042 [US3] Run `android/gradlew.bat :app:assembleMockImuDebug` and verify APK loads without VITURE USB device

**Checkpoint**: SC-005 five-minute mock smoke passes on S23.

---

## Phase 6: Polish & Cross-Cutting Concerns

**Purpose**: Lifecycle, manifest, edge cases, sign-off.

- [X] T043 Add USB device attach `intent-filter` / meta-data in `android/app/src/main/AndroidManifest.xml` for Pro 2 attach flow
- [X] T044 Implement `onPause`/`onResume` presentation dismiss/resume per `contracts/presentation-spatial-ui.md` in `SpatialSession.kt`
- [X] T045 Show controller message when `GlassesConnection.displayAvailable` is false (edge case in spec)
- [X] T046 Harden USB detach path in `GlassesRepository.kt` (`close_imu` → native teardown → `UsbDeviceConnection.close()`)
- [ ] T047 Execute hardware scenarios A–B in `specs/001-m1-foundation-slice/quickstart.md` on S23 + Pro 2; record SC-001–SC-006
- [ ] T048 Execute mock scenario C in `specs/001-m1-foundation-slice/quickstart.md`

---

## Dependencies & Execution Order

### Phase Dependencies

- **Phase 1** → **Phase 2** → **Phase 3 (US1)** → **Phase 4 (US2)** recommended sequentially for single developer
- **Phase 5 (US3)** can start after Phase 2 (parallel to US1/US2) if mock CMake path is isolated
- **Phase 6** after desired stories complete

### User Story Dependencies

| Story | Depends on | Notes |
|-------|------------|-------|
| US1 (P1) | Phase 2 | Needs JNI pose + Presentation |
| US2 (P2) | Phase 2; integrates US1 for worn recenter/brightness | UI independently testable without glasses |
| US3 (P3) | Phase 2 | Mock replaces USB path; shares Filament + controller |

### Parallel Opportunities

- **Phase 1**: T003 ∥ T004
- **Phase 2**: T008–T013 domain models in parallel; T015 ∥ T016 after T007
- **US1**: T023 ∥ (after T021) 
- **US2**: T030 ∥ T031
- **US3**: T038 parallel with late US1 work once T007 exists

### Parallel Example: Phase 2 domain models

```text
T008 ConnectionPhase.kt
T009 GlassesConnection.kt
T010 HeadPoseSnapshot.kt
T011 ViewReferenceFrame.kt
T012 BrightnessLevel.kt
T013 SpatialSceneState.kt
```

---

## Implementation Strategy

### MVP First (User Story 1)

1. Complete Phase 1–2
2. Complete Phase 3 (US1)
3. **STOP** and validate on S23 + Pro 2 (P1 scenarios)

### Incremental Delivery

1. US1 → spatial proof
2. US2 → operator controller
3. US3 → bench/mock CI path
4. Phase 6 → sign-off

### Suggested MVP Scope

**Phase 1 + Phase 2 + Phase 3 (US1)** — head-tracked curved screen on glasses display.

---

## Notes

- Vendor SDK path: `viture.sdk.dir=E:/VitureGen2Sdk` (see repo `local.properties.example`)
- Do not use Android Emulator for acceptance (constitution)
- ExoPlayer, Shizuku, VirtualDisplay embedding: out of scope (FR-011)
