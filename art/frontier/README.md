# Frontier material sources

These are the original colour masks at the 16× scale. The vehicle panels use repeating material tiles generated directly in Python. All runtime textures live under Forge's `assets/immersiveastra/textures`.

1. Edit the colour masks here or run the corresponding source generators in `tools`. The aircraft generator also rebuilds the airframes, gun mounts and impact pod. Keep the masks in place when regenerating sprites.
2. Run `python tools/frontier_surfaces.py` with Python 3.10+ and Pillow to bake the default assets. The generator seeds each finish with the relative path. It writes base colour, LabPBR normals with full height and an independent smoothness, F0/metal and emissive map.
3. Run `gradlew -p forge frontier16ResourcePack` using the Forge wrapper. The ZIP in `forge/build/distributions` takes the same texel from every layer, preserving material IDs and the alpha channel of the specular map. The mask list plus the two frontier tile folders define the pack contents.
4. Run `python -m unittest discover -s tools/tests -p test_frontier_surfaces.py` from the project root. The archive test needs the distribution from step 3.

All mesh vertices are in sixteenths of a block. The renderer projects local coordinates onto the dominant plane per face. Adjacent cap triangles share UVs, and the texture follows moving parts. A negative opacity marks lit optics. Translucent faces use glass. Material assignments for the remaining palette are in `VehicleMesh`.
