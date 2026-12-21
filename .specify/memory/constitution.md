<!--
Sync Impact Report
- Version change: (template placeholders) → 1.0.0
- Modified principles: N/A (initial ratification; template placeholders replaced)
- Added sections:
  - Core Principles I–VII (platform, Compose HUD, Filament, zero-copy media, VITURE JNI,
    privilege boundary, motion-to-photon)
  - Platform & Stack Constraints
  - Development & Verification Workflow
  - Governance
- Removed sections: None (scaffold placeholders only)
- Deferred TODOs: None
-->

# Spatial Dex Launcher Constitution

## Core Principles

### I. Native 3DoF Spatial Workspace (NON-NEGOTIABLE)

The product is a **native Android** spatial workspace operating in **three degrees of freedom
(3DoF)** head orientation only—no inside-out positional tracking unless a future amendment
explicitly adds it.

- **Reference hardware**: Samsung Galaxy S23 (phone host) driving **VITURE Pro 2** XR glasses.
- All spatial layout, panel placement, and head-relative rendering MUST assume this pairing as
  the primary compliance target; other devices MAY be supported only when they do not violate
  these principles.
- Workspace features MUST NOT depend on emulated XR or desktop-only rendering paths for core
  acceptance.

**Rationale**: 3DoF on a fixed phone–glasses stack keeps latency predictable and aligns with
VITURE’s IMU-driven presentation model.

### II. Kotlin & Jetpack Compose for 2D HUDs

All **two-dimensional** user interface surfaces—HUDs, settings, onboarding, and **phone-side
trackpad controllers**—MUST be implemented in **Kotlin** using **Jetpack Compose** with
**Material 3**.

- XML layouts, legacy View system, or alternate 2D UI frameworks MUST NOT be introduced for new
  HUD or controller screens unless an amendment documents a blocking exception.
- Compose UI MUST remain logically separate from the Filament render thread and MUST NOT block
  the graphics or IMU hot paths.

**Rationale**: A single modern UI stack reduces duplication between phone controller and in-head
overlays.

### III. Google Filament for 3D Scene & Curved Surfaces

All **three-dimensional** workspace rendering—including scene graph, materials, lighting, and
**curved surface** panels—MUST use **Google Filament**.

- No parallel 3D engine (Unity, Sceneform, custom GLES-only scene graph for product surfaces)
  MAY host primary workspace geometry.
- Filament integration MUST respect Android GL lifecycle and coexist with external OES textures
  (Principle IV).

**Rationale**: Filament provides maintained PBR and surface rendering suitable for curved panels
in a single native pipeline.

### IV. Zero-Copy Surface & Local Media Pipelines (NON-NEGOTIABLE)

Video and embedded application surfaces MUST use **zero-copy** GPU paths end to end.

- **Local file playback** MUST use **AndroidX Media3 ExoPlayer**, configured so decoded frames
  reach the GPU without unnecessary CPU readback or bitmap intermediates.
- **Embedded Android applications** and **local media** MUST feed rendering through
  **SurfaceTexture** with **`GL_TEXTURE_EXTERNAL_OES`** sampling into Filament materials.
- Implementations MUST NOT substitute screenshot, ImageReader RGBA pull, or Canvas-based capture
  for steady-state panel content where a Surface/SurfaceTexture pipeline is available.
- Any exception MUST be documented with measured latency and memory impact and approved via
  amendment.

**Rationale**: Spatial workspaces fail UX targets without consistent zero-copy composition of
multiple live surfaces.

### V. VITURE Device Stack via C++ JNI (arm64-v8a only)

Integration with VITURE hardware and SDK MUST follow a strict native boundary:

- **VITURE Android C SDK** (`libglasses.so`) MUST be wrapped by **C++ JNI**; Kotlin/Java MUST
  not reimplement proprietary device protocols.
- Native binaries MUST target **`arm64-v8a` only**; no armeabi-v7a, x86, or x86_64 artifacts in
  release builds.
- JNI boundaries MUST be narrow, explicit, and documented (lifecycle, thread affinity, error
  codes).

**Rationale**: The S23 + VITURE stack is 64-bit ARM only; a single ABI reduces test matrix and
matches production hardware.

### VI. Privilege Boundary for Shizuku & VirtualDisplay (NON-NEGOTIABLE)

Capabilities that require elevated or system-adjacent privileges MUST be isolated behind a
**strict privilege boundary**:

- **Shizuku**-mediated **VirtualDisplay** application launching and **displayId-targeted**
  **Bluetooth mouse/keyboard input injection** MUST live in dedicated modules or processes with
  minimal public API.
- The main workspace, UI, and rendering code MUST NOT directly embed Shizuku or injection APIs;
  it MUST consume capability through audited interfaces that enforce permission checks and
  failure modes.
- User consent, capability revocation, and logging of privileged actions MUST be design
  requirements for any feature crossing this boundary.

**Rationale**: Virtual displays and injected input are high-risk; isolation limits blast radius
and keeps the spatial core auditable.

### VII. Motion-to-Photon & IMU Thread Priority

Head tracking responsiveness MUST treat **motion-to-photon** latency as a first-class metric.

- The **VITURE USB IMU reader** thread identified via
  **`xr_device_provider_get_thread_id`** MUST run at **elevated scheduling priority** appropriate
  for sustained **~120 Hz** pose updates.
- Pose consumers on the render path MUST minimize lock contention and stale-frame presentation;
  IMU sampling MUST NOT be starved by UI, I/O, or non-critical background work.
- Regressions in IMU thread priority or pose delivery MUST block release until remediated or
  waived by amendment with measurement data.

**Rationale**: 3DoF UX is dominated by IMU-to-glass latency; thread priority is a concrete
enforcement lever on Android.

## Platform & Stack Constraints

| Constraint | Requirement |
|------------|-------------|
| Host OS (development) | **Windows** is the assumed developer environment |
| `ANDROID_HOME` | **`E:\Android\Sdk`** (SDK offloaded to E: drive) |
| `GRADLE_USER_HOME` | **`E:\GradleCache`** (Gradle cache offloaded to E: drive) |
| Emulators | **Zero emulator images**—no AVD-based acceptance for core spatial,
  VITURE, or zero-copy media paths; verification MUST use physical hardware |
| Language (app) | Kotlin for application layer; C++ for JNI/VITURE native shim |
| 2D UI | Jetpack Compose, Material 3 |
| 3D | Google Filament |
| Local video | Media3 ExoPlayer |
| Device SDK | VITURE Android C SDK via JNI, arm64-v8a |

CI and local build documentation MUST reflect the E: drive paths so reproducible builds do not
silently fall back to default user-profile SDK locations.

## Development & Verification Workflow

- **Specs and plans** (`/speckit-specify`, `/speckit-plan`, `/speckit-tasks`) MUST trace
  requirements to the principles above; reviewers MUST reject changes that introduce non–zero-copy
  media paths, privileged APIs outside the boundary, or non-Filament 3D without amendment.
- **Testing**: Integration and manual acceptance MUST prioritize **Galaxy S23 + VITURE Pro 2**
  on device; emulator-only evidence is insufficient for Principles IV, V, and VII.
- **Performance checks**: Changes touching pose, render, or ExoPlayer surfaces SHOULD include
  before/after notes on frame latency and jank where measurable.
- **Security review**: Any change expanding Shizuku, VirtualDisplay, or input injection scope
  MUST include explicit threat and permission analysis.

## Governance

This constitution supersedes ad hoc stack choices and inconsistent patterns in specs, plans, and
implementation for Spatial Dex Launcher.

- **Amendments** REQUIRE updating this file, bumping **CONSTITUTION_VERSION** per semantic
  versioning, and recording rationale in the Sync Impact Report comment until the amendment is
  committed.
- **Versioning policy**: MAJOR = backward-incompatible principle removals or redefinitions;
  MINOR = new principles or materially expanded guidance; PATCH = clarifications and non-semantic
  edits.
- **Compliance**: Pull requests and spec reviews MUST verify alignment with Core Principles and
  Platform & Stack Constraints; unjustified complexity MUST be rejected or amended.
- **Runtime guidance**: Feature specs and `plan.md` artifacts MUST reference constitution
  principles by name when declaring architectural decisions.

**Version**: 1.0.0 | **Ratified**: 2026-12-19 | **Last Amended**: 2026-12-19