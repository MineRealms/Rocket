# C-20 / LP-2 Source Assets

Reproduce from the repository root:

```text
"G:/Program Files/Blender Foundation/Blender 5.3/blender.exe" --background --factory-startup --python tools/build_c20_assets.py -- --render
```

The generator also creates the lunar modules in `art/spacecraft/orbit` and the
`assets/immersiveastra/spacecraft/lunar` resource directory. It imports the
established P-01 geometry helpers into a private module and never regenerates
P-01 or L-10 resources.

- Frame 1: assembled and closed.
- Frame 40: the side and nose pressure covers retract, with the lift at boarding elevation.
- Frame 80: stage and service separation, with the covers retracted and the lift raised.
- Named cameras: assembly, separation, pad_detail, cabin_open, cabin_interior.

All units are metres / Minecraft blocks. Each OBJ is local to its manifest
origin. Blender `(x,y,z)` becomes OBJ `(x,z,y)` with reversed winding; the
established Assimp Z reflection produces Minecraft `(x,z,-y)`. Do not reflect
the collision OBJ again.

C-20 is 52 high, with a 7-wide lower core. LP-2 foundation is 29 x 25 x 5.
Rocket engine exit sits 5.3 above pad base. Capsule floor is at rocket Y 43.35;
the side hatch aperture is 1.35 wide x 2.30 high. A one-block-wide route lies
along the starboard side of the seat and console. Each wall, door, roof panel,
pressure tank, and nozzle wall is a closed component with consistent winding
and positive volume. The forward C-20 nose collar and the lander share mating-ring geometry. The C-20 side collar is the station boarding interface.

Manifests include per-component validation, explicit triangles, origins,
hardpoints, animation pivots and seams. The current C-20 family has 5,064 triangles including recovery hardware. Glass has MTL opacity and fallback material alpha.
All collision profiles use surface fitting to preserve cabin, engine bell,
pad channel, equipment room and elevator shaft clearance.

Add `--docking-only` after the `--` separator to rebuild the collars, ascent shell and related manifests. Blender exports and dedicated-server collision fitting have been verified. Client rendering and camera inspection are separate.
These are original procedurally authored project assets; no external model or
texture download is used.
