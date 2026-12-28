# Contract: VirtualDisplay → Filament OES

## AppSurfaceSession

| Method | Behavior |
|--------|----------|
| `attachSurface(Surface)` | Create VirtualDisplay PUBLIC\|PRESENTATION into surface |
| `detachSurface()` | Release VD |
| `launch(LaunchableApp)` | `ActivityOptions.setLaunchDisplayId` + startActivity |

## FilamentScene

| Method | Behavior |
|--------|----------|
| `requestAppSurfaceActivation(onAttach, onDetach)` | Next frame builds `ExternalPanelSurface`, invokes onAttach(surface) |
| Teardown | Blocking detach of prior producer, then destroy stream/texture |

## PrivilegeGateway

| Method | Behavior |
|--------|----------|
| `start` / `stop` | Shizuku listeners |
| `refresh` / `requestShizukuPermission` | Status + grant |
| `isElevated` | ShizukuGranted only |
