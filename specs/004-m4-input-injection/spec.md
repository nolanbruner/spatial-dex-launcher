# Feature Specification: M4 Input Injection

**Status**: First elevated path wired (Shizuku shell `input --display`)

## Goal

Phone trackpad (and later BT pointer) drives the focused VirtualDisplay via an audited injector.

## Delivered

- `InputInjector` API with normalized UV coordinates
- Compose trackpad pad calling `SpatialSession.injectTrackpad`
- Elevated path gated on `PrivilegeGateway.isElevated()`
- Shizuku shell: `input --display <id> motionevent DOWN|MOVE|UP x y` with `tap` fallback
- `PrivilegeGateway.execShell` shared with `am start --display`

## Remaining (M4 polish)

- Direct `IInputManager.injectInputEvent` binder (lower latency than shell)
- Hit-test from Filament mesh UV for gaze+click (optional)
- Map trackpad pressure / long-press to BACK / scroll

## Hardware check

1. Shizuku **granted**, Desktop app open on panel (`slots=1/2`).
2. Drag on phone trackpad — UI under finger should respond on the VirtualDisplay.
3. Without Shizuku: inject logs only; no crash.
