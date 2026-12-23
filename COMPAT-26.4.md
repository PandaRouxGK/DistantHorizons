# Distant Horizons 26.4 compatibility notes (Cubism, Sable, Immersive Portals Revamped)

This branch adds compatibility with Cubism, Sable and Immersive Portals Revamped on Minecraft 26.4.1.
All access to those mods uses reflection; no code is copied from them.

## Shaders that fail on 26.4 (Blaze SSAO and DH fog)

On 26.4.1 the Veil/Blaze shader compiler rejects two DH shaders:

- `distanthorizons:ssao/blaze/frag`: `Couldn't parse GLSL ... syntax error, unexpected RIGHT_BRACE, expecting COMMA or SEMICOLON` (line 75, `float rotatePhase = dither * TAU;`). Loading then fails with `Couldn't preload shader distanthorizons:shaders/ssao/blaze/frag.fsh`, `Failed to find or load pipeline distanthorizons:ssao_render`, and DH disables its renderer.
- `distanthorizons:fog/blaze/frag`: Veil fails while iterating the GLSL node list (`body is null`).

Fog source fix (in this branch): `fog/blaze/frag.fsh` used forward declarations (function prototypes without a body), which the 26.4 Veil GLSL tree writer cannot handle (`this.body` is null). The prototypes were removed and the helpers reordered so each is defined before use, with `main()` last. The pipeline now compiles, including in Immersive Portals portal views where vanilla fog forces DH fog on even with `enableDhFog = false`.

SSAO source fix (in this branch): the 26.4 Veil GLSL tree writer drops the semicolon after a postfix increment used as a statement (`sampleCount++;` became `sampleCount++`), which glslang rejected as `unexpected RIGHT_BRACE, expecting COMMA or SEMICOLON`. In `ssao/blaze/frag.fsh` the loop condition no longer calls `clamp(...)`, the redeclared `offset`/`const in` were removed, helpers are defined before `main()`, and the counter is incremented with `sampleCount = sampleCount + 1;`. The rewritten shader passes `glslangValidator -S frag`, and the game log has no SSAO shader or pipeline errors with `enableSsao = true`.

Recommended config unless testing the shaders:

```toml
[client.advanced.graphics.quality]
    enableSsao = false

[client.advanced.graphics.fog]
    enableDhFog = false
```

## Immersive Portals Revamped portal views

A portal view renders the destination level with a virtual camera. DH now renders destination LODs in that view:

- Portal views use the destination camera position from the shared camera render state (not the main overworld camera).
- The destination level's LOD quad tree is ticked around the portal view camera (`ClientApi.tickPortalViewLevel` / `IDhClientLevel.clientTickAt`), because normal client ticks skip levels the player is not in.
- Vanilla fog stays enabled during actual portal traversal only; portal destination views follow DH's fog setting, like the main view.

Note for test portals: the Nether destination Y must be a valid Nether Y. Cubism shifts portal destination Y; setting the portal destination with cube Y 79.5 placed it at Nether Y -48.5 (below the Nether), which rendered only the red Nether fog clear color. Setting cube Y 192 gives Nether Y 64 and the portal view shows the Nether terrain and LODs. The same shift applies to `portal tp` in this world (Y 64 became Nether Y -64).

Validated in game with a 4x5 portal and distance 2.5:

- Portal view draws the Nether terrain, lava sea and lava falls in depth; log `Cubism render ... the_nether, sections drawn [4-6], other-face or non-terrain sections hidden [396]`. The low drawn count comes from Cubism's face-wedge cull plus sparse Nether LOD data; the hidden count dominates.
- Test with `enableSsao=true` and `enableDhFog=true`: portal view renders with SSAO and DH fog, no shader errors in the log.
- Walk-through on the command-made test portal: blocked at the portal plane (stops 0.3 blocks before it, no teleport log) while the portal has `crossPortalCollisionEnabled=true`. Toggling the portal with `/portal toggle crossPortalCollisionEnabled` to `false` makes the same walk cross in about 3 s: log `Client Teleported Statically`, player arrives in the Nether at `(26.5, 61.0, 14.3)` on the arrival floor. With collision on, the same block happens with a clear air destination at Y 100, so the blocker is IPR cross-portal collision (`PortalCollisionHandler`) on this command portal, not DH and not missing destination blocks. The known-good PackFinal portal could not be reached for a clean control run because command teleports there land folded by the Cubism cube coordinate shift.
- Config used for the portal-view and walk-through captures: `enableSsao=true`, `enableDhFog=true`; no shader errors. Final test config is left at `enableSsao=true`, `enableDhFog=true`.
- Captures: `dh-m7-portal-before-walk.png` (portal view from the overworld before walking), `dh-m7-nether-after-walk.png` (main Nether view right after the walk-through), `dh-m7-after-walk-collision-off.png` (arrival with collision disabled).
- Natural portal control: an obsidian 4x5 frame built and lit in game with flint and steel (no `/portal` command) creates the vanilla-style `NetherPortalEntity` pair `overworld (160.0, 67.5, -0.5) <-> the_nether (21.0, 37.5, 0.5)`. Walking through it with `crossPortalCollisionEnabled` left at its default `true` and with `enableSsao=true`, `enableDhFog=true` works: crossed in 1.94 s, log `Client Teleported Statically`, arrival at Nether `(20.78, 33.875, -0.82)` on the ground, no shader error. So the collision block is specific to the `/portal make_portal` + `set_portal_destination` test portal, not to normal in-game portals.
- PackFinal control was not completed: the copied world opens and lists the known portals, but command teleports land at folded cube coordinates and cannot reach the known portal. The control is done on the test world's natural portals.
- Nether LOD sections drawn stay at 4-6 (`other-face or non-terrain sections hidden [396]`). The cause is the Cubism single-face wedge cull plus sparse Nether LOD data around the destination, not the portal opening size. The Cubism face cull was left unchanged.

Recommended config for this stack: `enableSsao=true`, `enableDhFog=true` (tested together in portal views and after a walk-through, no shader errors).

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
- Fine LODs near edges: the LOD quad tree also measures detail distance from the camera position mirrored across each shared seam into the neighbor face (`SharedApi.getFoldedSeamCameraBlock`), taking the finer of player and seam-camera distance, so neighbor-face sections near the edge load at fine detail. Child detail is clamped so the tree stays monotonic near face boundaries.
