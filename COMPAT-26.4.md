# Distant Horizons 26.4 compatibility notes (Cubism, Sable, Immersive Portals Revamped)

This branch adds compatibility with Cubism, Sable and Immersive Portals Revamped on Minecraft 26.4.1.
All access to those mods uses reflection; no code is copied from them.

## Shaders that fail on 26.4 (Blaze SSAO and DH fog)

On 26.4.1 the Veil/Blaze shader compiler rejects two DH shaders:

- `distanthorizons:ssao/blaze/frag`: `Couldn't parse GLSL ... syntax error, unexpected RIGHT_BRACE, expecting COMMA or SEMICOLON` (line 75, `float rotatePhase = dither * TAU;`). Loading then fails with `Couldn't preload shader distanthorizons:shaders/ssao/blaze/frag.fsh`, `Failed to find or load pipeline distanthorizons:ssao_render`, and DH disables its renderer.
- `distanthorizons:fog/blaze/frag`: Veil fails while iterating the GLSL node list (`body is null`).

Clean workaround (no DH source change, tested on this branch):

In `config/DistantHorizons.toml` set:

```toml
[client.advanced.graphics.quality]
    enableSsao = false

[client.advanced.graphics.fog]
    enableDhFog = false
```

With both off, DH renders terrain and LODs on 26.4.1 without shader errors.
A code fix would require rewriting the SSAO/fog Blaze shader sources to the syntax the 26.4 Veil compiler accepts; this is not done in this branch.

## Immersive Portals Revamped legacy `RenderStates` mixin

The old DH mixin `MixinImmersivePortalsRenderStates` targets `RenderStates.updatePreRenderInfo`, which no longer exists in Immersive Portals Revamped 2.10.8-port.1. It used to log `Immersive Portals Mixin Fail` in chat.
`AbstractImmersivePortalsAccessorCommon.logWarningIfMixinNotRunRecently()` now detects `qouteall.imm_ptl.core.render.portalview.PortalViewRenderer` and suppresses that chat warning, while still allowing the new portal-view accessor (`isRenderingViews()`); the old `PortalRendering.isRendering()` traversal guard stays active.

## Sable sub-level plotyard

Sable plots live in a far plotyard (block ~20,480,064). DH excludes Sable plot chunks through `ISableAccessor.isPlotChunk` and logs once:

`Sable sub-level plotyard detected: DH will skip its chunks and leave sub-levels out of LODs.`

Verified: no plotyard rows in the overworld DH database (`PosX/PosZ > 100000`), no world-gen errors, no Sable chunks in LODs.

## Cubism

- Cubism face strips and the space region are read through `ICubismAccessor` (reflection on `dev.cubism.cube.SeamLayout`).
- LOD sections outside the camera face strip and non-terrain chunks are hidden.
- Seam passes fold neighbor-face LOD buffers into the camera face frame using Cubism `sharesSeam` / `motion` and the per-face camera position.
