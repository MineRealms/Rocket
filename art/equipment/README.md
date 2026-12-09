# EVA and Handheld Equipment

Source: `tools/build_equipment_assets.py`. Rebuild with Blender 5.3:

```powershell
& 'G:/Program Files/Blender Foundation/Blender 5.3/blender.exe' --background --factory-startup --python tools/build_equipment_assets.py -- --render
```

## Outputs

- `eva_equipment.blend`: editable scene, 38 handhelds in a row, suit with six named Humanoid bones and rigid bone parenting. Frame 1 is neutral, frame 30 demonstrates opposing arm/leg motion, frame 60 returns to neutral.
- `overview.png`, `equipment_detail.png`, `suit_front.png`, `suit_back.png`, `suit_closeup.png`, `suit_articulation.png`, `cartridge_detail.png`: Cycles renders. The articulation render is captured at frame 30. The refill cartridge also has a transparent 128x128 item icon at `textures/item/eva_life_support_cartridge.png`.
- `asset_manifest.json`: exact per-model dimensions, runtime bounds, triangle counts, bone assignment, presentation origin, and per-solid validation.
- Runtime directory: `forge-1.20.1-47.4.29-mdk/src/main/resources/assets/immersiveastra/spacecraft/equipment/`. Each of 46 models has its own `.obj`, `.mtl`, 96x96 `.png` color atlas, and SpacecraftMesh-compatible `.json` fallback. A copy of the manifest is present there.

## Coordinate Contract

OBJ coordinates are `(runtime X, runtime Y, -runtime Z)`, with reflected winding and explicit face normals. The established SpacecraftMesh Z reflection restores runtime coordinates. Handheld Y points up, front faces runtime -Z, and models are approximately centered on `(0,.5,0)`.

JSON fallback `positions` and `normals` use runtime coordinates directly, without any additional Y/Z reflection. Triangle winding is restored from OBJ's reflected order. Every triangle corner is expanded to preserve flat normals and atlas UVs. JSON UV V is converted from Blender's bottom-left origin to Minecraft's direct PNG top-left origin. JSON uses one material and mesh per model; material color is white and texture is `immersiveastra:spacecraft/equipment/<id>.png`.

Suit meshes are local to their vanilla Humanoid bones, in metres: X points right, Y points down, Z points toward the back. Multiply metres by 16 only when an API expects model pixels; do not apply a second Y inversion. The visor is at negative Z. Helmet uses `head`; torso uses `body`; arms use `leftArm`/`rightArm`; legs and boots use `leftLeg`/`rightLeg`. Boots intentionally share each leg's pivot rather than an ankle pivot.

Presentation origins in Blender Z-up: head/body `(0,0,1.5)`, leftArm `(-.3125,0,1.375)`, rightArm `(.3125,0,1.375)`, leftLeg/leftBoot `(-.125,0,.75)`, rightLeg/rightBoot `(.125,0,.75)`. Runtime bone-local OBJ vertices do not include these presentation translations.

## Validation

46 models: 38 handhelds and 8 suit parts. 28,300 total triangles (5,572 suit; 22,728 handhelds), 575 individually closed solids. Every solid has zero nonmanifold boundary-edge errors and positive signed volume after normal recalculation. Each OBJ triangle has three nondegenerate UV coordinates within its atlas color tile and an explicit normalized face normal. Individual closed components may intersect deliberately at seams and fittings. The new refill cartridge contributes 2,068 triangles and 41 solids; its dimensions are 0.497002 x 0.7375 x 0.30733 metres.

Runtime verification on Forge 1.20.1 + GCYR: standard player skin, third-person suit, first-person glove, handheld sample/cartridge, creative inventory, and fallback mesh were inspected in vanilla and RocketFlow screenshots. Selected frames are under `runtime/`. Slim skins and third-party player-animation combinations still need visual verification. Gameplay checks and limits are documented in `docs/35-equipment-models-and-eva.md`; Blender renders alone are not gameplay evidence.
