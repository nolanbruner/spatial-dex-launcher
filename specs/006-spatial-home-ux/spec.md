# Feature Specification: Spatial Home and Phone Companion

**Feature Branch**: `006-spatial-home-ux`

**Created**: 2026-12-30

**Status**: Implemented — glasses home still needs a live VITURE pass

**Input**: Rebuild the glasses home and phone app so applications float in space, the phone becomes a companion controller, and the cursor stays available for a later snap-to-header pass.

**Design reference**: [Material 3 XR design](https://m3.material.io/foundations/xr/design), [XR layout](https://m3.material.io/foundations/xr/design/layout), [XR accessibility](https://m3.material.io/foundations/xr/design/accessibility), [Android XR spatial UI](https://developer.android.com/design/ui/xr/guides/spatial-ui)

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Open onto a spatial home (Priority: P1)

When glasses are connected, the wearer sees apps floating in a spatial home instead of a full-screen icon grid. A header and a bottom toolbar stay easy to reach.

**Why this priority**: The current launcher reads as a standard phone grid. The rebuild starts by making home feel spatial and friendly.

**Independent Test**: Connect glasses, open Spatial DeX, and confirm the glasses show floating app tiles with a header and toolbar over the spatial background.

**Acceptance Scenarios**:

1. **Given** glasses are connected, **When** the session starts, **Then** the glasses show a spatial home with floating app tiles within 3 seconds.
2. **Given** the spatial home is showing, **When** the wearer looks at the glasses, **Then** apps appear as labeled floating tiles, not a dense phone-style grid.
3. **Given** the spatial home is showing, **When** the wearer searches by app name, **Then** the library filters to matching apps.

---

### User Story 2 - Launch from floating tiles (Priority: P1)

The wearer can open any phone launcher app from a floating tile. Launching still opens the current single live panel. Home returns to the spatial home.

**Why this priority**: A friendly home is only useful if every app remains reachable and launch still works.

**Independent Test**: Find an app by search or scroll, launch it, then use Home to return.

**Acceptance Scenarios**:

1. **Given** more apps than fit on the first screen, **When** the wearer scrolls or searches, **Then** every launcher app remains reachable.
2. **Given** a tile is chosen, **When** the app opens, **Then** it appears on the current workspace panel.
3. **Given** an app is open, **When** the wearer chooses Home, **Then** the spatial home returns.

---

### User Story 3 - Use the phone as a companion (Priority: P1)

While glasses are connected, the phone is a companion controller: status, permissions, Home, Back, Recenter, and a trackpad. App launching lives on the glasses home. Debug controls stay out of the main phone screen.

**Why this priority**: The phone currently duplicates the launcher and mixes debug chrome into the primary UI.

**Independent Test**: Connect glasses and confirm the phone shows companion controls rather than the app grid.

**Acceptance Scenarios**:

1. **Given** glasses are connected, **When** the phone app is open, **Then** the phone shows connection status, Home, Back, Recenter, and a trackpad.
2. **Given** glasses are connected, **When** the wearer looks at the phone, **Then** the app library is not the primary phone screen.
3. **Given** glasses are disconnected, **When** the phone app is open, **Then** the phone explains that it is waiting for glasses.

---

### User Story 4 - Keep the pointer on home (Priority: P2)

The glasses cursor stays visible on the spatial home. Hover highlights tiles and toolbar actions. Cursor jump from an open app to the header is deferred.

**Why this priority**: The pointer is still the input method. Removing or snapping it is a later pass.

**Independent Test**: Move the Bluetooth mouse or phone trackpad on the spatial home and confirm the cursor and tile hover still work.

**Acceptance Scenarios**:

1. **Given** the spatial home is showing, **When** the pointer moves, **Then** the glasses cursor remains visible.
2. **Given** the pointer is over a tile, **When** the wearer clicks, **Then** that app launches.
3. **Given** the pointer is over empty home space, **When** the wearer clicks, **Then** the click does not open a hidden app panel.

### Edge Cases

- If the app catalog is still loading, the spatial home shows a loading state.
- If no launcher apps are found, the home explains that no apps are available.
- Search with no matches shows an empty-result message.
- Privilege missing still lets the wearer browse apps; launch explains that elevated launch is required.
- Glasses disconnect returns the phone to a usable wait state and does not leave a stuck home overlay.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: Starting a glasses session MUST present a spatial home rather than a full-screen phone-style launcher grid.
- **FR-002**: The spatial home MUST list every launchable app on the phone as a labeled floating tile.
- **FR-003**: Users MUST be able to search or scroll to any listed app.
- **FR-004**: Choosing a tile MUST launch that app onto the current single live panel.
- **FR-005**: The spatial home MUST provide a header and a toolbar with Back, Home, Apps, and Recenter.
- **FR-006**: Home MUST restore the spatial home. Apps MUST focus the library or search.
- **FR-007**: Interactive targets MUST be at least 56dp, with labels at least 14sp.
- **FR-008**: The phone MUST act as a companion controller while glasses are connected, without the app grid as the primary screen.
- **FR-009**: Debug controls MUST be available from a collapsed phone settings section.
- **FR-010**: The glasses cursor MUST remain visible on the spatial home.
- **FR-011**: Clicks on empty home space MUST NOT inject into a hidden app panel.
- **FR-012**: Privileged launch MUST stay behind the existing privilege boundary.
- **FR-013**: Cursor snap from an open app to the header MUST remain out of scope for this slice.

### Key Entities

- **Spatial home**: The glasses landing surface with header, search, floating app tiles, and toolbar.
- **Floating app tile**: A launchable phone app shown as a spatial card.
- **Phone companion**: The phone screen used for status, permissions, and pointer control.
- **Live panel**: The current single app workspace opened from a tile.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: After glasses connect, the spatial home is visible on the glasses within 3 seconds.
- **SC-002**: A user can reach any launcher app from the spatial home in under 15 seconds using scroll or search.
- **SC-003**: Launching a tile opens the app on the workspace, and Home returns to the spatial home.
- **SC-004**: The phone companion can recenter, go Home, and drive the trackpad without showing the app grid as the main screen.
- **SC-005**: Empty-space clicks on the spatial home do not interact with a hidden app panel.

## Assumptions

- This slice redesigns the home launcher and phone companion only. Opening an app still uses the current single live panel.
- VITURE Pro 2 uses the existing glasses Presentation path. Material XR guides layout; the Android XR runtime is not required.
- The pointer stays visible. Cursor snap to header is a later feature.
- Hardware acceptance uses Galaxy S23 + VITURE Pro 2.

## Out of Scope

- Five simultaneous live app panels
- Pin, move, resize, or snap windows
- Android XR / Jetpack XR SDK dependency
- Removing the cursor
- Cursor jump from apps to header
- Replacing Samsung DeX
