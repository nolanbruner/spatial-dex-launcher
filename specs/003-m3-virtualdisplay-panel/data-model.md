# Data Model: M3

## PrivilegeStatus

| Field | Type | Notes |
|-------|------|-------|
| tier | Unprivileged / ShizukuDenied / ShizukuGranted | |
| message | String | Controller copy |

## LaunchableApp

| Field | Type |
|-------|------|
| packageName | String |
| activityName | String |
| label | String |
| icon | Drawable? |

## AppSurfaceState

| Field | Type |
|-------|------|
| displayId | Int (−1 if none) |
| surfaceBound | Boolean |
| packageName / label | String |
| errorMessage | String? |

## PanelSlot

| Field | Type |
|-------|------|
| id | String (`panel-a`, `panel-b`) |
| displayId | Int |
| focused | Boolean |
| packageName / label / errorMessage | |

## PanelContentMode (app)

Adds `AppSurface` alongside `PlaceholderSolid`, `VideoOes`, `Video2D`.
