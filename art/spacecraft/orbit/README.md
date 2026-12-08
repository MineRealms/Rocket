# HV Lunar Modules and S-0 External Hardware

`station_modules.blend` contains independently grouped transfer propulsion,
lander descent and ascent units, hatch, docking collars, solar wings and a
radiator. Reproduce with `tools/build_c20_assets.py` as described in the medium
asset README. Named review cameras include lunar_assembly, lunar_separation,
lander_hatch, lander_interior and s0_external_modules. Frames 1 / 40 / 80 mean
assembled / hatch open / ascent separation.

The lander has separate descent and ascent nozzles, four shock-supported legs,
foot pads, RCS, opening starboard hatch, landing platform and ladder. Its cabin
uses individual closed wall panels; it is not a filled collision volume.
Lunar hardpoints and every part-local origin are in lunar_asset_manifest.json.
Lunar modules total 3108 triangles; S-0 external hardware totals 624.

S-0 files contain only external solar, radiator and docking equipment. No
station habitation hull or hollow station mesh is provided: actual placed
blocks define the station volume in the runtime implementation.

All OBJ components pass manifold-edge, winding and positive-volume checks.
The Assimp profiles preserve the authored OBJ coordinates and use surface
fitting. Native fitting and in-game alignment remain runtime acceptance work.
