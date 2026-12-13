"""Stage a fresh showcase profile without copying or altering any existing save."""
import argparse
import hashlib
import json
from pathlib import Path
import shutil
import zipfile

ROOT = Path(__file__).resolve().parents[3]
RUN = ROOT / ".local-cache/showcase-20261213"
GAME = RUN / "client"

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--world", action="store_true")
    args = parser.parse_args()
    GAME.mkdir(parents=True, exist_ok=True)
    for part in ("libraries", "versions"):
        if not (GAME / part).exists():
            shutil.copytree(ROOT / ".local-cache/production/client" / part, GAME / part)
    (GAME / "natives").mkdir(exist_ok=True)
    bundle = json.loads((ROOT / "forge/libs/bundle.json").read_text(encoding="utf-8"))
    mods = GAME / "mods"
    mods.mkdir(exist_ok=True)
    staged = {}
    for entry in bundle["artifacts"]:
        if entry["scope"] == "compile":
            continue
        source = ROOT / "forge/libs" / entry["file"]
        if hashlib.sha256(source.read_bytes()).hexdigest() != entry["sha256"]:
            raise RuntimeError(f"Unverified dependency: {source}")
        shutil.copy2(source, mods / source.name)
        staged[source.name] = entry["sha256"]
    for source in (ROOT / "forge/build/libs/immersiveastra-1.0.0.jar",
                   ROOT / "forge/astra-civilization/build/libs/astra-civilization-1.0.0.jar",
                   ROOT / "forge/astra-thief/build/libs/astra-thief-1.0.0.jar",
                   ROOT / ".local-cache/production/client/mods/rosetta_remote_debug_bridge-1.0.0.jar"):
        shutil.copy2(source, mods / source.name)
        staged[source.name] = hashlib.sha256(source.read_bytes()).hexdigest()
    (GAME / "staged-showcase-mods.json").write_text(json.dumps(staged, indent=2), encoding="utf-8")
    config = GAME / "config"
    config.mkdir(exist_ok=True)
    shutil.copy2(RUN / "server/config/gtceu.yaml", config / "gtceu.yaml")
    if not (GAME / "options.txt").exists():
        (GAME / "options.txt").write_text("lang:zh_cn\nrenderDistance:10\nsimulationDistance:5\nmaxFps:60\nguiScale:2\nfov:80.0\nautoJump:false\npauseOnLostFocus:false\n", encoding="utf-8")
    if args.world:
        source = RUN / "server/world"
        target = GAME / "saves/Immersive-Astra-Showcase-1.20.1"
        if target.exists():
            raise RuntimeError(f"Existing showcase preserved; choose a fresh destination: {target}")
        shutil.copytree(source, target, ignore=shutil.ignore_patterns("session.lock"))
        # Dedicated-server flags are not carried into integrated-server settings.
        import nbtlib
        level = nbtlib.load(target / "level.dat")
        data = level["Data"]
        data["LevelName"] = nbtlib.String("Immersive Astra - Complete Showcase 1.20.1")
        data["allowCommands"] = nbtlib.Byte(1)
        data["GameType"] = nbtlib.Int(1)
        data["SpawnX"], data["SpawnY"], data["SpawnZ"] = nbtlib.Int(0), nbtlib.Int(81), nbtlib.Int(8)
        level.save()
        print(target.resolve())
    print(json.dumps({"profile": str(GAME.resolve()), "mods": len(staged)}, indent=2))

if __name__ == "__main__":
    main()
