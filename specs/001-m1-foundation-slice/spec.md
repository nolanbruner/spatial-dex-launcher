# Feature Specification: Milestone 1 Foundation Vertical Slice

**Feature Branch**: `001-m1-foundation-slice`

**Created**: 2026-12-19

**Status**: Draft

**Input**: User description: "Build the foundational Milestone 1 vertical slice of the Spatial DeX Launcher for Samsung Galaxy S23 and VITURE Pro 2. On the S23 touchscreen, render a dark-mode Jetpack Compose Material 3 controller screen showing USB connection status, live roll/pitch/yaw telemetry, a Recenter View button, and a 0–8 glasses brightness slider. On the external VITURE Pro 2 display (via Android Presentation), initialize a Google Filament 3D scene containing a subtle dark studio environment and a floating curved virtual screen driven in real time by the libglasses.so Gen2 IMU pose callbacks over USB Host (VID 0x35ca) with elevated IMU thread priority. Include a compile-time mock IMU mode so the Filament scene can also be verified without hardware attached."

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Head-Tracked Curved Screen in Glasses (Priority: P1)

As a wearer of VITURE Pro 2 glasses connected to a Galaxy S23, I want to see a floating
curved virtual screen anchored in a calm dark environment so that when I turn my head the
content stays fixed in space relative to my view (3DoF), proving the spatial workspace works
end to end.

**Why this priority**: This is the core product proof: IMU-driven presentation on the glasses
display is the reason the launcher exists; without it, the slice delivers no spatial value.

**Independent Test**: Connect glasses via USB, launch the app, and observe the external
glasses display while rotating head left/right, up/down, and rolling—verify the curved panel
moves opposite head motion so it appears stable in space.

**Acceptance Scenarios**:

1. **Given** glasses are connected and the external display is active, **When** the user
   launches the spatial experience, **Then** a dark studio-style environment and one floating
   curved virtual screen are visible on the glasses display.
2. **Given** the spatial experience is running and USB IMU data is flowing, **When** the user
   changes head orientation, **Then** the curved screen orientation updates smoothly and
   appears world-locked (3DoF) without requiring manual drag gestures.
3. **Given** glasses disconnect or the external display is lost, **When** connection drops,
   **Then** the phone controller reflects disconnected state and the spatial view does not
   claim false "connected" tracking.

---

### User Story 2 - Phone Controller Dashboard (Priority: P2)

As a user operating the launcher from the S23 touchscreen, I want a single dark-themed
controller screen that shows whether the glasses are connected, live orientation telemetry,
a one-tap way to reset my view forward, and brightness control so I can monitor and tune the
experience without navigating menus.

**Why this priority**: The phone is the primary control surface for Milestone 1; operators
need visibility and basic controls during hardware bring-up and daily use.

**Independent Test**: Open the app on the phone only (glasses optional for this story's UI
elements); verify all controls render and respond; with glasses connected, verify brightness
and recenter affect the worn experience.

**Acceptance Scenarios**:

1. **Given** the app is in the foreground on the phone, **When** the controller screen loads,
   **Then** the user sees USB connection status, numeric or labeled roll/pitch/yaw telemetry,
   a "Recenter View" control, and a brightness control spanning levels 0 through 8.
2. **Given** glasses are connected over USB Host (vendor ID 0x35ca), **When** the user moves
   their head, **Then** roll, pitch, and yaw values on the phone update continuously while
   connected.
3. **Given** the spatial view has drifted, **When** the user taps Recenter View, **Then** the
   forward-facing direction becomes the new reference and the curved screen aligns to that
   forward pose within one perceptual beat (no multi-second reorientation).
4. **Given** connected glasses, **When** the user adjusts brightness between 0 and 8,
   **Then** perceived glasses display brightness changes to match the selected level.

---

### User Story 3 - Bench Verification Without Glasses (Priority: P3)

As a developer validating builds on a phone without VITURE hardware attached, I want a
build-time option that feeds synthetic head motion into the spatial scene so I can confirm
rendering and pose-driven panel behavior on device or in CI smoke flows that do not require
USB glasses.

**Why this priority**: Hardware-free verification de-risks iteration on Windows workstations
with no emulator images and intermittent access to glasses.

**Independent Test**: Install a build configured for mock motion, launch without USB glasses,
and confirm the external/presentation path (or designated preview path documented in plan)
shows the curved screen responding to synthetic pose updates.

**Acceptance Scenarios**:

1. **Given** a build with mock motion enabled at compile time, **When** no glasses IMU is
   available, **Then** the spatial scene still initializes and the curved screen pose updates
   from synthetic orientation data on a timer or deterministic pattern.
2. **Given** mock motion enabled, **When** the user triggers Recenter View on the phone,
   **Then** the synthetic reference frame resets consistently with the same semantics as live
   hardware mode.
3. **Given** a production (non-mock) build flavor, **When** packaged for release,
   **Then** mock motion cannot be activated at runtime without rebuilding.

---

### Edge Cases

- USB cable detached during active tracking: connection status and telemetry must transition
  to disconnected; spatial presentation should stop or show a clear error state without
  crashing the process.
- User spams Recenter View: each recenter applies cleanly without accumulating error offsets.
- Brightness at 0: glasses remain usable (dim) or show defined minimum; at 8: no overflow
  beyond vendor-defined maximum.
- External display (Presentation) unavailable (glasses not in display path): phone explains
  that the glasses display is not available rather than silently rendering only on phone.
- App backgrounded during tracking: resume restores connection UI state and tracking without
  requiring force-stop (best-effort within Android lifecycle constraints).
- First launch with permission or USB host prompts pending: controller shows actionable state
  until glasses data is available.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: The system MUST target Galaxy S23 as the host phone and VITURE Pro 2 as the
  reference glasses display for Milestone 1 acceptance.
- **FR-002**: The system MUST present the spatial experience on the glasses via the Android
  external display path (Presentation or equivalent) when the VITURE display is available.
- **FR-003**: The system MUST render a 3DoF spatial scene containing a subtle dark studio
  environment and exactly one prominent floating curved virtual screen for this milestone.
- **FR-004**: The system MUST drive curved screen orientation from live Gen2 glasses IMU head
  pose delivered over USB when the VITURE device is connected.
- **FR-005**: The system MUST meet project motion-to-photon requirements (Principle VII),
  including elevated IMU reader thread priority and sustained high-rate pose delivery suitable
  for ~120 Hz head tracking.
- **FR-006**: The phone MUST expose a single primary controller screen in dark theme with:
  connection status, live roll/pitch/yaw readout, Recenter View, and brightness 0–8.
- **FR-007**: Recenter View MUST redefine the user's forward reference yaw/pitch baseline
  (and consistent roll handling) so the virtual screen appears straight ahead.
- **FR-008**: Brightness control MUST map monotonically across integer steps 0–8 to glasses
  brightness via the vendor stack.
- **FR-009**: The system MUST provide a **compile-time** mock IMU mode that supplies
  synthetic pose updates when hardware is absent; mock mode MUST NOT ship enabled in release
  artifacts intended for end users.
- **FR-010**: Implementation of UI, 3D scene, device integration, and media pipelines MUST
  comply with Spatial Dex Launcher Constitution v1.0.0 (Principles I–VII and Platform &
  Stack Constraints); stack choices are not duplicated here and are enforced at plan/implement
  time.
- **FR-011**: Milestone 1 MUST NOT include Shizuku VirtualDisplay app embedding, ExoPlayer
  panels, or Bluetooth input injection (out of scope for this slice).

### Key Entities

- **Glasses connection**: Represents USB attach state, vendor identification (0x35ca), and
  whether IMU pose and brightness commands are available.
- **Head pose snapshot**: Roll, pitch, and yaw angles (degrees or equivalent user-visible
  units) updated from live or mock sources; consumed by spatial view and phone telemetry.
- **View reference frame**: User-centric forward baseline modified by Recenter View; offsets
  applied to raw IMU orientation for presentation.
- **Brightness level**: Integer 0–8 selected on phone mapped to device brightness command.
- **Spatial scene**: Dark studio environment plus curved virtual screen pose in 3DoF.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: With glasses connected, a tester can rotate head through ±45° pitch and ±90° yaw
  and report the curved screen remains perceptually stable in space (world-locked) without
  manual reposition gestures.
- **SC-002**: Phone telemetry visibly updates orientation at least **10 times per second**
  while USB tracking is active (smooth numeric or gauge readout).
- **SC-003**: Recenter View re-aligns the forward view in **under 500 ms** from user tap to
  settled on-screen orientation under normal device load.
- **SC-004**: Brightness change from level 4 to 8 (or 0 to 4) is noticeable on glasses within
  **2 seconds** of slider release.
- **SC-005**: Mock-IMU build completes a **5-minute** unattended run on S23 without crash,
  with continuous synthetic motion updating the curved screen (hardware not required).
- **SC-006**: **100%** of P1 and P2 acceptance scenarios pass on physical S23 + VITURE Pro 2
  hardware before Milestone 1 is declared done (no emulator-only sign-off).

## Assumptions

- Users have a USB connection capable of supplying VITURE Pro 2 display and IMU (USB Host);
  wireless display is out of scope for M1.
- Vendor SDK (Gen2, `libglasses.so`) is licensed and available for arm64-v8a builds per
  constitution Principle V; USB identification uses vendor ID **0x35ca** on USB Host.
- Constitution mandates Kotlin Compose (Material 3) for the phone controller, Filament for the
  3D scene, JNI to the VITURE C SDK, and Presentation for the glasses display—these are
  planning constraints, not repeated as duplicate requirements above.
- "Dark studio environment" means low-contrast surroundings that do not distract from the
  curved screen—no literal HDRI asset requirement beyond subtle ambient appearance.
- Curved virtual screen may show a solid or lightly textured placeholder in M1; video and
  embedded apps are future milestones.
- Presentation display ID selection follows Android best practice for the VITURE secondary
  display; exact display probing is an implementation detail for `/speckit-plan`.
- Windows dev machines use `E:\Android\Sdk` and `E:\GradleCache`; verification still requires
  physical S23 hardware per constitution.