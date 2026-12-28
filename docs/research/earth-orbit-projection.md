# Earth Orbit Projection

## References

- [NASA ISS reference](https://www.nasa.gov/reference/international-space-station/):
  370-460 km altitude and 51.6 degree inclination. IA uses a 400 km reference.
- [NASA satellite orbit catalog](https://science.nasa.gov/earth/earth-observatory/catalog-of-earth-satellite-orbits/):
  geostationary orbit follows Earth's rotation above the equator, approximately
  36,000 km above the surface. IA uses 35,786 km for the elevator terminal.
- [ISS horizon photograph](https://www.nasa.gov/image-article/earths-horizon-above-pacific-ocean-off-coast-of-chile/).
- [NOAA GOES full disk imagery](https://www.nesdis.noaa.gov/news/exciting-imagery-available-the-new-goes-east).

For a spherical Earth with mean radius R = 6,371 km and observer altitude h,
the apparent angular diameter is `2 asin(R / (R + h))`.

| Altitude Above Surface | Angular Diameter | Horizon Below Local Horizontal |
| --- | --- | --- |
| 100 km | 159.828 degrees | 10.086 degrees |
| 400 km | 140.415 degrees | 19.793 degrees |
| 2,000 km | 99.119 degrees | 40.441 degrees |
| 35,786 km | 17.384 degrees | 81.308 degrees |
| 50,000 km | 12.979 degrees | 83.511 degrees |

An ISS observer normally sees a cropped surface and curved horizon, rather than
a small complete globe. A perspective camera projects an off-axis sphere to a
conic; its silhouette is not required to remain a screen-space circle. Camera
rotation must preserve world directions and angular distances. The visible crop
and projected curvature may change, but the sphere must not follow the camera.

## Diagnosed Defects

1. `astraSkyRay` converted perspective rays to stereographic rays using the camera
   forward vector. Sky objects consequently used a different projection from
   station blocks, and changed relative positions as the camera rotated.
2. The native sky accepted camera translation through homogeneous `w = 1`.
   Translational view bob could move the background.
3. Ascent used an artificial 25,000-unit radius and capped height at 1,536 units.
   RocketFlow and native rendering also switched to the orbital solution at
   different points.
4. Elevator terminals inherited the ordinary station's 400 km observation.
   Cabin globe height and atmosphere fades used different travel coordinates.
5. Component-wise interpolation could take body centers through the reference
   sphere. Orbital texture detail also depended on packet activation rather than
   apparent range.
6. The first elevator observation replaced the synthetic Sun immediately. On
   descent, losing that observation could switch it back just as abruptly.
7. At a 110-degree field of view, interpolating directions across the native
   sky cube exceeded the ray error budget on Intel Iris Xe. NeoForge also
   supplies an empty pose stack at the end of the sky pass.

## Implementation

- The native sky draws one full-screen triangle. `SkyProjection` inverts the
  mapping from a world direction to clip x, y and w. The fragment shader
  reconstructs each ray from its screen coordinates, preserving rotation and
  omitting translation even when the projection contains camera bob.
  Forge supplies camera rotation in the event pose stack. NeoForge supplies
  it in the event model-view matrix. Cabin attitude is applied once to a copy
  of the view. RocketFlow uses the inverse projection and view supplied by Iris.
- `EarthViewScale` maps compressed ascent and elevator distance to metres. A
  Hermite join matches height and slope at the orbital handoff. Atmosphere fades
  use the inverse mapping for elevator observers.
- Ordinary Earth stations use 400 km. Elevator terminal observations use a fixed
  geographic observer at 35,786 km, rotating with Earth. Public orbit observers
  include their vertical offset from the dimension entry point on both loaders.
- Server scene observations remain authoritative for station and ferry flights.
  Body centers are expressed in each body's radius units. Directions interpolate
  along great circles; distances interpolate logarithmically.
- Earth terrain detail depends on apparent range, so activating the first station
  packet does not by itself change the surface texture.
- `SkySceneTimeline` receives the last displayed view on an authorized Earth
  handoff. A 150-tick smooth transition is independent of the regular 20-tick
  observation interval. A missing observation expires after 80 ticks. Old sequence
  numbers, unrelated dimensions and distant station slots cannot replace this view.
- `FlightSky` carries the source clock through the position handshake. Shader
  reloads reset camera history without resetting the clock. A failed change,
  unrelated respawn or disconnect cannot initiate a flight on its own.
- The native view already includes cabin rotation. RocketFlow rotates lighting
  into the cabin frame and maps texture coordinates back to exterior space for
  stars, clouds and terrain, including the window pass. Solar discs use cross
  products and a forward-hemisphere test to avoid small-angle cosine collapse.

## Flight boundary

Forge adopts the prepared level when its server commit matches the route. A
return from the built-in orbit starts on the source side of a descending route,
including when a pilot has already stopped gliding.

NeoForge sends a one-use flight marker on supported connections immediately
before the vanilla dimension change. Only a matching source, destination and
connection can carry the previous sky. Cancellation, an unrelated respawn,
disconnect or a 100-client-tick timeout discards the marker.

During a matched change, NeoForge keeps vanilla's terrain readiness and input
handling. The waiting screen draws the last GPU colour buffer for frames without a
positioned destination render, then yields to the live view. The buffer is released
when the screen closes or the transfer aborts. After four seconds the normal
loading UI is visible even if the target is still not ready. Ordinary joins and
commands do not start this presentation.

## Verification

`verifyCelestial` runs the shared DE430 assertions and sky geometry assertions on
both loaders. GPU regression compiles the production GLSL and compares rays and
sphere masks against an independent analytic reference over camera orientation,
view bob, cabin attitude, field of view, viewport aspect and orbit altitude.
At 96 × 64 pixels the test covers 960 combinations per path, with the same
maximum absolute direction-component error of `2e-6` on both paths.

```powershell
cd forge
.\gradlew.bat :verifyCelestial -PdevShaders=false --max-workers=2 --no-configuration-cache
cd ../neoforge
.\gradlew.bat :1.21.1-neoforge:verifyCelestial --max-workers=2 --no-configuration-cache
cd ..
uv run --with moderngl --with numpy --with pillow --python 3.13 python -B -m unittest tools.tests.test_earth_projection tools.tests.test_rocketflow_visuals -v
```

Numerical and GPU tests do not establish Minecraft runtime compatibility. Runtime
results, screenshot paths and remaining limitations are recorded separately.

[2026-12-23 runtime validation and screenshots](../validation/earth-orbit-20261223/report.md).
