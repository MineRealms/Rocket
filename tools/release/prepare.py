"""Stage and check a dedicated-server mods directory from explicit inputs."""
import argparse
import hashlib
import json
from pathlib import Path
import shutil
import tomllib
from zipfile import BadZipFile, ZipFile

ROOT = Path(__file__).resolve().parents[2]
LOCKS = ROOT / "docs/audit/1.21"
RELEASE = Path(__file__).resolve().parent
TARGETS = {
    "forge": ("1.20.1", "47.4.29", "1.0.0", "mods.toml"),
    "neoforge": ("1.21.1", "21.1.262", "1.0.0-1.21.1-alpha.1", "neoforge.mods.toml"),
}


def read_lock(path):
    return json.loads(path.read_text(encoding="utf-8"))


def dependencies(loader, profile):
    game, version, _, _ = TARGETS[loader]
    if loader == "forge":
        paths = [ROOT / "forge/libs/bundle.json"]
    else:
        paths = [RELEASE / "neo-host.lock.json", LOCKS / "neoforge-1.21.1.lock.json",
                 LOCKS / "server-extras.lock.json"]
    entries = {}
    for path in paths:
        lock = read_lock(path)
        if lock.get("minecraft", game) != game or lock[loader] != version:
            raise ValueError(f"Wrong game or loader in {path.name}")
        for item in lock["artifacts"]:
            if item.get("scope", "runtime") != "runtime":
                continue
            if profile == "basic-server" and "assimploader" in item.get("mods", {}):
                continue
            name = item["file"]
            if Path(name).name != name or name in entries or not name.endswith(".jar"):
                raise ValueError(f"Invalid or duplicate artifact: {name}")
            entries[name] = item["sha256"]
    return entries


def products(loader):
    version = TARGETS[loader][2]
    prefix = "immersiveastra" if loader == "forge" else "immersiveastra-neoforge"
    return {
        f"{prefix}-{version}.jar": "immersiveastra",
        f"astra-civilization-{version}.jar": "bandfolk",
        f"astra-thief-{version}.jar": "astrathief",
    }


def sources(inputs, names):
    files = {}
    for source in inputs:
        if source.is_file():
            if source.name not in names:
                raise ValueError(f"Unexpected file: {source.name}")
            candidates = [source]
        elif source.is_dir():
            candidates = [source / name for name in names]
        else:
            raise ValueError(f"Source missing: {source}")
        for candidate in candidates:
            if candidate.is_file():
                name = candidate.name
                if name in files:
                    raise ValueError(f"Multiple sources for {name}")
                files[name] = candidate
    missing = sorted(names - files.keys())
    if missing:
        raise ValueError(f"Missing: {', '.join(missing)}")
    return files


def inspect(loader, profile, directory, required_classes):
    game, version, release, metadata = TARGETS[loader]
    expected = dependencies(loader, profile)
    mods = products(loader)
    names = expected.keys() | mods.keys()
    if directory.is_symlink():
        raise ValueError("Expected a standalone mods directory")
    actual = {p.name for p in directory.iterdir() if p.suffix.lower() == ".jar"}
    if actual != names:
        raise ValueError(f"Missing: {sorted(names - actual)}. Extra: {sorted(actual - names)}")
    hashes = {}
    classes = set(required_classes)
    for name in sorted(names):
        path = directory / name
        if path.is_symlink():
            raise ValueError(f"Expected a standalone file: {name}")
        with path.open("rb") as stream:
            digest = hashlib.file_digest(stream, "sha256").hexdigest()
        if name in expected and digest != expected[name]:
            raise ValueError(f"SHA-256 mismatch: {name}")
        hashes[name] = digest
        with ZipFile(path) as jar:
            if name in mods:
                info = tomllib.loads(jar.read("META-INF/" + metadata).decode())
                mod, = info["mods"]
                if mod["modId"] != mods[name] or mod["version"] not in (release, "${file.jarVersion}"):
                    raise ValueError(f"Unexpected mod or version: {name}")
                if mod["version"] == "${file.jarVersion}":
                    manifest = jar.read("META-INF/MANIFEST.MF").decode().splitlines()
                    if f"Implementation-Version: {release}" not in manifest:
                        raise ValueError(f"Missing release version: {name}")
                bad = jar.testzip()
                if bad:
                    raise ValueError(f"Invalid entry in {name}: {bad}")
                classes.difference_update(jar.namelist())
                if mods[name] == "immersiveastra":
                    paths = {entry["path"] for entry in json.loads(jar.read("META-INF/jarjar/metadata.json"))["jars"]}
                    dynamics = {"META-INF/jarjar/orekit-12.2.1.jar"}
                    for part in ("core", "filtering", "fitting", "geometry", "ode", "optim", "stat"):
                        dynamics.add(f"META-INF/jarjar/hipparchus-{part}-3.1.jar")
                    if not dynamics <= paths:
                        raise ValueError(f"Missing JarJar libraries: {sorted(dynamics - paths)}")
                    for library in paths:
                        jar.getinfo(library)
    if classes:
        raise ValueError(f"Missing release classes: {sorted(classes)}")
    result = {"minecraft": game, "loader": loader, "version": version, "sha256": hashes}
    if profile == "basic-server":
        result["profile"] = profile
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("loader", choices=TARGETS)
    parser.add_argument("output", type=Path, help="New directory outside the repository")
    parser.add_argument("--profile", choices=("full", "basic-server"), default="full",
                        help="Forge basic-server omits AssimpLoader and its mesh-dependent launch features")
    parser.add_argument("--source", type=Path, action="append", default=[],
                        help="Individual jar or directory containing named jars, repeat as needed")
    parser.add_argument("--check", action="store_true", help="Recheck a staged directory in place")
    parser.add_argument("--require-class", action="append", default=[], help="Expected class path in a release jar")
    args = parser.parse_args()
    if args.profile == "basic-server" and args.loader != "forge":
        parser.error("The basic-server profile is specific to Forge")
    if args.check == bool(args.source):
        parser.error("Supply either --check or one or more --source directories")
    output = args.output.resolve()
    directory = output / "mods"
    manifest = output / "release.json"
    if args.check:
        result = inspect(args.loader, args.profile, directory, args.require_class)
        if read_lock(manifest) != result:
            raise ValueError("Release manifest mismatch")
    else:
        if output.is_relative_to(ROOT):
            raise ValueError("Choose an output outside the repository")
        inputs = sources(args.source, dependencies(args.loader, args.profile).keys() | products(args.loader).keys())
        output.mkdir()
        pending = output / "pending"
        pending.mkdir()
        for name, path in inputs.items():
            shutil.copyfile(path, pending / name)
        result = inspect(args.loader, args.profile, pending, args.require_class)
        pending.rename(directory)
        with manifest.open("x", encoding="utf-8") as stream:
            json.dump(result, stream, indent=2)
            stream.write("\n")
    print(f"{args.loader} {result['version']} / MC {result['minecraft']}: {len(result['sha256'])} jars verified")
    print(manifest)


if __name__ == "__main__":
    try:
        main()
    except (OSError, ValueError, KeyError, BadZipFile) as exc:
        raise SystemExit(str(exc)) from exc
