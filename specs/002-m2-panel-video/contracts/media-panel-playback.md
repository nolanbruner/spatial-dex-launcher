# Contract: Media panel playback (Kotlin)

Package: `com.spatialdex.launcher.media`

## PanelVideoPlayer

Owns ExoPlayer lifecycle and exposes `StateFlow<MediaPlaybackState>`. Runs decoder callbacks off the UI thread.

| Method | Behavior |
|--------|----------|
| `prepare(context, source: PanelVideoSource)` | Build player, set media item, prepare (not auto-play unless specified) |
| `play()` | Start or resume; surface must be set |
| `pause()` | Pause decoding |
| `stop()` | Stop and reset to idle |
| `attachSurface(surface: Surface?)` | `setVideoSurface`; null detaches safely |
| `release()` | Activity `onDestroy`; idempotent |

**Threading**: All public methods callable from main thread; ExoPlayer worker is internal.

**Errors**: Map to `MediaPlaybackState.Error` with `PlaybackException.message` sanitized for UI.

## FilamentScene integration (render thread)

Called from existing `onFrame` only:

| Step | Action |
|------|--------|
| 1 | If `OesVideoSurface.ready`, `surfaceTexture.updateTexImage()` |
| 2 | Apply `getTransformMatrix` to Filament material (external texture transform) |
| 3 | `HeadPoseCamera.applyWorldLock` then `renderer.render` (unchanged order) |

**Rule**: Never call `updateTexImage` from ExoPlayer thread.

## ControllerViewModel

| Action | Calls |
|--------|-------|
| Play/pause toggle | `PanelVideoPlayer.play()` / `pause()` |
| Display state | Existing `GlassesConnection` + `MediaPlaybackState` |

Compose MUST NOT hold `Surface` or `ExoPlayer` references.