# Feature Specification: M4 Input Injection

**Status**: Binder + shell inject wired; hardware validation pending (T006)

## Goal

Phone trackpad (and later BT pointer) drives the focused VirtualDisplay via an audited injector.

## Delivered

- `InputInjector` API with normalized UV coordinates
- Compose trackpad with correct DOWN/MOVE/UP + inject status line
- Elevated path gated on `PrivilegeGateway.isElevated()`
- **Primary**: Shizuku → `IInputManager.injectInputEvent` + `MotionEvent.setDisplayId`
- **Fallback**: shell `input --display … motionevent|tap`
- `PrivilegeGateway.execShell` shared with `am start --display`

## Remaining (polish / later)

- Hit-test from Filament mesh UV for gaze+click (optional)
- Map long-press to BACK / scroll
- Hardware sign-off on S23 + Pro 2 (T006)

## Hardware check

1. Shizuku **granted**, Desktop app open on panel (`slots=1/2`).
2. Controller shows `inject=ok path=Binder` (or `Shell`) while using trackpad.
3. Drag / tap moves/clicks UI on the VirtualDisplay.
4. Without Shizuku: `path=LoggedOnly`; no crash.
