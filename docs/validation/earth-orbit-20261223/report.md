# Earth Orbit Rendering Validation

Date: 2026-12-23. Forge 1.20.1 / 47.4.29, Java 17, 1600 x 900.
The original station save was preserved. Runtime probes used the isolated
`Trim-QA` copy and a separate headless server directory.

## Result

Earth uses the same perspective projection as station geometry. The former
camera-relative stereographic remap was removed. Rotational camera movement
changes the visible crop of a stable sphere; translation does not move the sky.

Ordinary Earth stations use a 400 km reference altitude. Elevator terminals use
a geographic observer at 35,786 km, rotating with Earth. Compressed ascent and
elevator distances resolve to physical heights before computing the sphere.
Atmosphere fades follow the same height mapping. See the
[research and implementation notes](../../research/earth-orbit-projection.md).

## Verification

| Check | Result |
| --- | --- |
| Forge compile and `verifyCelestial` | 30,580 sky assertions and 9,475 celestial assertions passed |
| NeoForge 1.21.1 compile and `verifyCelestial` | Same assertion suites passed; final `classes` passed |
| GPU and shader package regression | 10 tests passed, including 1,920 camera/sphere combinations |
| Dedicated Forge server | Started, celestial model ready, probes passed, normal `stop`, all dimensions saved, exit 0 |
| Station service observer | ISS 399,999.999996 m; elevator 35,785,999.999999 m |
| Cabin altitude samples | 0, 512, 1,024, 4,096, 7,600, 8,128, 8,192 travel blocks produced finite observations |
| Unsupported body | Rejected with no observation |
| Ordinary station client | Native and RocketFlow at pitches 0, 20, 60/90 degrees |
| GEO client observation | Complete globe at pitch 90, off-axis at pitch 60, FOV 70 and 100 |
| Production ferry observation path | Actual mounted transient `OrbitalFerry`, `sky()`, server packet and client renderer exercised for departure and return samples |
| Elevator first/lost observation | Actual mounted cabin on ground side at 7,599/7,600; 620 client tick samples; maximum Sun step 0.8152 degrees/tick |
| Final client shutdown | Temporary entities/listener removed, view receiver and settings restored, saved normally, exit 0 |

The first dedicated probe caught a short-ID error in the new elevator branch:
`surfaceView` requires `immersiveastra:earth`, whereas station ephemeris accepts
`earth`. Both loaders were corrected and the server was restarted before the
passing probe above.

The elevator probe also confirmed the first observation previously changed the
Sun direction immediately. The final Java build blends from the displayed
direction, preserves short packet gaps and blends back on descent. At 7,599 and
7,600 blocks the measured Earth diameters were 19.79276 and 19.78830 degrees;
the top measured 17.38432 degrees. The complete trace is
[elevator-handoff.csv](elevator-handoff.csv).

RocketFlow runtime package SHA-256:
`8ace60e15eaba5330909e285566e96edbea46db10ef9611d4fac8180aac53c68`.
Iris reported `Optional.empty` for shader errors with both enabled and disabled
states explicitly checked. The FOV option 70 resolved to approximately 77
degrees in this player's state; projection uses the actual matrix.

## Screenshots

| Scene | Evidence |
| --- | --- |
| ISS, native, horizontal | [ISS-native-pitch0.png](ISS-native-pitch0.png) |
| ISS, native, looking down | [ISS-native-pitch60.png](ISS-native-pitch60.png) |
| ISS, RocketFlow, horizontal | [ISS-rocket-pitch0.png](ISS-rocket-pitch0.png) |
| GEO, native | [GEO-native-pitch90.png](GEO-native-pitch90.png) |
| GEO, RocketFlow | [GEO-rocket-pitch90.png](GEO-rocket-pitch90.png) |
| Ferry, near Earth | [Ferry-rocket-near.png](Ferry-rocket-near.png) |
| Ferry, midway | [Ferry-rocket-midway.png](Ferry-rocket-midway.png) |

## Coverage Limits

- NeoForge was compiled and numerically tested; no NeoForge game runtime was run.
- GEO screenshots used the real server observer through a temporary view fixture,
  rather than constructing a complete elevator terminal in the station copy.
- Ferry tests mounted the real vehicle and advanced its existing clock through
  selected states. They verify the production sky path, not a full booking,
  resource-consumption, destination-docking or uninterrupted flight task.
- Elevator tests used a transient configured cabin and its actual height/packet
  logic. They did not complete a booked elevator journey across dimensions.
- Shared numerical tests cover full transfer samples to seven destinations;
  these do not establish runtime gameplay completion for those destinations.
- Existing unrelated asset/JEI warnings remain in the development pack. There was
  no orbital sky shader compile error or game crash in this validation.

Runtime verification was completed before the release commit.
