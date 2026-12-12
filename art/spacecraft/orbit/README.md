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
Lunar modules total 4,016 triangles. S-0 external hardware totals 1,032 triangles, including the station collar.

The S-0 files contain external solar, radiator and docking hardware. The station collar model renders on the constructed berthing block. Placed blocks define the pressure vestibule, and the station collar, C-20 nose and lander upper collar share the same mating profile.

All OBJ components pass manifold-edge, winding and positive-volume checks.
The Assimp profiles preserve the authored OBJ coordinates and use surface
fitting. Dedicated-server tests exercise both station and ship-to-ship hard capture along the authored mating axis.
