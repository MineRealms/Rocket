"""Remove obsolete IP alternate dimension definitions from a stopped Java world.

Dry run by default. Uses nbtlib (tested with 2.0.4); --apply creates verified backups.
"""
import argparse
from contextlib import contextmanager
from datetime import datetime
import hashlib
import json
from pathlib import Path
import shutil
import uuid

import nbtlib

KNOWN = {f"immersive_portals:alternate{number}" for number in range(1, 6)}
TYPES = {"immersive_portals:surface_type", "immersive_portals:surface_type_bright"}
GENERATORS = {"immersive_portals:normal_skyland_generator", "immersive_portals:error_terrain_generator", "minecraft:flat"}


def sha256(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


@contextmanager
def world_lock(world):
    import msvcrt

    with (world / "session.lock").open("r+b") as stream:
        try:
            msvcrt.locking(stream.fileno(), msvcrt.LK_NBLCK, 1)
        except OSError as error:
            raise RuntimeError(f"Close Minecraft/server before migrating {world}") from error
        try:
            yield
        finally:
            stream.seek(0)
            msvcrt.locking(stream.fileno(), msvcrt.LK_UNLCK, 1)


def inspect_world(world):
    plans = []
    for name in ("level.dat", "level.dat_old"):
        path = world / name
        if not path.exists():
            continue
        if path.is_symlink() or path.resolve().parent != world:
            raise ValueError(f"Refusing linked world metadata: {path}")
        document = nbtlib.load(path)
        dimensions = document["Data"]["WorldGenSettings"]["dimensions"]
        removed = [key for key in dimensions if key.startswith("immersive_portals:")]
        for key in removed:
            definition = dimensions[key]
            if (key not in KNOWN or str(definition.get("type")) not in TYPES
                    or str(definition.get("generator", {}).get("type")) not in GENERATORS):
                raise ValueError(f"Unrecognized IP dimension {key}; inspect this world before migration")
        player_dimension = str(document["Data"].get("Player", {}).get("Dimension", ""))
        if player_dimension.startswith("immersive_portals:"):
            raise ValueError(f"Move the saved local player out of {player_dimension} before migration")
        if removed:
            plans.append((path, document, removed))
    for path in (world / "playerdata").glob("*.dat"):
        player_dimension = str(nbtlib.load(path).get("Dimension", ""))
        if player_dimension.startswith("immersive_portals:"):
            raise ValueError(f"Move player {path.stem} out of {player_dimension} before migration")
    return plans


def migrate(world, apply=False):
    world = Path(world).resolve(strict=True)
    if not (world / "level.dat").is_file():
        raise ValueError(f"Not a Java world: {world}")
    with world_lock(world):
        plans = inspect_world(world)
        report = {"world": str(world), "applied": False,
                  "files": [{"name": path.name, "removedDimensions": removed, "originalSha256": sha256(path)}
                            for path, _, removed in plans]}
        if not apply or not plans:
            return report
        backup = world / "immersiveastra-ip-migration-backups" / (datetime.now().strftime("%Y%m%d-%H%M%S-") + uuid.uuid4().hex[:8])
        backup.mkdir(parents=True)
        report["backup"] = str(backup)
        # Back up both generations before replacing either metadata file.
        for (path, _, _), entry in zip(plans, report["files"]):
            shutil.copy2(path, backup / path.name)
            if sha256(backup / path.name) != entry["originalSha256"]:
                raise RuntimeError(f"Backup verification failed: {path}")
        (backup / "manifest.json").write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
        for (path, document, removed), entry in zip(plans, report["files"]):
            for key in removed:
                del document["Data"]["WorldGenSettings"]["dimensions"][key]
            temporary = path.with_name(path.name + ".rocket-migration-" + uuid.uuid4().hex)
            document.save(temporary)
            if nbtlib.load(temporary).snbt() != document.snbt():
                raise RuntimeError(f"NBT roundtrip verification failed: {temporary}")
            temporary.replace(path)
            entry["migratedSha256"] = sha256(path)
        report["applied"] = True
        (backup / "manifest.json").write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
        return report


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("world", type=Path)
    parser.add_argument("--apply", action="store_true")
    args = parser.parse_args()
    print(json.dumps(migrate(args.world, args.apply), indent=2))
