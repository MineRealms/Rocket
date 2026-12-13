# Delivered Forge 1.20.1 Exhibition

Date: 2026-12-13. Source: `main`, based on `4a739621`.
Only the opt-in showcase tools were added; existing gameplay sources were not
modified. All construction took place in a new superflat save, not a player save.

## World And Entry

World:
`H:/MinecraftMods/ROCKET/.local-cache/showcase-20261213/client/saves/Immersive-Astra-Showcase-1.20.1`

Reopen:
`H:/MinecraftMods/ROCKET/tools/server_fixtures/showcase/open_showcase.cmd`

The singleplayer client is visible, not headless. The final player position is
Overworld `(0.5,81,8.5)`, creative mode, in the pressure-plate navigation hub.
Each ground destination has a return plate. The orbital headquarters entry is
the plate at `(28,81,9)`, arriving at `(110592.5,135,36864.5)` in `gcyr:overworld_orbit`.
Do not start a second client against the same world while this one is open.

## Observed Results

- Items: 388 Astra + two Bandfolk + one AstraThief, 391 total, three-high frames.
- Blocks: all 223 registered Astra blocks on individual plinths.
- Catalog: 614 frames pass actual item identity, count and coordinate checks;
  zero unexpected stable IDs or errors. Of the 223 block labels, 35 use named
  paper because that block has no registered item form; the block itself exists.
- 48 GT multiblocks formed, including all 44 registered Astra multiblock types
  and four extra magic launch-pad variants. All 48 remain formed after loading
  the production singleplayer copy without fixture classes.
- Nine rockets: P-01, L-10, C-20, H-40, legacy heavy vehicle, four magic L-10s.
  The lunar lander is also displayed upright as a separate complete craft.
- Standard and heavy elevator ground/orbit construction complete. Both stations
  READY; heavy ground construction completed 310476/310476 native cells.
- Real HV wiremill: 64 input copper ingots became 128 single copper wires.
  Installed native circuit 1 after an empty-output audit; no products inserted.
- Real EV pressure-laminate workshop: two verified batches, output A=8 and B=8.
  Physical GT pipes, hoppers, covers, telemetry core and signal workflow remain.
- Orbital headquarters and station modules loaded; direct visit and the ground
  pressure-plate route both reached the correct owned station.
- Singleplayer loaded, saved/exited normally, reloaded, and finally saved via
  `MinecraftServer.saveEverything(false,true,true)`, returning `true`.
- Screenshot state: GLFW_VISIBLE=1; framebuffer 1280x720. Multiple exhibit views
  were reopened and visually inspected. First-visit model/chunk loading was slow;
  these checks do not promise a fixed frame rate across the complete exhibition.

## Evidence

All paths below are under
`H:/MinecraftMods/ROCKET/.local-cache/showcase-20261213/`:

- `server-final.log`: dedicated-server construction and literal two-batch PASS.
- `final-server-verification.json`: repaired dedicated-server catalog/structures.
- `client-catalog-verification.log`: `matchedIdentityAndPosition=614`, errors `[]`.
- `client-structures-verification.json`: `expected=48`, `formed=48`.
- `client-production-verification.log`: two 64-wire stacks and both 8-item outputs.
- `client-save-verification.log`: `Singleplayer saveEverything=true`.
- `fixture-compile-online-final.log`: `BUILD SUCCESSFUL in 13s`.
- `client/screenshots/showcase-*.png`: items, blocks, launch pads, elevators,
  machines, production, lander, orbital headquarters and final hub.

The PowerShell online-build wrapper reported exit 1 because JAVA_TOOL_OPTIONS
was printed on stderr; Gradle's literal final result is BUILD SUCCESSFUL. An
offline attempt failed in Mavenizer launcher-manifest acquisition and was retried
online through the configured proxy. Singleplayer does not expose dedicated
`save-all`; its unknown-command result was corrected using the server save API.
Rosetta probe compile/reflection errors were corrected before acceptance.

This is a provisioned creative exhibition, not a survival progression run. No
new full launch/recovery, passenger elevator trip, station mission, or exhaustive
shader/asset regression is claimed. Some existing item models show missing-asset
textures; their actual registry items are present. Earlier builder errors and
repairs are retained rather than erased; see README reproduction limitations.

## Retained Transaction Roles

These pre-existing development-bundle artifacts were reopened, not applied to
current main. They are separate from the newly constructed showcase save:

1. MODIFIED_FILE: `H:/MinecraftMods/ROCKET/.local-cache/dev-runtime-transaction/MODIFIED_FILE.gradle`
2. DIFF_FILE: `H:/MinecraftMods/ROCKET/.local-cache/dev-runtime-transaction/DIFF_FILE.patch`
3. VERIFICATION: `H:/MinecraftMods/ROCKET/.local-cache/dev-runtime-transaction/VERIFICATION.txt`
4. ROLLBACK: `H:/MinecraftMods/ROCKET/.local-cache/dev-runtime-transaction/ROLLBACK.sh`

Historical same-input `devBundleStatus --offline --no-configuration-cache --console=plain`:
BASELINE exit 1, task absent; MODIFIED exit 0, bundle PASS; ROLLBACK on a separate
copy exit 1, task absent again, restored SHA256 identical to original baseline.
No rollback of current main or the user's worlds was performed.
