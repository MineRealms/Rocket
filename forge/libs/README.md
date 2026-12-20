# Pinned development runtime

This directory is the checked-in Forge 1.20.1 development mod bundle. It is not
embedded in the Immersive Astra output JAR. Run from the forge directory:

```powershell
.\gradlew.bat devBundleStatus --offline --no-configuration-cache
..\ia.bat client
..\ia.bat server
```

`bundle.json` records the exact versions, byte counts, SHA-256 hashes, source
locations and licenses. `runtime` artifacts are shared, `client` artifacts are
client-only, `shader` artifacts are enabled only for the client, and `compile`
libraries are supplied by GTM's JarJar at runtime. Do not copy the compile scope
into a mods folder: doing so duplicates LDLib/Registrate already embedded in GTM.

Default development hosts are GCYR, GTCEu, GTNN, GTCA, AssimpLoader, Pollution,
TC4R with Forbidden Magic/Tainted Magic/Thaumic Tinkerer, Astral Sorcery, Botania,
AE2 and their dependencies. JEI/Jade are included. Oculus + Embeddium and the
RocketFlow_ROCKET pack are enabled for a new client profile by default.

See [development setup](../../docs/38-development-runtime-bundle.md) and
[third-party notices](licenses/README.md). Runtime use of these third-party
artifacts remains governed by their original licenses, not Immersive Astra's.

## GCYR snapshot provenance

`gcyr-1.20.1-0.2.9-SNAPSHOT+20260908-160032-2c5f875.jar` is a pinned
prebuilt integration snapshot for GCYR commit `2c5f875`. It is downloaded upstream
CI output, not a locally compiled binary. The local checkout is a source reference;
its attempted full build was blocked by ModularUI/JEI dependency API mismatches.

SHA-256: `828e0c5595cdeb6bafdd906d4d108b4c9ed2be3eb2f701c7e83cf0153406668e`.

GCYR uses LGPL-3.0; a copy is provided alongside as `GCYR-LICENSE`.
The corresponding source is [GCYR at the pinned commit](https://github.com/Argent-Matter/gcyr/tree/2c5f87502ba4357ed3ea9f341535a6ad31d3d4c6),
also available in the sibling `H:/MinecraftMods/GCYR` checkout. The archive is not
embedded in Immersive Astra. The development bundle now supplies GCYR at runtime;
normal installations still supply host mods separately.
See `docs/archive/18-gcyr-integration.md` and `docs/archive/19-launch-complex.md` in this repository
for tested runtime versions and remaining validation.
