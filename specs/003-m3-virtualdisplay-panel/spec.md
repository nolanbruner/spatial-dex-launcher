# Feature Specification: M3 VirtualDisplay Panel

**Feature Branch**: `003-vr-desktop-prep`

**Created**: 2026-12-23

**Status**: In progress

**Input**: Milestone 3 first slice — launch **one** installed Android app onto the existing curved Filament panel via **VirtualDisplay → Surface → external OES**, with Shizuku and privileged APIs isolated behind `:privilege`, while preserving M1 3DoF and M2 media as alternate panel producers. Phone controller follows Material XR accessibility (large targets, surface roles, recenter).

## User Scenarios & Testing *(mandatory)*

### User Story 1 - See an installed app on the curved panel (Priority: P1)

With VITURE Pro 2 connected and 3D mode on, the wearer picks a launcher app on the phone; that app’s UI appears live on the world-locked curved panel.

**Why this priority**: First “desktop pixel” — proves zero-copy app surfaces (constitution IV) on real hardware.

**Independent Test**: Connect glasses, enable 3D, tap Settings (or Chrome) under Desktop; verify updating UI on the arc with head motion world-locked.

**Acceptance Scenarios**:

1. **Given** glasses connected and spatial session active in 3D, **When** the user taps a launcher app, **Then** panel mode becomes `AppSurface` and content appears on the curved panel within 3 seconds (or a clear error if launch is blocked).
2. **Given** an app is showing on the panel, **When** the user rotates head ±45° pitch / ±90° yaw, **Then** the panel remains perceptually world-locked.
3. **Given** an app is showing, **When** the user taps Recenter, **Then** view recenters without tearing down the VirtualDisplay.

---

### User Story 2 - Privilege status on the phone (Priority: P2)

The controller shows whether Shizuku is unavailable, denied, or granted, and offers grant when denied. Filament and Compose never call Shizuku directly.

**Why this priority**: Constitution VI — audited privilege boundary before relying on elevated launch.

**Independent Test**: With/without Shizuku installed, confirm status text and Grant button behavior; no crash.

**Acceptance Scenarios**:

1. **Given** Shizuku not running, **When** controller opens, **Then** status is Unprivileged with a non-blocking message.
2. **Given** Shizuku running but not granted, **When** user taps Grant Shizuku, **Then** the system permission prompt appears.

---

### User Story 3 - Switch back to video (Priority: P3)

User can return the panel to ExoPlayer sample/test pattern without restarting the app.

**Independent Test**: Launch app on panel, then Load sample + Play; video replaces app surface without process crash.

## Edge Cases

- USB/HDMI disconnect: VirtualDisplay released; controller shows disconnected.
- Launch SecurityException without Shizuku: error message on controller; panel may stay black/placeholder.
- App already owns OES slot: switching producer tears down previous surface with blocking detach.
- 2D mode: app panel requires 3D; show message if user tries launch in 2D.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: System MUST composite VirtualDisplay frames onto the curved Filament panel via external OES (`ExternalPanelSurface`).
- **FR-002**: Privileged capabilities (Shizuku, VirtualDisplay session, inject API) MUST live in `:privilege`; app UI consumes a narrow gateway.
- **FR-003**: Phone MUST list launcher apps and launch the selected activity with `ActivityOptions.setLaunchDisplayId`.
- **FR-004**: Concurrent VirtualDisplay budget MUST be capped (2); M3 P1 uses one focused slot.
- **FR-005**: M1 3DoF, recenter, brightness, and M2 video path MUST remain available.
- **FR-006**: Controller MUST follow Material XR accessibility basics: ≥56dp primary targets, ≥14sp body, surface color roles, prominent recenter ([material-xr.md](./material-xr.md)).
- **FR-007**: M3 MUST NOT require full mouse injection (M4) or dual Filament meshes (M5).

### Key Entities

- `AppSurfaceSession`, `PrivilegeGateway`, `LaunchableApp`, `MultiPanelManager` / `PanelSlot`, `ExternalPanelSurface`

## Success Criteria

- **SC-001**: On S23 + Pro 2, at least one system app (e.g. Settings) visibly updates on the curved panel under Shizuku-granted or OEM-permitted launch.
- **SC-002**: Head tracking remains usable while app surface is active (no stuck camera).
- **SC-003**: Disconnect/teardown does not leave orphaned VirtualDisplays (no persistent ghost displays after exit).

## Assumptions

- Primary path uses Android `DisplayManager.createVirtualDisplay` + launch-display-id; Shizuku improves foreign-app launch reliability but VirtualDisplay creation itself is unprivileged.
- Material XR spatial chrome (glass orbiters in-glasses) is design guidance for later; M3 ships XR-accessible phone controller first.

## Out of Scope

- Full IInputManager injection (M4)
- Second Filament panel mesh / true dual window (M5)
- DeX replacement / Samsung desktop APIs as core path
- Screenshot/ImageReader capture loops
