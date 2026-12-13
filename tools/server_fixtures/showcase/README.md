# Forge 1.20.1 showcase save

This is an opt-in creative exhibition builder, not a survival progression test.
The generated world contains normal mod blocks, GT machines and rocket entities.
Fixture classes build the save; fixture-free reload is a separate acceptance check.

## Content

- Runtime registry catalog: 388 `immersiveastra` items, two `bandfolk` items and
  one `astrathief` item, in 391 real glow item frames arranged three high.
- All 223 registered `immersiveastra` blocks have a plinth and label. Their 223
  additional frames include 188 item forms and 35 named-paper labels for blocks
  with no registered item form. These labels are not additional mod items.
- Every registered Astra GT multiblock, built with the native GT pattern builder.
- P-01, L-10, C-20, H-40, the legacy heavy rocket and four arcane L-10 variants.
- Standard and heavy space elevator routes, real ground and orbital construction.
- A complete orbital headquarters with station modules.
- A GT copper-wire line and the two-output EV pressure-laminate workshop.
  Its physical pipes, meter/gate covers and live signal workflow remain playable.
- Arrival hub with pressure-plate teleports and return points.

The exhibition deliberately provisions creative resources and research. This does
not demonstrate that the survival research or launch-material chain was completed.
The telemetry workshop is copied mechanically from the existing PipeWorkshop
fixture, with showcase ownership and non-terminating completion behavior.

## Build And Run

Use Java 17 for the game. The repository's Gradle wrapper uses its configured JVM.
Use a **fresh** run directory; never point this builder at a player's existing save.
Set `machines.highTierContent: true` in that directory's `config/gtceu.yaml` before
starting the server, and configure a superflat world with the surface at Y=80.

```powershell
# From forge/. The leading colon prevents launching the add-on projects' servers.
.\gradlew.bat --offline --max-workers=2 --no-configuration-cache --console=plain `
  -PdevShaders=false `
  '-ProsettaBridgeDir=H:/MinecraftMods/ROCKET/.local-cache/production/client/mods' `
  -I ../tools/server_fixtures/showcase/showcase.init.gradle `
  '-Dastra.showcase.root=H:/MinecraftMods/ROCKET/.local-cache/showcase-20261213/server' `
  :runServer
```

The fixture is compiled into the development run only. Do not publish a JAR built
with this init script. Rosetta listens on loopback port 48796, using the token in
the fresh run directory. Its `exec` body already runs on the server thread:

```java
return cn.minerealms.ImmersiveAstra.showcase.ShowcaseWorld.start(
    net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer()).toString();
```

Poll `ShowcaseWorld.status()`; run `ShowcaseWorld.verify()` before handoff.
`showcase-manifest.json` records actual catalog entries, machine positions,
formation flags, vessel UUIDs, elevator progress, errors and real factory output.
Repair any reported failures, save, then stop the server before copying its world.
The delivered server manifest predates stricter builder completion gates. The
current source requires formed structures and a successful catalog check, and
stops on a tick error without claiming readiness. Always inspect the independent
checks below; historical errors remain in the manifest rather than being erased.

## Recorded Acceptance

The December 13 `final-server-verification.json` and `handoff-verification.json`
under `.local-cache/showcase-20261213/` record:

- 614 catalog frames matched, with no missing, duplicate or unexpected frames;
  all 223 pedestal blocks present. Frame checks validate position, stable label,
  count and nonempty contents. A later production-client check also compares the
  actual contained item's registry identity; see the fixture-free results below.
- 48 tracked multiblock exhibits formed and nine rocket entities present.
- Both elevator routes READY, orbital construction complete, and all 310,476
  heavy ground-structure cells built, with no reported construction obstruction.
- EV pressure-laminate outputs A and B each contain eight real products.

The records retain 45 earlier structure-build errors; current formation checks
confirm their repaired state. The 35 no-item-form labels remain intentional.
This was not a zero-error unattended build. The handoff copper-wire output query
was empty, so these snapshots do not establish copper-wire production success.
They do not establish launch/recovery, passenger or freight elevator trips or
every station function.

### Fixture-Free Singleplayer Results

- The production client loaded, saved/exited normally, and reloaded the copied
  world without any showcase fixture classes in its JAR.
- `client-catalog-verification.log`: all 614 frame identities/counts/positions
  match, all 223 physical blocks present, zero errors and unexpected stable IDs.
  Load/force catalog chunks before querying entities; a loaded terrain chunk
  alone does not mean its saved entities are ready to enumerate.
- `client-structures-verification.json`: all 48 structures remain formed after
  reload; both elevator stations and the orbital headquarters report READY.
- `client-production-verification.log`: two stacks of 64 copper wires from the
  real HV mill, plus eight pressure laminates in each EV workshop output.
  The mill was missing programmed circuit 1; `fix_line.java` installs the native
  circuit without inserting products. Its builder now includes that circuit.
- The lunar lander is upright on its plinth. `finish_lander.java` initializes its
  native state, resets the inherited docking attitude and removes duplicate
  exhibits. This is static exhibition provisioning, not lunar-flight acceptance.
- The headquarters pressure plate now arrives at Y135, avoiding the immediate
  return trigger. Its route was exercised in the running singleplayer client.
- Screenshots in the client `screenshots/` directory cover item walls, block
  plinths, launch pads, both elevators, machines, production and orbital arrival.
  Window visibility was observed as GLFW_VISIBLE=1, at 1280x720.

## Client And Reproduction

Current singleplayer world:
`H:/MinecraftMods/ROCKET/.local-cache/showcase-20261213/client/saves/Immersive-Astra-Showcase-1.20.1`.
Do not recopy over it while the client is running. For a fresh profile, from the
repository root, with Python 3, Java 17 and `nbtlib` available:

```powershell
python -m pip install nbtlib
python tools/server_fixtures/showcase/prepare_client.py --world
python tools/launch_production_client.py `
  --game-dir .local-cache/showcase-20261213/client `
  --world Immersive-Astra-Showcase-1.20.1 --validation-bridge
```

Preparation requires the existing `.local-cache/production/client` runtime,
`forge/libs/bundle.json` dependencies, current main/add-on JARs in `build/libs`,
and the stopped server world/config. It checks bundle hashes and records staged
JAR hashes, but does not pin or rebuild the main/add-on JARs. The launcher may
download missing libraries/assets. The script's date-specific paths are fixed;
`--world` refuses an existing destination. To reopen this delivered save, run
only the launch command. Cheats/creative mode are enabled; owner is the offline
player `RocketTest`.

The delivered world also used Rosetta repair scripts retained in the local run
directory (`repair-patterns.java`, `repair-exhibits.java`, `complete-magic.java`,
`finish-world.java`, and related records). Those steps are not integrated into a
single repeatable builder. A fresh build needs failure inspection, repairs and
the same independent acceptance checks; the command above alone does not promise
an identical repaired world. Saved gameplay uses normal mod classes, not fixture
classes. The delivered copy has now passed the fixture-free reload checks above.

`open_showcase.cmd` reopens the delivered profile. Do not run a second instance
while its Java process is already running. The Rosetta client probes target port
48792 and the token in this isolated profile, never the old player profile.
