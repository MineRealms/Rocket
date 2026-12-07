# Independent altitude flight

Updated 2026-12-07. This page describes the current Forge 1.20.1 implementation
and the evidence for its tested scope. Older IP architecture and runtime pages
remain historical records. Build configuration and saved-world migration are in
[Independent Forge build](16-independent-build.md).

## Scope and independence

ROCKET owns the bounded arrival preloading, readiness protocol, vehicle transfer,
and client presentation for altitude flight between Overworld and
`rocketmod:space`. It no longer uses IP or Cloth Config dependencies, portal
entities, or IP-targeting mixins. The transfer uses Forge's `ITeleporter` and the
vanilla dimension-change path; it does not create a portal.

Here, "clean-room" describes the requested independent implementation: no IP code
or dependency is reused in this route. It is not a claim of a formally isolated
clean-room process, legal review, or certification. Prior IP research documents
exist in this repository. This implementation is specific to ROCKET altitude
flight; it is not a general portal engine that renders and simulates two worlds
through arbitrary portal surfaces.

## Bounded preparation

`FlightTransferCoordinator` owns the session and authoritative readiness checks.
`ArrivalChunkLease` adds a short-lived destination region ticket and inspects
chunks already made available by normal server tick propagation. It uses
`getChunkNow`; this preparation path does not synchronously wait on
`getChunkFuture` to generate the destination on the server thread.

| Limit | Current value |
| --- | --- |
| Active sessions | At most 8 |
| Arrival radius | 2 chunks: a 5 by 5 window, 25 chunk payloads |
| Payload delivery per session | At most 2 chunks per server tick |
| Payload delivery across sessions | At most 4 chunks per server tick |
| Preparation timeout | 200 server ticks |
| Destination confirmation timeout | 100 server ticks |

The payload budgets bound packet construction and delivery in this path; they
are not a total server tick or terrain-generation time guarantee. The client
caches the 25 arrival payloads for the pending destination rather than keeping
an unrestricted second world active. Sessions release their tickets and cached
state on completion or abort; logout, configuration reload, and server stop
also reset the corresponding state.

## Prepare and handoff

1. `PREPARE` identifies the destination, session and configuration revision.
   The server starts the arrival lease and sends available chunk/light payloads
   within the budgets above. Movement is held before an unprepared boundary.
2. The client reports readiness after receiving the arrival window. The server
   arms the session only after validating that reply, delivering all payloads,
   and confirming the destination is loaded.
3. `COMMIT` precedes Forge dimension transfer. ROCKET preserves the player,
   rocket UUID and flight identity and transfers the rocket state and rider.
4. The client replays the cached arrival packets into the destination level,
   installs a temporary rocket with the same UUID to maintain the rider/camera,
   then replaces it with the server-tracked entity and restores the mount.
   Destination confirmation completes the session and releases its lease.

The default boundary is Overworld Y=8000 to Space Y=64. The translation is 7936
blocks: `spaceY = overworldY - 7936`, with the reverse mapping on return. This
preserves continuous flight altitude; it is not a zero-offset dimension swap.

RocketFlow supplies the panoramic orbital surface and atmosphere presentation.
It does not expose an IP portal view of another active world. With Oculus 1.8.0
and the exact `RocketFlow_ROCKET` pack, both physical dimensions select the same
Oculus pipeline key. This pack has one program set and uses ROCKET's altitude
uniforms for the transition. Other shader packs and dimensions keep their normal
pipeline selection. This avoids destroying and compiling the RocketFlow pipeline
on every flight handoff; it does not eliminate Minecraft's world replacement.
The reused `SodiumTerrainPipeline` also retains at most 8 GLSL conversion results
keyed by every `patchSodium` argument: program name, all stage sources, alpha
test, attribute inputs, and a snapshot of texture remappings. A cache hit is
allowed only during an active RocketFlow flight commit. The rest of terrain
shader initialization always runs. A new pipeline or changed conversion input
patches normally; the cache does not grow with the number of worlds. An earlier
experiment that skipped the whole terrain initialization method caused incorrect
materials and was rejected.

## Verified results

The local evidence files are generated validation artifacts:

- `.local-cache/validation/independent-rocket.json`: production client round trip,
  `fixturePhases: true`, `result: PASS`, IP and Cloth absent. A COAST ascent and
  REENTRY return retain player UUID, vehicle UUID, flight identity and mounting.
  The observation reports zero `ReceivingLevelScreen`/`ProgressScreen` openings,
  with sampled screens all `none`. Both legs retain the same Oculus pipeline
  object. Render-end observations cover 1,211 frames; mapped camera movement is
  +2.57/-2.51 blocks across the two crossings, compared with +2.38/-1.95 blocks
  of player altitude movement. The difference is at most 0.57 blocks; camera
  partial-tick rendering and tick-end player sampling are not identical clocks.
  Both frames remain mounted. The tracked entity's initial
  telemetry and interpolation history are seeded from the validated commit so
  replacing the provisional craft cannot interpolate from zero coordinates.
  The terrain source reuse counter increases during each leg.
- `.local-cache/validation/independent-elytra.json`: one round trip using real
  Elytra/firework state and a controlled client velocity driver; both arrivals
  retain player identity and gliding. This is a boundary fixture, not a natural
  ground-to-orbit launch.
- `.local-cache/validation/independent-safety.json`: an unmounted player at Space
  Y=-160 returns alive with unchanged health and no leaked lease/no-gravity hold,
  with both ascent configuration flags disabled. The subsequent return handoff
  opens no loading screen; the initial ordinary teleport into the fixture is
  outside that observation.
- `.local-cache/validation/independent-regressions.json`: runtime checks for bad
  configuration IDs, null items, invalid visual ranges, landing protection,
  `Long.MAX_VALUE`/stale reply rejection, skipped reply sequences, ingress burst
  limiting, and same-value configuration reload.
- `.local-cache/validation/independent-server.json`: dedicated server with only
  ROCKET and Rosetta starts, answers a Space-dimension query and exits through
  `stop` with exit code 0. This is a startup test, not multiplayer flight testing.

The client records chunk/entity installation at approximately 2.9 ms outbound
and 6.8 ms on return. These measure the handoff installation work, not total
frame duration, renderer rebuilds, shader compilation, network delay, or the
end-to-end time spent preparing the destination. Zero loading screens likewise
does not prove there were no dropped frames or visible pauses. In this local
fixture the render-end intervals spanning world replacement are **94/161 ms**;
the maximum interval across the complete fixture is 178 ms. The report retains
only the first/last frames and the frames surrounding each crossing; frame count
and maximum interval are calculated over all observed frames.
Before terrain source reuse, a run with main-pipeline reuse recorded 360/466 ms
(`independent-rocket-unprofiled.json`); an earlier warm run recorded 267/328 ms.
JFR samples around the crossing include Oculus `TransformPatcher.patchSodium`
and GLSL AST conversion, motivating the additional terrain-source reuse.
These sequential observations are not an isolated A/B benchmark. The test leaves
an 8-second interval without bridge polling around each expected crossing.
These are observed single-player timings, not a latency guarantee. The
machine uses a Xeon E5-2697 v2, RTX 4060, Java 17, Oculus 1.8.0 and Embeddium
0.3.31. Residual world-switch stalls still need profiling and reduction. The
pre-optimization recording is `independent-flight-profile.jfr`; inspect it
without expanding repeated class-loader metadata to JSON:

```powershell
java tools/FlightProfileSummary.java .local-cache/validation/independent-flight-profile.jfr
```

## Reproduction

On the isolated `ROCKET-Crewed-Test` profile with Rosetta and a seated PAD craft:

```powershell
python tools/independent_flight_suite.py rocket
python tools/independent_flight_suite.py unboard-fixture
python tools/independent_flight_suite.py safety
python tools/independent_flight_suite.py restore-pad
python tools/validate_independent_server.py
```

The rocket fixture clones the pad craft with fresh fixture UUIDs and preserves
the original. The test does not prove natural staging, landing, or arbitrary
vehicle/passenger support. Restore the pad before restarting the client because
fixture ownership metadata is kept only in that running JVM. The scripts remove
their bounded frame observers after collecting the report.

## Remaining verification

- Complete a natural PAD-to-orbit-to-LANDED mission on the independent backend;
  earlier natural-mission results used the previous backend.
- Profile and reduce the remaining approximately 0.1-0.2-second world replacement stall;
  pipeline reuse is verified, but frame-time continuity is not yet achieved.
- Verify optional Oculus absence in the client, other shader packs, and ordinary
  Nether/End/death transitions; these paths retain vanilla behavior by design.
- Test high latency and multiple simultaneous players, including the 8-session
  limit and global payload budget under load.
- Exercise abort, disconnect/reconnect, configuration reload and server shutdown
  during each handoff stage; source cleanup paths are not runtime fault coverage.
