# Implementation Plan: Spatial Home and Phone Companion

**Branch**: `006-spatial-home-ux` | **Date**: 2026-12-30 | **Spec**: [spec.md](./spec.md)

## Summary

Replace the full-screen desktop grid with a transparent spatial home of floating app tiles, and turn the phone into a companion controller. Keep Filament 3DoF, the current VirtualDisplay launch path, and the glasses cursor.

## Constitution Check

| Principle | Stance |
|-----------|--------|
| I Native 3DoF | Filament environment stays visible behind the spatial home |
| II Compose HUD | Home and phone companion are Compose + Material 3 |
| III Filament | No second 3D engine |
| IV Zero-copy | App content stays on the existing VirtualDisplay → OES path |
| VI Privilege | Launch still goes through `SpatialSession` / `:privilege` |
| VII Motion-to-photon | Home overlay must not block the Filament frame loop |

## Design

- `DesktopHomeScreen` becomes a transparent spatial home: header orbiter, search, floating tiles, bottom toolbar
- Home and Apps are distinct: Home restores the library, Apps focuses search
- Overlay hit testing uses header, search, library, and toolbar regions
- Empty home space still consumes the pointer so clicks do not reach a hidden panel
- Phone `ControllerScreen` is a companion: status, permissions, Home/Back/Recenter, trackpad, collapsed settings
- Cursor remains. Snap-to-header is a later TODO

## Out of scope this slice

Android XR SDK, five live VirtualDisplays, removing the cursor, cursor snap to header.
