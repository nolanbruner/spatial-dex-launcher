# Contract: Filament OES panel material

## Asset pipeline

1. Author `android/app/src/main/materials/video_panel.mat` with external sampler (unlit).
2. Compile to `android/app/src/main/assets/materials/video_panel.filamat` via Filament `matc` (document command in `quickstart.md` dev setup).
3. Load at runtime: `Material.Builder().package(assets.open(...)).build(engine)`.

## Material interface (logical)

| Parameter | Type | Source |
|-----------|------|--------|
| `videoTexture` | `samplerExternal` | Filament `Texture` + `Stream` from `SurfaceTexture` |
| `uvTransform` | `mat4` | `SurfaceTexture.getTransformMatrix` each frame |

## Mesh

Reuse M1 curved panel `VertexBuffer` (position + UV0 + color). Video UVs 0–1 across panel; vertex color white.

## Panel mode switch

| Mode | Material |
|------|----------|
| M1 placeholder | Ubershader unlit blue (`FilamentScene.buildCurvedPanel` current) |
| M2 video | OES `video_panel` material on same `panelEntity` |

Switch by rebuilding `RenderableManager` material slot or swap `MaterialInstance` once at first `play()`.

## Destroy order

1. `PanelVideoPlayer.pause()` + detach surface  
2. Destroy Filament `Stream`, `Texture`, material instance  
3. Existing M1 engine teardown  

Prevents decoder writing to released GL objects.