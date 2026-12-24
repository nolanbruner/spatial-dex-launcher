# Research: M2 Panel Video (OES)

**Feature**: `002-m2-panel-video` | **Date**: 2026-12-23

## ExoPlayer → SurfaceTexture → Filament OES

**Decision**: Use **Media3 ExoPlayer** with `setVideoSurface(Surface)` backed by a **`SurfaceTexture`**, and sample frames in Filament via an **external OES texture** (`GL_TEXTURE_EXTERNAL_OES` / `Texture.Sampler.SAMPLER_EXTERNAL`) on the existing curved panel material.

**Rationale**: Constitution Principle IV mandates ExoPlayer for local media and zero-copy GPU sampling—no per-frame `ImageReader` RGBA readback. ExoPlayer renders directly to a producer `Surface`; Filament consumes the consumer `SurfaceTexture` on the render thread after `updateTexImage()`.

**Alternatives considered**:

| Approach | Rejected because |
|----------|------------------|
| `ImageReader` + upload 2D texture each frame | CPU readback; violates IV |
| Canvas / bitmap on panel | Not zero-copy; wrong for video |
| Separate `VideoView` in Presentation | Bypasses Filament curved mesh |
| Hardware decoder to ByteBuffer | Same readback problem |

**Threading**:

- ExoPlayer on a dedicated **`HandlerThread`** (`PanelVideoPlayer`).
- Filament `onFrame` on Presentation **Choreographer** thread: call `surfaceTexture.updateTexImage()`, push transform matrix to material, then `renderer.render`.
- ExoPlayer MUST NOT call Filament APIs; cross-thread handoff via `Surface` only.

## Filament material for external video

**Decision**: Add a **custom Filament material** (`.mat` → `.filamat`) with `sampler type:samplerExternal`, **unlit**, sampling `texture` parameter bound to a Filament `Stream` built from the `SurfaceTexture`.

**Rationale**: Ubershader from gltfio is optimized for glTF albedo maps, not live external video. Filament’s external sampler path is the supported OES integration (see Filament `Stream` / video sample patterns).

**Alternatives considered**:

| Approach | Notes |
|----------|--------|
| Keep blue ubershader + CPU blit | Rejected (IV) |
| Multiple pass compositor | Overkill for M2 |

**Lifecycle**: Create `Stream` + `Texture` when panel mesh is ready; on teardown: pause ExoPlayer, release Surface, destroy Stream/Texture before `Engine` shutdown (mirror M1 `FilamentScene.destroy()` ordering).

## Bundled sample asset

**Decision**: Ship **`res/raw/spatial_m2_sample.mp4`** — H.264 + AAC, ≤720p, 15–30 s loop, &lt;5 MB.

**Rationale**: FR-005 first-run without storage permissions; predictable decoder path on S23.

**Alternatives**: Generated solid-color MP4 in repo vs downloading — bundled raw resource is simplest for hardware sign-off.

**Legal**: Use an internally generated or royalty-free clip (e.g. Filament/Android test vectors style); document source in `quickstart.md`.

## Interaction with M1 presentation lifecycle

**Decision**: **Pause** ExoPlayer when `SpatialSession.onPause()` dismisses Presentation; **resume** or restart from idle on `onResume()` if user had been playing (simple: pause on pause, user taps play to continue).

**Rationale**: Matches M1 IMU/presentation teardown; avoids decoding to a dead surface when HDMI id churns.

**Display hot-swap**: On `SpatialSession` display id change, teardown `FilamentScene` (existing M1 behavior); `PanelVideoPlayer` survives on activity scope and re-binds surface when new `FilamentScene` mounts.

## Compose controller transport

**Decision**: Extend **`ControllerScreen`** with play/pause **`IconButton`** and **`MediaPlaybackState`** line (playing / paused / error). ViewModel calls `PanelVideoPlayer` via repository interface.

**Rationale**: Principle II — all 2D controls on Compose; no blocking on render thread.

## Mock IMU flavor

**Decision**: Same `PanelVideoPlayer` + OES path; mock only affects pose source (unchanged from M1).

**Rationale**: SC-004 parity; CI/desk smoke without glasses.

## Performance targets (implementation)

- Target **display refresh** cadence on HDMI (typically 60 Hz); avoid binding work on UI thread.
- Use `ExoPlayer` `VIDEO_SCALING_MODE_SCALE_TO_FIT` and UV mapping on curved mesh (default 0–1 UVs from M1 panel).
- Spot-check memory over 5 min loop per SC-005 (`dumpsys meminfo`).

## References

- Constitution Principles **III** (Filament), **IV** (ExoPlayer + OES), **VII** (do not starve IMU with media threads).
- M1: `specs/001-m1-foundation-slice/` — `SpatialPresentation`, `FilamentScene`, `HeadPoseCamera`.
- Filament: external texture / `Stream` documentation (google/filament samples).