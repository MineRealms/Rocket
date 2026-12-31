# Planet Content QA

## Resource Verification

From `neoforge/`:

```powershell
.\gradlew.bat :1.21.1-neoforge:verifyPlanetContentResources --max-workers=1
```

`check` also runs this task. It checks the processed resources rather than only
the source directories:

- Every Forge natural structure has a Neo structure set, definition, pool, and
  identical authored NBT template. Currently there are 27 structures and 27 pools.
- Structure and pool references, weights, placement separation, exclusion zones,
  IA biome tags, placed features, and configured features resolve.
- Europa uses `europa_ocean`, all three biomes expose both marine predators, and
  seafloor decoration remains present.
- Proxima ant scouts and fungal guards have underground spawn modifiers.
- Royal colony drops, raider resources, recipe result formats, and optional magic
  tags retain their intended resource links.

This is a resource check. It does not prove actual structure placement, terrain
fit, natural spawn rates, pathfinding, client rendering, or save compatibility.

## Headless Content Tests

`planet-test.gradle` is a QA init script for an existing NeoForge 1.21.1 GCYR
development checkout using ModDevGradle. Build the IA release jar first. Keep
exactly one matching release jar under
`versions/1.21.1-neoforge/build/libs`; source and javadoc jars are ignored.

From the GCYR checkout, supply the IA repository and a directory of validated
server dependencies. The dependency directory must not contain another IA or
GCYR jar, client-only mods, or unrelated test harnesses.

```powershell
.\gradlew.bat -I <IA_REPOSITORY>/neoforge/planet-test.gradle :1.21.1-neoforge:runPlanetTest "-PplanetQaRepository=<IA_REPOSITORY>" "-PplanetModsDir=<SERVER_DEPENDENCIES>" "-PgameTestInstance=planet-content-01" --max-workers=1
```

The script uses `build/planet-qa/gametests/<instance>` in that checkout. Use a new
instance name when verifying fresh terrain. The default heap limit is 4 GB;
`-PplanetTestHeap=4g` overrides it. Run one Minecraft test process at a time.

The QA-only flat preset imports the real GCYR and IA dimensions, including Europa,
Proxima, Mars, and IA space. The suite invokes the packaged IA regression methods
through public reflection, keeping package-private gameplay helpers in the IA mod.
Only the QA generator uses the `iaplanet` namespace, so other packaged test suites
are not run accidentally. Required templates are copied from the exact IA jar
being tested. Jar tasks are disabled for this QA invocation.

The current suite contains 75 tests: 17 Proxima/Europa tests, nine exchange tests,
18 raider/pursuit tests, and 31 aircraft/armored-vehicle tests. Thaumcraft vis payment is checked only when
Thaumcraft is installed; also run the base dependency set to check optional-mod
absence. Successful registration logs `PLANET_QA_REGISTERED=<count>`. The Gradle
task requires a current server log reporting that all registered required tests
passed. A zero-test run cannot count as successful validation.

`-PplanetAddons=true` also loads exactly one built NeoForge civilization jar and
one thief jar from their addon build directories. Use it for the exchange theft
protection and natural garrison integration paths, after testing each addon alone.
It additionally runs the seven rebel tests and the offworld thief equipment test,
for 83 required tests. The base run intentionally leaves both optional addons absent.

Record actual failures and the test log. Compile success and resource verification
do not replace the headless run. Full content acceptance additionally needs the
exchange, raid, vehicle, optional addon, persistence, and client visual checks.
