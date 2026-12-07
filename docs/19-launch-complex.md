# GT launch complex implementation plan

Updated 2026-12-08. This is the implementation plan, not a completion report.

## Contract

- Players build a broad GT foundation matching the model footprint. The required
  block structure stays below 20 blocks; the 136-block service tower is a model.
- Formation keeps every real block, block entity, inventory and GT connection.
  Only the formed site's visual and collision representation changes.
- Item/fluid/energy interfaces remain usable and identifiable in the model.
- Breaking a required block immediately invalidates the site, cancels ground
  operations, removes its model/collision contribution and restores block visuals.
- Collision follows individual structural surfaces. Open passages stay open.
  A structure's enclosing bounding box is only a spatial lookup bound.
- Closed solid components use solid fitting; cabins, shafts and intended air
  volumes must not be filled. Asset fitting occurs outside tick/render hot paths.

## Short Delivery Stages

1. Register a guarded GT launch controller and foundation pattern; preserve port
   capabilities and establish authoritative formation/invalidation lifecycle.
   Review the real GT 7.5.3 API and verify GCYR/Immersive Astra actually load.
2. Replace formed-block rendering with the launch model, preserving port access;
   install spatially indexed AssimpLoader-fitted static collisions. Validate
   walking on the deck and through the tower's open spaces, four orientations,
   block removal, chunk unload and reconnect.
3. Remodel the tower in Blender: bottom entrance, actual lift cabin, upper landing,
   boarding bridge and capsule doorway. Add lift calls, moving support/collision,
   safe stops and bridge/launch interlocks. Validate the complete walking route.
4. Fit rocket components independently. Share immutable assets; transfer component
   ownership and transform history on separation. Add moving/rotating contact and
   cabin/hatch collision before claiming a walkable flying spacecraft.
5. Connect energy, fuel and cargo to one authoritative mission panel, then verify
   a complete launch, staging, GCYR destination, reentry and landing mission.

Each stage is a separate reviewable change. Avoid a single long coding task.

## Ownership

Core GT lifecycle, rendering, model transforms, collision and movement are owned
by the primary agent. Small tools/data tasks can be assigned to OpenCode using
`opencode/hy4-flash-free`, falling back to `longcat/LongCat-2.5` on quota failure.
Generated code must be reviewed and verified before integration. At most two
delegated workers may run at once; they must not edit overlapping files.

## Immediate Tool Task

The GCYR profile currently points to production paths inside its Java argfile.
Add an explicit profile-directory option to the existing launcher and generate
arguments from structured values, preserving Java argfile escaping. Keep the
existing production default. Profile-specific natives, libraries, quick-play,
bootstrap, shader destination and launch records must all use the selected path.
Use the shared immutable asset cache. Add focused path/escaping regression checks.

## AssimpLoader Findings

The inspected source is `b1c24e7`. Existing profiles provide cached, server-owned
mesh-fitted player boxes. `physicsMode: MESH` exports triangles for a separate
physics bridge; it does not install triangle-level player contacts. Static
instances currently have a BlockPos but no moving entity transform API.
Large structures therefore need spatially partitioned collision lookup; dynamic
craft and lifts need additional support/transform handling. No whole-site AABB
or per-tick native mesh import is an acceptable substitute.

## Evidence Required

- Exact loaded mod versions and selected game directory, not just main-menu arrival.
- GCYR-present and GCYR-absent startup; actual mixin application.
- Form/unform with inventories intact and visible ports reachable.
- No ghost meshes or collision after invalidation/unload.
- Screenshot and movement checks for each delivered model/physics stage.

Pending stages remain documented until their own runtime evidence exists.

## Stage 1 Result (2026-12-08)

Implemented `immersiveastra:launch_complex`, a GT multiblock controller registered
only when GT is installed. The foundation is 64 x 56 x 8 blocks: 8,073 steel solid
casings, one controller and six ports. No blocks or inventories are consumed.
The central deck opening and intermediate support piers keep the block structure
limited to the foundation; no 136-block GT tower is required.

Coordinates below use the front-left-bottom corner as (0, 0, 0), with local +Z
pointing behind the controller. GT supports four horizontal orientations.

| Component | Local Position | Ability |
| --- | --- | --- |
| Controller | (31, 6, 0) | Ground operations |
| Item bus | (25, 6, 0) | Import items |
| Fuel hatch | (27, 6, 0) | Import fluid |
| Oxidizer hatch | (29, 6, 0) | Import fluid |
| Energy hatch | (33, 6, 0) | Input energy |
| Item bus | (35, 6, 0) | Export items |
| Recovery hatch | (37, 6, 0) | Export fluid |

The two import hatches currently accept GT fluids normally; fuel identity,
capacity and mission consumption are stage 5 work. Formation does not yet spawn a
rocket or enable the giant model. Ground commissioning is shown as pending.

Verified in `.local-cache/gcyr-client`, save `New World`:

- Forge 47.4.29, GT 7.5.3, GCYR snapshot `2c5f875`, LDLib 1.0.52.a,
  Registrate 1.3.11, Configuration 3.1.0 and ModularUI 3.3.1-SNAPSHOT loaded.
- Both GCYR takeover mixins applied, with the actual new mod jar loaded.
- GT formation: six ports, ready=true, revision 1.
- Removing a required casing invalidated in the same operation: ready=false,
  revision 2. Restoring it formed again at revision 3.
- Seven test diamonds in the input bus survived both operations.
- Clean client restart restored all six ports and all seven items, revision 4.
- Controller model resources render correctly after restart; no missing
  `launch_complex` model warnings remain.
- Right-clicking the controller opens its GT panel, showing foundation size,
  assembled state and pending ground commissioning; screenshot inspected.
- Offline Gradle build, foundation layout contract checks and ten launcher
  path/escaping checks passed.
- Dedicated Forge startup without GT, GCYR or renderer mods passed in
  `.local-cache/standalone-server`: the new space dimension answered a time
  query, then the server saved and exited with code 0. This is startup-only
  evidence, not a flight regression or a GT-absent client rendering test.

Evidence: `.local-cache/launch-foundation-runtime.json`,
`.local-cache/launch-foundation-reload.json`, `.local-cache/launch-foundation-build.log`
and the selected client's `logs/debug.log`. These local artifacts are ignored by Git.
Dedicated startup evidence is `.local-cache/validation/independent-server.json`.
This does not verify GCYR planet flight, GT-absent client startup, other orientations,
unloaded foundation chunks or any stage 2-5 behavior.

## Build And Reproduce

Compile-only GT libraries come from `.local-cache/gcyr-client/mods` by default.
On another installation, pass `-PlaunchIntegrationLibs=<directory>` containing
`gtceu-1.20.1-7.5.3.jar`, `ldlib-forge-1.20.1-1.0.52.a.jar` and
`Registrate-MC1.20-1.3.11.jar`. They are not bundled in the mod.

```powershell
# From forge-1.20.1-47.4.29-mdk
.\gradlew.bat build --offline --no-configuration-cache

# From repository root, using the installed isolated profile
python tools/launch_production_client.py --game-dir .local-cache/gcyr-client --stage-mods --validation-bridge --world "New World"
python tools/launch_foundation_suite.py --resume

# With the prepared isolated server profile, no GT/GCYR installed
python -c "import sys; sys.path.insert(0,'tools'); import validate_independent_server as v; v.PROFILE=v.ROOT/'.local-cache/standalone-server'; v.main()"
```

For a fresh isolated world, `python tools/launch_foundation_suite.py` builds at
Y200-207 after checking every required destination is empty. It refuses an
occupied site and any client outside the selected validation directory.
The pre-existing production profile and its old `rocketmod` saves are not a
namespace migration test. Do not install both old and renamed mod jars together.
