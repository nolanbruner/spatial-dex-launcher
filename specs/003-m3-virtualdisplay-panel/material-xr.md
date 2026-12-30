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

## Spatial panels (desktop home)

Reference: [Material XR overview](https://m3.material.io/foundations/xr/design/overview)

- Spatial panel, 32dp corners (`XrTokens.PanelCorner`)
- Content grouped on `surfaceContainerHigh`
- Bottom toolbar orbiter, 20dp offset (`XrTokens.OrbiterOffset`): Home / Apps / Recenter
- ≥56dp targets, ≥14sp labels
- VITURE uses Presentation + Filament, not the Android XR runtime

## Out of scope this branch

- Full Compose Spatial / Android XR SDK dependency (VITURE Pro 2 is Presentation + Filament, not Android XR runtime)
- System TalkBack inside VirtualDisplay foreign apps (OS-owned)
