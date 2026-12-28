# Material XR design notes

Reference: [M3 XR accessibility](https://m3.material.io/foundations/xr/design/accessibility)

## Applied now (phone controller)

| Guideline | Implementation |
|-----------|----------------|
| ≥56dp targets | `XrTokens.MinTarget` on play, recenter, slider, trackpad |
| ≥14sp body | `ControllerTheme` typography floor |
| Surface color roles | `surfaceContainer*` / `onSurfaceVariant` (no hard-coded greys) |
| Light + dark | `isSystemInDarkTheme()` schemes |
| One-handed / recenter | Prominent **Recenter view**; trackpad is single-finger drag |
| TalkBack | `semantics` / `contentDescription` on play + trackpad |

## Spatial panels (next chrome pass)

Target the floating-orbiter look from Material XR / Android XR samples:

- Large corner radius (`XrTokens.PanelCorner`)
- Translucent `surfaceContainer` panels over passthrough/skybox
- Bottom pill navigation for Home / Feed / Library when multi-window lands
- Do not require two-handed gestures; gaze/dwell and phone trackpad remain primary

## Out of scope this branch

- Full Compose Spatial / Android XR SDK dependency (VITURE Pro 2 is Presentation + Filament, not Android XR runtime)
- System TalkBack inside VirtualDisplay foreign apps (OS-owned)
