# Independent Forge build

The Forge 1.20.1 build no longer declares Immersive Portals or Cloth Config as
compile/runtime dependencies or required mods. Its manifest contains only the
ROCKET client and vehicle mixin configurations. The IP vehicle mixin resource and
the development launcher settings for IP's published refmap have been removed.

Forge, the Orekit/Hipparchus dynamics bundle, and the optional local Rosetta bridge
remain configured. The production launcher's `--oculus` option continues to stage
the pinned Oculus and Embeddium jars and the local RocketFlow shader pack.

## Production profile migration

`tools/launch_production_client.py` no longer obtains IP or Cloth Config from the
Gradle cache. Before preparing or launching the production client, it scans the
profile's `mods` directory for their Forge mod IDs, including jars whose names are
Modrinth project/version IDs. Recognizable dependency filenames are also checked.
It moves matching jars into a unique directory below
`.local-cache/quarantine/detached-dependencies/`, preserving the jars and recording
their original paths and SHA256 hashes in `manifest.json`. Resolved source and
destination paths must stay inside the ROCKET workspace. Other mods remain in
place. An unreadable jar with a dependency filename stops migration for inspection.

The launch record includes `quarantinedMods`. To inspect or recover an old
installation, use that record and its quarantine manifest. Restoring these jars
would reintroduce the old dependencies into that profile.

The launcher uses Python's TOML parser to inspect Forge metadata: Python 3.11+
provides `tomllib`; Python 3.10 requires `tomli` (installed in this workspace's
Python 3.10 environment).

## Verification boundary

A temporary-profile launcher check covers renamed IP/Cloth jars, unchanged
Oculus/Embeddium/Rosetta/ROCKET jars, quarantine hashes/manifests, repeated runs,
and rejection of a profile outside the workspace. This check does not launch a
game. A successful build establishes dependency and packaging independence;
gameplay and rendering still require separate runtime verification.
