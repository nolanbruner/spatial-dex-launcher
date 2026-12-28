# Implementation Plan: M4 Input Injection

**Branch**: `003-vr-desktop-prep` (continues VR desktop arc) / feature dir `004-m4-input-injection`

## Goal

Make the phone trackpad a usable pointer for the focused VirtualDisplay: low-latency elevated inject, clear privilege UX, and reliable DOWN/MOVE/UP mapping.

## Approach

| Layer | Choice |
|-------|--------|
| Boundary | All inject via `InputInjector` + `PrivilegeGateway` (`:privilege`) |
| Primary path | Shizuku → `IInputManager.injectInputEvent` with `MotionEvent.setDisplayId` |
| Fallback | Existing `input --display … motionevent\|tap` shell |
| UI | Improve trackpad pointer lifecycle (last coords on UP); show inject status |

## Out of scope (later)

- Filament gaze hit-test
- BT mouse / gamepad
- M5 second Filament panel

## Success

On S23 + Pro 2 with Shizuku granted and Settings on the panel, drag/tap on the controller trackpad moves/clicks UI on the VirtualDisplay with perceptible latency better than shell-only.
