# Environment checks

Use a disposable development instance only. The test writes blocks, consumes inventories, advances a trial, changes temporary privileges and halts the server. Never point it at a shared game or a player's save.

## Dedicated server

Prepare an empty server directory with accepted EULA, local loopback binding, a new level and an empty file named `eco-test-only`. Use the normal IA development dependencies, including GCYR, GTCEu and the civilization addon. The fixtures are outside both distributed source sets.

- Forge 1.20.1 — from the Forge project add `-I ../tools/server_fixtures/eco/forge.gradle -Dia.eco.fixture=<absolute-game-directory> :runServer` to the normal development invocation.
- NeoForge 1.21.1 — build IA and its civilization addon first. Use the GCYR development server with IA's `tools/neo-mods.init.gradle`, `astraNeoMods` and `astraNeoServerExtras`. Add the absolute path of this directory's `neo.gradle` as an init script. Set Gradle properties `commandAuditHome` to a disposable parent containing the marked `game` directory, `commandAuditRepo` to the IA repository, and `commandAuditJar` to the current IA jar. Launch `:1.21.1-neoforge:runServer`. The injected test jar stays in the scratch directory.
- Require each of `IA_ECO_PASS grid`, `plant`, `room`, `mars`, `works`, `contention`, `save_batch`, `atmosphere`, `reserve`, all fifteen `works_<controller ID>` cases, and the final `IA_ECO_COMPLETE failures=0`. Any missing marker, `IA_ECO_FAIL` or uncaught error fails the run, even if Gradle succeeds.
- After the server saves and exits, add `eco-restart-check` next to the marker and rerun in a new JVM with the same level. Require `disk`, `saved_batch`, `scheduling`, `correct-tier` and the zero-failure summary. Check the same negative-coordinate column and verify a distant read creates no chunk. The timing probe measures one environmental update on loaded cells after warmup. It does not represent player count, network load or total tick cost.

The probes use fake players. The GT checks load actual recipes and machines, move inventory through GT handlers and run the energy step for every recipe tick. Room and weather time are advanced by the test. The second Mars site is pre-certified, with a different owner, so the test can exercise settlement and rollback without a second logged-in client. A successful run does not establish that a whole base will run unattended for hours.

## Client

Use a separate copy of a development save named `IA-Cabin` with an empty `ia-cabin-qa.flag` in its game directory. Add `client` only to a temporary client harness. Call `test.EcoPreview.tick(mc, integratedServer)` at the end of each render frame after joining the marked save, when the player, level and connection exist and no loading overlay is visible. Stop on exceptions. The probe places a powered sample room and maintenance station on Mars, injects known environmental loads, sends the normal player command, clicks the buttons, checks server replies, saves screenshots and closes the test client. It cannot run against a dedicated server. Expect `ECO_CLIENT COMPLETE` and inspect the screenshots independently.

## GT treatment works

The server builds four controllers with physical GT hatches. It drives all six processes, checks maintenance lockout, an obstructed intake, a power cut, a blocked output bus, two machines drawing from one source, a low-voltage replacement hatch and withdrawal of a Mars vote. A second launch resumes an unfinished batch and checks the output and source balance. These tests step GT logic directly and fill each machine separately. They do not verify pipe routing or research unlocks.

For a visual pass, add `ia-plant-qa.flag` to a fresh copy of the client fixture. Use `test.PlantPreview.tick(mc, integratedServer)` instead of the environment screen probe. Include GTCEu on the compile classpath. Expect four distinct `IA_PRESENT` positions with `formed=true` and inspect `tower`, `works`, `well`, `atmosphere` and `gauges` screenshots. This checks the idle models. The display platform has no production feed.

For NeoForge, include `neo/client` in the temporary client source set and call `TreatmentMeshCheck.verify(mc,index%4)` immediately before `EcoPreview.shot` in the scratch copy of `PlantPreview`. This checks the actual front quads for the controller, buses and hatches. With maintenance enabled the four structures have 7, 7, 5 and 6 machine blocks including controllers. Confirm every face carries both the correct casing sprite and its overlay. A formed multiblock alone does not guarantee that its parts are visible.

## GT controller inventory

The dedicated run prints `IA_GT_CONTROLLERS` and `IA_GT_TOTAL` after checking the IA machine definitions and constructing every multiblock pattern. Compare both successful logs to the corresponding release jars with `python tools/audit_gt_facilities.py forge.log forge.jar neo.log neo.jar --csv facilities.csv` from the repository root. The report counts distinct front texture paths in the shipped models. It does not count separate block-entity renderers, test every structure in the world or prove a machine is usable.

## Industrial plants

With the client flags above, create an extra empty file named `ia-industry-qa.flag` inside the **copied save folder**. This selects a 15-machine gallery. Expect 15 distinct `IA_CLIENT_FORMED` positions and 16 screenshots including the magnified panel. The player returns to creative mode near 409, 197, 495 before shutdown. The gallery validates formed structures without input feeds.

The dedicated fixture checks all 15 patterns, controller and matrix recipe IDs, actual oxygen delivery after a missing pylon is restored, turbine output (307200 EU), sterile culture, freight compression and refusal of ground propulsion. Review GT lookup conflicts in the log independently. Orbital and in-flight operation require separate fixtures.
