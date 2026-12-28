# Research: M3 VirtualDisplay

## Decisions

1. **VirtualDisplay flags**: `PUBLIC | PRESENTATION` so foreign activities can target the display id.
2. **Launch**: `ActivityOptions.setLaunchDisplayId` from app process; Shizuku elevates reliability.
3. **OES slot**: Reuse `ExternalPanelSurface` shared with ExoPlayer (M2.5).
4. **Budget**: `MAX_CONCURRENT = 2` VirtualDisplays.
