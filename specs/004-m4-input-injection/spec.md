# Feature Specification: M4 Input Injection

**Status**: Scaffolded in `:privilege` / controller trackpad

## Goal

Phone trackpad (and later BT pointer) drives the focused VirtualDisplay via an audited injector.

## Delivered in this prep branch

- `InputInjector` API with normalized UV coordinates
- Compose trackpad pad calling `SpatialSession.injectTrackpad`
- Elevated path gated on `PrivilegeGateway.isElevated()`; unprivileged logs only

## Remaining

- Shizuku `IInputManager.injectInputEvent` with `displayId`
- Hit-test from Filament mesh UV for gaze+click (optional)
