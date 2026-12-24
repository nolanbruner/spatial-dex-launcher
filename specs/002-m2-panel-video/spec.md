# Feature Specification: M2 Panel Video (Zero-Copy OES)

**Feature Branch**: `002-m2-panel-video`

**Created**: 2026-12-23

**Status**: Draft

**Input**: Milestone 2 first slice — play local or bundled sample video on the existing curved Filament panel using Media3 ExoPlayer with a zero-copy GPU path (`SurfaceTexture` / external OES) into Filament materials, while preserving M1 3DoF head tracking and the phone controller.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Watch video on the curved panel (Priority: P1)

With VITURE Pro 2 connected, the wearer sees **moving video** mapped onto the existing curved virtual screen in the glasses display. Head tracking remains world-locked (same behavior as M1 blue panel).

**Why this priority**: Proves the constitution’s zero-copy media pipeline on real hardware—the prerequisite for later embedded app surfaces.

**Independent Test**: Connect glasses, launch app, start default sample clip; verify smooth playback on the arc with head motion stable in space.

**Acceptance Scenarios**:

1. **Given** glasses connected and M1 spatial session active, **When** the user starts playback from the phone controller, **Then** video is visible on the curved panel within 2 seconds.
2. **Given** video is playing, **When** the user rotates head ±45° pitch / ±90° yaw, **Then** the panel remains perceptually world-locked (3DoF unchanged from M1).
3. **Given** video is playing, **When** the user taps Recenter View, **Then** forward reference resets within 500 ms without stopping playback.

---

### User Story 2 - Control playback from the phone (Priority: P2)

The phone controller exposes minimal transport controls (play/pause at minimum; seek optional) and a clear “now playing” state while diagnostics (USB, pose, brightness) remain available.

**Why this priority**: Validates the phone-as-controller model for media before app pickers and VirtualDisplay.

**Independent Test**: Operate controls on phone only; glasses show corresponding playback state.

**Acceptance Scenarios**:

1. **Given** video loaded, **When** the user taps pause on the phone, **Then** motion on the glasses panel stops within one frame perceptually (~100 ms).
2. **Given** paused, **When** the user taps play, **Then** playback resumes on the panel.

---

### User Story 3 - Mock / offline verification (Priority: P3)

The `mockImu` flavor can play the same sample video with synthetic head motion without USB glasses, for CI and desk testing.

**Why this priority**: Keeps M1’s mock path useful for media regression without hardware.

**Independent Test**: Install `mockImu` APK, confirm video on available display (phone or secondary if present) with synthetic pose updating the camera.

**Acceptance Scenarios**:

1. **Given** mockImu build on S23, **When** user starts sample playback, **Then** video renders without `libglasses.so` and without crash for 5 minutes.

---

### Edge Cases

- HDMI display re-enumerates (display id changes) during playback: playback pauses or recovers without process crash.
- App backgrounded: presentation teardown from M1 still applies; resume restores video or offers replay.
- Missing storage permission (if picking file from storage): show actionable message on phone; bundled asset still works.
- Decoder error / unsupported format: fail gracefully with message; no native crash.
- USB disconnect during playback: teardown media and show disconnected state on controller.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: The system MUST render decoded video frames onto the **existing curved panel** in the Filament scene on the glasses `Presentation` display.
- **FR-002**: Video playback MUST use **AndroidX Media3 ExoPlayer** as the decoder front-end.
- **FR-003**: The render path MUST use a **GPU external-OES** sampling path into Filament (no steady-state CPU bitmap or `ImageReader` RGBA readback for each frame).
- **FR-004**: M1 behaviors MUST remain: USB/VITURE pose, brightness 0–8, recenter, `mockImu` flavor, and presentation lifecycle rules.
- **FR-005**: A **bundled sample MP4** (short, low bitrate) MUST ship in the APK so testers need no external file for first-run.
- **FR-006**: The phone controller MUST provide **play/pause** for the active media source.
- **FR-007**: Milestone 2 MUST NOT include Shizuku, VirtualDisplay app embedding, or arbitrary installed-app capture (deferred to a later milestone).
- **FR-008**: When no secondary display is available, the controller MUST state that the spatial panel will not appear (reuse M1 messaging).

### Key Entities

- **MediaPlaybackState**: idle, buffering, playing, paused, ended, error; carries user-visible label and optional error reason.
- **PanelVideoSource**: bundled asset URI (default) or optional local file URI selected later (P2+ enhancement).
- **OesVideoSurface**: logical bridge from ExoPlayer output `Surface` to Filament material parameter (implementation detail in plan).

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: On S23 + Pro 2, tester reports **smooth video** (no sustained stutter) on the curved panel for a **60-second** bundled clip at default quality.
- **SC-002**: With playback active, **SC-001 from M1** (world-locked 3DoF through ±45° pitch / ±90° yaw) still passes.
- **SC-003**: Play/pause from phone reflects on glasses within **200 ms** median under normal load.
- **SC-004**: `mockImu` build plays bundled sample **5 minutes** without crash (SC-005 parity with M1 mock goal).
- **SC-005**: Memory does not grow without bound over a 5-minute loop (no obvious leak; qualitative + `adb shell dumpsys meminfo` spot check).

## Assumptions

- M1 branch `cursor/m1-hardware-filament-3dof` (or merged `main`) is the implementation base.
- Sample video is a short H.264/AAC MP4 in `assets` or `raw`, legally redistributable.
- Panel geometry and camera rig from M1 stay; video replaces the unlit blue material (or blends as full-frame texture on the same mesh).
- First implementation targets **arm64-v8a hardware** flavor; mockImu shares the same Kotlin/media path.
- Optional “pick file from storage” can follow in the same milestone only if it does not delay P1; otherwise backlog.

## Dependencies

- Constitution Principle IV (zero-copy media) and III (Filament).
- M1: `SpatialPresentation`, `FilamentScene`, `HeadPoseCamera`, `GlassesRepository`, display discovery.

## Out of Scope (M2)

- Installed-app launcher grid and VirtualDisplay embedding.
- Network streaming (HTTP/HLS) unless trivially enabled after local file works.
- Multi-panel or picture-in-picture layouts.