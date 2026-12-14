"""Check release artifacts without Minecraft or any external physics mod. Python 3.11+."""
import io
from pathlib import Path
import sys
import tomllib
import zipfile

ROOT = Path(__file__).resolve().parents[4]
BACKENDS = {"create", "aeronautics", "simulated", "valkyrienskies", "sable"}
PACKAGES = ("com/simibubi/create/", "org/valkyrienskies/", "dev/ryanhcode/sable/", "dev/simulated_team/")
CORE = "cn/minerealms/ImmersiveAstra/"
FEATURES = tuple(CORE + sub for sub in ("belt/", "expedition/", "freight/"))
METADATA = ("META-INF/mods.toml", "META-INF/neoforge.mods.toml")


def check_contents(archive, origin, top=True):
    names = set(archive.namelist())
    if top:
        required = {CORE + suffix + ".class" for suffix in (
            "belt/salvage/Salvage", "belt/salvage/MovingHull", "belt/vessel/Vessels", "belt/vessel/VesselMachines",
            "belt/vessel/VesselWindows", "expedition/BeltFlights", "belt/asteroid/Asteroids",
            "belt/asteroid/AsteroidRenderer", "belt/asteroid/AsteroidClient", "belt/asteroid/RockStore")}
        if any(name.startswith("audit/") or name.endswith(("/SalvageAudit.class", "/AsteroidMeshAudit.class")) for name in names):
            raise ValueError(f"{origin} contains a dedicated-server test fixture")
        if not required <= names or not names.intersection(METADATA):
            raise ValueError(f"{origin} lacks the IA flight system or loader metadata")
    for manifest in names.intersection(METADATA):
        data = tomllib.loads(archive.read(manifest).decode("utf-8"))
        mods = {entry["modId"] for entry in data.get("mods", [])}
        for entries in data.get("dependencies", {}).values():
            mods.update(entry["modId"] for entry in entries)
        if mods & BACKENDS:
            raise ValueError(f"{origin} declares external physics {mods & BACKENDS}")
    for name in names:
        if name.startswith(PACKAGES):
            raise ValueError(f"{origin} bundles {name}")
        if name.endswith(".jar"):
            with zipfile.ZipFile(io.BytesIO(archive.read(name))) as nested:
                check_contents(nested, name, False)
        elif name.endswith(".class") and name.startswith(FEATURES):
            # JVM class names and descriptors use slashes. Optional lookups use dotted strings.
            code = archive.read(name)
            if any(prefix.encode() in code for prefix in PACKAGES):
                raise ValueError(f"{origin} directly links a physics mod from {name}")


def defaults():
    for folder in ("forge/build/libs", "neoforge/versions/1.21.1-neoforge/build/libs"):
        candidates = [p for p in (ROOT / folder).glob("immersiveastra-*.jar")
                      if not p.stem.endswith(("-unobfuscated", "-sources", "-javadoc", "-dev"))]
        if len(candidates) != 1:
            raise ValueError(f"Build a single IA release in {folder}, or supply jar paths")
        yield candidates[0]


if __name__ == "__main__":
    for path in (list(map(Path, sys.argv[1:])) or defaults()):
        with zipfile.ZipFile(path) as archive:
            check_contents(archive, path.name)
        print("STANDALONE PASS", path.name)
