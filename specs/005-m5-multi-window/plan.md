# Implementation Plan: M5 Spatial Desktop — Phase 1

**Branch**: `005-m5-multi-window` | **Date**: 2026-12-28 | **Spec**: [spec.md](./spec.md)

## Summary

Render a Material XR-inspired desktop home on the phone and glasses, list every launcher app, and keep session/input plumbing ready for a later 5-window desktop.

## Constitution Check

| Principle | Phase 1 stance |
|-----------|----------------|
| I Native 3DoF | Filament environment stays; desktop home is a spatial panel overlay on the glasses Presentation |
| II Compose HUD | Desktop home is Compose + Material 3 |
| III Filament | No second 3D engine |
| IV Zero-copy | App content stays on the existing VirtualDisplay → OES path |
| VI Privilege | Launch still goes through `SpatialSession` / `:privilege` |
| VII Motion-to-photon | Home overlay must not block the Filament frame loop |

## Phase 1 design

- `DesktopHomeScreen`: spatial panel (32dp corners), search, shortcut strip, app grid, bottom toolbar orbiter
- Glasses: Compose overlay above Filament / 2D surface; Home shows it, launching an app hides it
- Catalog: `AppCatalog.listLauncherApps` already returns label + icon; desktop shows the full list
- `DesktopLimits.MAX_LIVE_PANELS = 5` as prep; live multi-window stays Phase 2
- Pointer: when home is visible, mouse/trackpad move the desktop cursor and tap hits the home UI

## Later phases

- Phase 2: five live panels + toolbar window switcher
- Phase 3: pin / unpin
- Phase 4: per-window orbiters and focus chrome

## Out of scope this slice

Android XR SDK, five live VirtualDisplays, pin/arrange.
