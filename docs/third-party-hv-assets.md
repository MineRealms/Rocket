# HV Asset Attribution

## GTOCore Energetic Photovoltaic Texture

- Upstream: [GregTech-Odyssey/GTOCore](https://github.com/GregTech-Odyssey/GTOCore).
- Verified local repository: `H:/MinecraftMods/GTOCoreGithub/GTOCore`.
- Commit: `b58618ffdc40741b2b70091e4385bb71e6935d20`.
- Original path: `src/main/resources/assets/gtocore/textures/block/energetic_photovoltaic_block.png`.
- Project destination: `forge-1.20.1-47.4.29-mdk/src/main/resources/assets/immersiveastra/textures/block/hv_photovoltaic_panel.png`.
- SHA256, identical source and destination: `566b52112132b2278a7240daff19e252d78aa84a6428358eeb74831df439aaf0`.
- Modification: none; the PNG is copied byte-for-byte under a project-specific filename.
- Attribution: GTOCore contributors. The upstream repository distributes this asset under its GNU Lesser General Public License, version 3.
- [Exact upstream file](https://github.com/GregTech-Odyssey/GTOCore/blob/b58618ffdc40741b2b70091e4385bb71e6935d20/src/main/resources/assets/gtocore/textures/block/energetic_photovoltaic_block.png).
- [Upstream license at the recorded commit](https://github.com/GregTech-Odyssey/GTOCore/blob/b58618ffdc40741b2b70091e4385bb71e6935d20/LICENSE); [LGPLv3 text](https://www.gnu.org/licenses/lgpl-3.0.html) and [incorporated GPLv3 text](https://www.gnu.org/licenses/gpl-3.0.html).

Relevant identification from the upstream `LICENSE`:

> GNU LESSER GENERAL PUBLIC LICENSE
> Version 3, 29 June 2007

The upstream license incorporates GPL version 3 with LGPL additional permissions. Preserve this attribution and the referenced license terms when redistributing the copied texture. No closed `gtolib` asset or code was used in this batch.

## Original HV Geometry

P-01/LP-0 and L-10/LP-1 collision sources are derived from the project's authored visual assets. `tools/build_hv_collision_assets.py` removes only OBJ material declarations; part-local vertices, faces, UVs, normals, and winding are preserved. The server manifest uses the visual manifests' `origin_minecraft` as each part's center. The generator applies no coordinate transform.

The complete pad/channel and service assemblies use surface fitting; individual closed support and tank meshes may use solid fitting. Hidden recovery parachutes with `collision: none` are excluded. No assembled duplicate model is exported. Numerical validation does not establish native Assimp fitting or gameplay collision behavior.
