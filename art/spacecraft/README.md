# Asterion Spacecraft Assets

Original Saturn-inspired three-stage launch vehicle, independent launch complex,
and playable command-capsule interior. Authoring scale is one Blender unit per
Minecraft block. Exterior shells use 64-sided smooth meshes; engine bells use
16 longitudinal profile sections and smooth vertex normals. Seats, instruments,
structural frames and ground equipment retain deliberately simple industrial shapes.

## Regenerate

From the repository root:

```text
python tools/build_spacecraft_assets.py
blender --background --python tools/build_spacecraft_assets.py -- --render-previews
```

The first command exports the two JSON assets and PNG textures. The Blender
command also creates `asterion_spacecraft.blend` and camera previews. In a live
Blender MCP session, execute the generator with `runpy.run_path(...,
run_name='__main__')`. The generator owns only its tagged `ROCKET_MASTER` scene;
unrelated scenes and objects are retained. Timeline frame 1 is assembled,
frame 80 demonstrates hatch/arm movement, and frame 180 shows stage separation.
The timeline is an art review, not a baked gameplay mission.

## Runtime Contract

`saturn.json` and `launch_pad.json` use schema version 1. `boxes` and `meshes`
are complementary. All complete exterior shells are in `meshes`; rendering only
boxes will omit those shells. Each mesh has triangulated indices, local positions,
smooth normals, UVs, material and stable part ID. Materials are colors except the
three instrument surfaces, which optionally reference `panel_labels.png`.
The instrument texture contains static labels and ticks; runtime draws live data.
The pixel atlas remains available for interior and ground cuboids.

Coordinates are Minecraft local X/Y/Z. Rocket positions convert from Blender
`(x,y,z)` to `(x,z-113,-y)`. Directions use `(x,z,-y)`. The pad anchor is ground
center and places the rocket at `[0,8.1,0]` relative to the pad. Rocket flight
height is 128, tank diameter 14, CM diameter 8, tower height 136 blocks.

The central seat is `[0,-1.17,0.9]`, with eye `[0,0.45,0.9]`, facing local `-Z`.
Additional seats use X -1.55 and +1.55. Cabin floor is Y -1.95. The starboard
`+X` hatch has an exterior exit at `[4.7,-1.95,0.85]`. Full simplified cabin bounds,
panel planes, hatch pivot, 5+5+1 launch engines, SPS, 16 SM RCS jets, 12 CM RCS
jets, separation planes, chute suspension points and recovery points are in
JSON metadata and `asset_manifest.json`. Glass is deliberately not an opaque
surface: five geometric window apertures retain a direct exterior sightline.

Initial hidden groups are the drogue/pilot/main parachutes and recovery equipment.
The pad has nine separate service arms, a crew white room, elevator, flame hole,
deflector trench, clamps, deluge pipes and ground console. Do not attach pad
geometry to the flying vehicle.

## Verification Boundary

Blender renders validate assembly, engine cluster, cabin sightline and hatch
walkway. Minecraft camera clipping, dynamic instrument legibility, collision,
entity animation, shader lighting and live mission behavior require runtime
verification. The asset source alone does not establish these behaviors.
