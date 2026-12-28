# Feature Specification: M5 Multi-Window Desktop

**Status**: Slot manager scaffolded; single Filament mesh

## Goal

Two+ world-locked app panels with focus stealing input.

## Delivered in this prep branch

- `MultiPanelManager` with max 2 slots, focus, launch-on-slot
- Controller UI: focus buttons, reserve second slot

## Remaining

- Second Filament panel entity + second OES material instance
- Place/curve/distance controls
- Pause off-angle VirtualDisplays for GPU budget
