# ROCKET local shader extension

This directory contains only the ROCKET-authored extension. Supply the existing
RocketFlow_Local pack separately; its source is not redistributed here.

Copy the unmodified pack to `.local-cache/shaderpacks/RocketFlow_ROCKET`, then run:

```powershell
python -B tools/install_rocket_shader.py
```

The installer patches that local copy and deploys it to
`.local-cache/production/client/shaderpacks/RocketFlow_ROCKET`. Both paths can be
overridden with `--source` and `--destination`, within `.local-cache`. It validates
all patch anchors before writing and can be run repeatedly. When changing the
installer's patch snippets, refresh the local source from the original pack first.
GLSL helper changes are copied on every invocation.

The patch uses the optional Java Oculus bridge's `rocketAltitude`,
`rocketTransitionAltitude`, `rocketWorldTime`, `rocketMoonPhase`,
`rocketSpacePass`, `rocketAnimationTime`, camera basis and the
`rocketTerrain`/`rocketWorldTerrain` samplers.
The world-pass gate limits the effect to the Overworld, `immersiveastra:space`
and GCYR's `gcyr:overworld_orbit`, including shaderpack `world0` variants.
GCYR Earth orbit uses the Overworld program set and the same continuous altitude
(`physicalY - 600 + transitionAltitude`). Other GCYR planets keep their own skies.
It leaves underwater views alone. The
pack keeps responsibility for surface materials, water, shadows, low-altitude
clouds and postprocessing.

Ascent fades overhead clouds between H=180 and H=800. Atmospheric scattering
blends through the ascent, the local terrain cache appears between H=240 and
H=640. A server-generated 32 km atlas of actual FULL-chunk surface samples fills
the distant view, refining progressively and persisting in world SavedData.
H=1400 through any Space altitude keeps the same near-orbit view. This is sparse
surface LOD, not full block geometry, and does not draw detached cloud fields.
Unknown atlas cells stay neutral until actual samples arrive. The Overworld clock
supplies the ground-stage sky. H=1240 through H=1400 blends into a fixed orbital
sun direction; changing Space time cannot darken the orbital terrain or atmosphere.

Validated flight handoffs snapshot the source sky clock without retaining its
ClientLevel. While in Space, that clock advances with simulation ticks; the
Overworld's live clock is used again on return. The animation clock uses this
same timeline, so swapping to Space's fixed midnight does not restart animated
cloud/noise phases. Direct teleports and ordinary respawns do not create a
flight clock. A disconnect, configuration reset or shader reload clears it.
Atmospheric and cave fog evaluate height in the same altitude coordinate as the
orbital sky, avoiding a reset to sea-level fog at Space Y=64. Material positions
and current camera coordinates retain their physical world coordinates.

The optional Oculus camera-history mixin translates each retained camera tracker
once by the validated destination-minus-source origin translation. The next
frame therefore reprojects using actual flight motion rather than a 7936-block
coordinate jump. It does not change current camera/world coordinates or copy a
screen image. Keeping the exact RocketFlow pipeline also retains its TAA color
history, frame counter, matrices and custom-uniform smoothing state. This pack's
tonemapper uses the constant `T_EXPOSURE`, so it has no separate automatic
exposure history to migrate. Reloading shaders intentionally discards pipeline
history and starts a fresh camera-history epoch.

Run the production client for actual GPU compilation and visual validation.
Successful installation alone does not verify GLSL runtime compatibility.

Rocket and launch-pad entity IDs 52010/52011 retain authored model normals and
continuous shadow bias. The rocket's emissive exhaust path writes depth so the
late atmospheric sky pass cannot replace visible flames. Other entity materials
keep the pack's normal handling. The installer rejects conflicting entity IDs.

## Station fixtures

The installer adds station lighting to RocketFlow's diffuse pass. Oculus reads
up to six nearby powered fixture segments and their configured colors. The
extra diffuse light is limited by the existing block lightmap and by a client
line-of-sight check. In other packs, the fixtures retain normal block light,
tinted lenses and the LabPBR emissive mask.

## Planet environments

The **Astra Planet Lighting** option under Fog Settings uses the dimension's
sky and fog palette and the synchronized sunlight reading. Outdoor diffuse
light gets a configurable floor proportional to skylight. The pack retains
local block light, shadows, cave fog, and underwater effects. Both renderers
use the reported solar angular radius and eclipse fraction. Very small
stars keep a minimum display size. Jupiter's procedural belts and Saturn's
rings are drawn around the synchronized parent direction. The ring plane
uses a fixed tilt for presentation. Earth's ascent and Earth-orbit path
continue to use the existing atmospheric scattering shader.
