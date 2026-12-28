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

The optional Oculus and Iris bridges supply `rocketAltitude`,
`rocketTransitionAltitude`, `rocketWorldTime`, `rocketMoonPhase`,
`rocketSpacePass`, `rocketVacuumWeight`, `rocketAnimationTime`, camera basis and the
`rocketTerrain`/`rocketWorldTerrain` samplers.
The sampler callbacks can create or refresh both maps after a scene buffer
has already been bound. Terrain uploads restore the caller's active texture
unit and its 2D binding before the bridge binds the map to its own sampler.
In a Forge test world run `python tools/flight_probe.py exec tools/probes/terrain_bindings.java`
with shaders off and again with RocketFlow active. The probe checks allocation
and refresh on texture units 0 and 3. All six checks should keep the original
binding. Allow 64 ticks for local terrain to refill before capturing the flight.

The world-pass gate limits the effect to the Overworld, `immersiveastra:space`
and GCYR's `gcyr:overworld_orbit`, including shaderpack `world0` variants.
GCYR Earth orbit uses the Overworld program set and the same continuous altitude
(`physicalY - 600 + transitionAltitude`). Other GCYR planets keep their own skies.
It leaves underwater views alone. The
pack keeps responsibility for surface materials, water, shadows, low-altitude
clouds and postprocessing.

Ascent fades overhead clouds between altitudes 320 and 1800. Atmospheric scattering
blends through the ascent. The local terrain cache appears between reference H=240 and
H=640. A server-generated 32 km atlas of actual FULL-chunk surface samples fills
the distant view, refining progressively and persisting in world SavedData.
H=720 through H=1400 blends the sampled terrain into the same procedural
Earth surface used at the station. Orbital coastlines, relief and the elevated
cloud layer are artistic approximations. The native sky, late composite and
station windows reconstruct perspective rays from the camera matrices. An
off-axis globe can have an elliptical outline, as seen through the same
perspective camera that projects the station geometry.
Unknown atlas cells stay neutral until actual samples arrive. The Overworld clock
supplies the ground-stage sky. The pack aligns its tilted sun with the observed
sun by H=1160. Window and late sky passes use that same sun direction and
angular radius while blending into the orbital sky from H=1160 to H=1510.
The H=1240 to H=1400 interval fades atmospheric fog, light shafts and bloom
before the physical dimension changes. Underwater effects stay independent.

Validated flight handoffs snapshot the source sky clock without retaining its
ClientLevel. While in Space, that clock advances with unpaused simulation ticks
when daylight progression is enabled. On return, the client waits for world time
to synchronize for up to 40 ticks. The animation clock uses this
same timeline, so swapping to Space's fixed midnight does not restart animated
cloud/noise phases. Direct teleports and ordinary respawns do not create a
flight clock. Disconnects and configuration resets clear it. Shader reloads
preserve the flight clock and discard GPU history.
Atmospheric and cave fog evaluate height in the same altitude coordinate as the
orbital sky, avoiding a reset to sea-level fog at Space Y=64. Material positions
and current camera coordinates retain their physical world coordinates.

The optional Oculus and Iris mixins translate each retained camera tracker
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

## Launch steam

The launch pad and first stage collect their render poses during entity drawing.
At Forge's AFTER_TRANSLUCENT_BLOCKS stage, one depth-tested, sorted batch blends
the steam over the existing water with depth writes disabled. Oculus 1.8 maps
the translucent emissive shader to `gbuffers_spidereyes`, which only targets
colortex0. The installer also maintains the entity path for earlier renderers.
Both recognize the 768-square atlas by the two centre alpha samples pinned in
`tools/build_launch_steam.py`, since entityId is no longer set after water.

`python -m unittest tools.tests.test_rocketflow_visuals` checks the packaged
shaders. With Pillow and ModernGL installed it also draws the atlas against
a test depth plane to check colour and occlusion. A live client is still needed
to check Forge and Oculus dispatch, water reflections and camera timing.

## Station fixtures

The installer adds station lighting to RocketFlow's diffuse pass. Oculus reads
up to six nearby powered fixture segments and their configured colors. The
extra diffuse light is limited by the existing block lightmap and by a client
line-of-sight check. In other packs, the fixtures retain normal block light,
tinted lenses and the LabPBR emissive mask.

At Earth reference heights 720 through 1400 a cool diffuse term gradually
brings out the unlit sides of the vehicle and station. Downward-facing
surfaces receive more Earth light. Close views fade in additional instrument
light within five blocks. The effect keeps ambient occlusion and excludes
water, the hand, other planetary profiles and underwater views.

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
