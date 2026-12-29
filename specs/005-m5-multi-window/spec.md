# Feature Specification: M5 Spatial Desktop

**Feature Branch**: `005-m5-multi-window`

**Created**: 2026-12-28

**Status**: Phase 1 in progress — desktop shell

**Input**: User description: "Launch up to 5 apps at the same time on the virtual desktop, with a toolbar and app shortcuts, pin windows, and navigate to every app on the phone. The app should open onto a virtual desktop with apps laid out in a friendly UI. Use Material XR components. This is multi-phase; first render the desktop and the prep that phase needs."

**Design reference**: [Material 3 XR overview](https://m3.material.io/foundations/xr/design/overview), [XR layout](https://m3.material.io/foundations/xr/design/layout), [XR components](https://m3.material.io/foundations/xr/components)

## Product phases

| Phase | Outcome |
|-------|---------|
| **1 — Desktop shell** | Session opens on a friendly desktop: all phone launcher apps, search, shortcut strip, and a bottom toolbar. Glasses and phone both show it. |
| **2 — Live windows** | Launch up to 5 apps as separate panels; toolbar/shortcuts open or focus them. |
| **3 — Pin and arrange** | Pin windows so they stay in the workspace; close unpinned windows without losing pinned ones. |
| **4 — Window chrome** | Per-window orbiters, focus, and multi-window pointer targeting. |

This spec’s P1 stories are Phase 1. Later phases stay listed so the desktop shell does not paint us into a corner.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Open onto a virtual desktop (Priority: P1)

When glasses are connected, the wearer sees a virtual desktop instead of a blank or video-only panel. Apps are laid out in a friendly grid on a spatial panel, with a toolbar that stays easy to reach.

**Why this priority**: The user asked to render the desktop first. Later windowing has nowhere to land without this home surface.

**Independent Test**: Connect glasses, launch Spatial DeX, and confirm the glasses and phone both show the desktop home with app icons.

**Acceptance Scenarios**:

1. **Given** glasses are connected, **When** the spatial session starts, **Then** the glasses show a desktop home with a spatial panel and bottom toolbar within 3 seconds.
2. **Given** the desktop is showing, **When** the user looks at the glasses, **Then** launcher apps appear as labeled icons, not a truncated debug list.
3. **Given** the desktop is showing, **When** the user searches by app name, **Then** the grid filters to matching apps.

---

### User Story 2 - Browse and launch any phone app (Priority: P1)

The user can navigate to every launchable app on the phone from the desktop and open one onto the current workspace panel.

**Why this priority**: A desktop that only lists a dozen apps cannot replace the phone launcher.

**Independent Test**: Open the desktop, find an app that was previously hidden behind “+N more”, launch it, and confirm it opens on the glasses panel.

**Acceptance Scenarios**:

1. **Given** the phone has more than 12 launcher apps, **When** the user opens the desktop, **Then** every launcher app is reachable by scroll or search.
2. **Given** the desktop is showing, **When** the user chooses an app, **Then** that app opens on the workspace and the desktop can be brought back from the toolbar.

---

### User Story 3 - Use a familiar toolbar and shortcuts (Priority: P1)

A bottom toolbar provides Home, Apps, and Recenter. A shortcut strip shows a small set of apps for one-tap launch.

**Why this priority**: Material XR places navigation in orbiters so the main panel stays readable.

**Independent Test**: From an open app, tap Home on the toolbar and confirm the desktop returns; tap a shortcut and confirm that app launches.

**Acceptance Scenarios**:

1. **Given** an app is open on the panel, **When** the user chooses Home, **Then** the desktop home is visible again.
2. **Given** the desktop is showing, **When** the user chooses Recenter, **Then** the view recenters.
3. **Given** shortcuts are visible, **When** the user chooses a shortcut, **Then** that app launches.

---

### User Story 4 - Run up to five apps (Priority: P2, Phase 2)

The user can launch up to five apps at the same time and switch among them from the toolbar.

**Why this priority**: This is the stated desktop capacity, after the home shell exists.

**Independent Test**: Launch five different apps and confirm all five stay open.

**Acceptance Scenarios**:

1. **Given** four apps are open, **When** the user launches a fifth, **Then** all five remain available.
2. **Given** five apps are open, **When** the user tries to launch a sixth, **Then** the desktop refuses and explains the limit.

---

### User Story 5 - Pin windows (Priority: P3, Phase 3)

The user can pin a window so it stays in the workspace while other windows open and close.

**Why this priority**: Pinning is a window-management feature that needs live multi-window first.

**Independent Test**: Pin one window, open another, close the unpinned window, and confirm the pinned window remains.

**Acceptance Scenarios**:

1. **Given** a window is pinned, **When** the user closes other windows, **Then** the pinned window stays open.
2. **Given** a window is pinned, **When** the user unpins and closes it, **Then** it leaves the workspace.

---

### Edge Cases

- If the app catalog is still loading, the desktop shows a loading state instead of an empty grid.
- If no launcher apps are found, the desktop explains that no apps are available.
- Glasses disconnect returns the phone to a usable desktop/controller and does not leave a stuck home overlay.
- Search with no matches shows an empty-result message.
- Launch failure keeps the desktop visible and shows the error.
- Privilege missing still lets the user browse apps; launch explains that elevated launch is required.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: Starting a glasses session MUST present a desktop home rather than requiring the user to hunt through a debug controller.
- **FR-002**: The desktop MUST list every launchable app on the phone, with name and icon.
- **FR-003**: Users MUST be able to search or scroll to any listed app.
- **FR-004**: Users MUST be able to launch an app from the desktop grid or shortcut strip.
- **FR-005**: The desktop MUST provide a toolbar with Home, Apps, and Recenter.
- **FR-006**: Home MUST restore the desktop without ending the glasses session.
- **FR-007**: Desktop targets MUST meet Material XR size guidance: at least 56dp actions and 14sp labels.
- **FR-008**: The glasses desktop MUST use a spatial-panel layout: grouped content, rounded panel, toolbar orbiter below the panel.
- **FR-009**: Phase 1 MUST keep the live panel budget ready for 5 apps, even though only one live app panel is required to launch in this phase.
- **FR-010**: Privileged launch MUST stay behind the existing privilege boundary.
- **FR-011**: Later phases MUST be able to add multi-window, pin, and per-window chrome without replacing the desktop home.

### Key Entities

- **Desktop home**: The landing surface with apps, search, shortcuts, and toolbar.
- **Launcher app**: A phone app the user can open from the desktop.
- **Shortcut**: A one-tap app entry on the desktop.
- **Toolbar**: Global desktop actions.
- **Live panel budget**: Up to 5 concurrent app windows in later phases.
- **Pinned window**: A window that stays until the user unpins or closes it.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: After glasses connect, the desktop home is visible on the glasses within 3 seconds.
- **SC-002**: A user can reach any launcher app on the phone from the desktop in under 15 seconds using scroll or search.
- **SC-003**: Launching an app from the desktop opens it on the workspace, and Home returns to the desktop.
- **SC-004**: Toolbar actions are at least 56dp and labels remain readable at 14sp or larger.
- **SC-005**: Phase 1 does not reduce the planned live-window capacity below 5 for later phases.

## Assumptions

- “All applications” means every app that appears in the phone’s launcher, not background-only packages.
- VITURE Pro 2 uses the existing glasses Presentation path. Material XR guides layout and components; the Android XR runtime is not required.
- Phase 1 launches onto the current single live panel. Five simultaneous windows and pinning are later phases.
- The phone remains the precision controller; the glasses show the same desktop home.
- Default shortcuts are the first apps in the catalog until the user can pin favorites.
- Hardware acceptance uses Galaxy S23 + VITURE Pro 2.

## Out of Scope for Phase 1

- Five simultaneous live app panels
- Pin, move, resize, or snap windows
- Android XR / Jetpack XR SDK dependency
- Gaze-only navigation
- Replacing Samsung DeX

## Remaining work

- TODO: fix mouse tracking from escaping onto the phone app (top and bottom of phone still show cursor).
- TODO: improve desktop UI/UX.
- TODO: fix back button to undo changes, back navigate.
- TODO: cleanup Filament teardown on HDMI unplug (`base_unlit_opaque` instance still alive).
- TODO: cleanup hidden-API VirtualDisplay inject (`setDisplayId` blocked on this Samsung build).
- TODO: cleanup Shizuku recovery after the privileged process dies.
- TODO: align this spec with the current launcher (search was removed; FR-003 / SC-002 still mention search).
