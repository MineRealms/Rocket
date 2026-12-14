#!/usr/bin/env python3
"""Check external vessel API descriptors on pinned release jars. Never starts a mod loader."""
from __future__ import annotations

import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
from urllib.request import Request, ProxyHandler, build_opener
import zipfile

HERE = Path(__file__).resolve().parent
RELEASES = json.loads((HERE / "releases.json").read_text(encoding="utf-8"))
LEVEL = "Lnet/minecraft/world/level/Level;"
BOX = "Lnet/minecraft/world/phys/AABB;"
VECTOR = "Lnet/minecraft/world/phys/Vec3;"
ITER = "Ljava/lang/Iterable;"
PLOTS = "dev/ryanhcode/sable/api/sublevel/SubLevelContainer"
MATH = "dev/ryanhcode/sable/companion/math/BoundingBox3d"
WORLD = "net/createmod/catnip/data/WorldAttached"
CREATE = "com/simibubi/create/content/contraptions/"
VS = "org/valkyrienskies/mod/common/VSGameUtilsKt"


def get_tool(name):
    tool = shutil.which(name)
    if tool:
        return tool
    # Windows Java launcher shims frequently expose java and javac, but not javap.
    java = shutil.which("java")
    if java:
        settings = subprocess.run([java, "-XshowSettings:properties", "-version"],
                                  capture_output=True, text=True, errors="replace")
        home = re.search(r"java\.home = (.+)", settings.stderr)
        if home:
            tool = shutil.which(name, path=str(Path(home.group(1).strip()) / "bin"))
            if tool:
                return tool
    raise RuntimeError("Install a JDK 21+ and put its bin on PATH")


def check(path, release):
    if not path.is_file():
        raise FileNotFoundError(f"{path} missing. Supply the pinned jars or opt in with --fetch")
    if path.stat().st_size != release["size"] or hashlib.sha512(path.read_bytes()).hexdigest() != release["sha512"]:
        raise ValueError(f"{path.name}: byte count or SHA-512 differs from the published release")


def artifact(directory, release, fetch):
    path = directory / release["name"]
    if not path.exists() and fetch:
        if directory == HERE.parents[3] or HERE.parents[3] in directory.parents:
            raise ValueError("Use a cache outside the repository")
        directory.mkdir(parents=True, exist_ok=True)
        request = Request(release["url"], headers={"User-Agent": "MineRealms/IA-compat-check"})
        with tempfile.TemporaryDirectory(dir=directory) as scratch:
            temp = Path(scratch) / path.name
            with build_opener(ProxyHandler({})).open(request, timeout=90) as response, temp.open("wb") as out:
                shutil.copyfileobj(response, out)
            check(temp, release)
            temp.replace(path)
    check(path, release)
    return path


def nested(jar, pattern, temp):
    with zipfile.ZipFile(jar) as source:
        matches = [n for n in source.namelist() if re.fullmatch(pattern, n, re.I)]
        if len(matches) != 1:
            raise ValueError(f"Unexpected nested API archives: {matches}")
        dest = temp / Path(matches[0]).name
        dest.write_bytes(source.read(matches[0]))
        return dest


def signatures(jars, types):
    output = subprocess.check_output([get_tool("javap"), "-public", "-s", "-classpath",
                                      os.pathsep.join(map(str, jars)), *(c.replace("/", ".") for c in types)],
                                     text=True, errors="replace")
    sections = re.split(r"(?m)(?=^public .*?(?:class|interface) )", output)
    methods = {}
    for section in sections:
        header = re.search(r"(?m)^public .*?(?:class|interface) ([\w.$]+)", section)
        if not header:
            continue
        owner = header.group(1).replace(".", "/")
        methods[owner] = set()
        for declaration, descriptor in re.findall(r"(?m)^  public (.*);\s+descriptor: (\S+)", section):
            member = declaration.split("(")[0].split()[-1]
            if member == header.group(1):
                member = "<init>"
            methods[owner].add(("static" in declaration.split(), member, descriptor))
    return methods


def verify(kind, jar):
    loader = "mods.toml" if kind in ("vs", "create20") else "neoforge.mods.toml"
    mod_id = {"vs": "valkyrienskies", "sable": "sable"}.get(kind, "create")
    with zipfile.ZipFile(jar) as release:
        toml = release.read("META-INF/" + loader).decode("utf-8")
        declared = re.search(r'(?m)^\s*modId\s*=\s*"([^"]+)"', toml)
        if not declared or declared.group(1) != mod_id:
            raise AssertionError(f"{jar.name}: expected mod ID {mod_id} in {loader}")
    with tempfile.TemporaryDirectory() as scratch:
        jars = [jar]
        if kind == "vs":
            expected = {
                VS: [(True, "isChunkInShipyard", f"({LEVEL}II)Z"),
                     (True, "getShipsIntersecting", f"({LEVEL}{BOX}){ITER}")]
            }
        elif kind == "sable":
            jars.append(nested(jar,r"META-INF/jarjar/sable-companion-common-.*\.jar",Path(scratch)))
            expected = {
                PLOTS: [(True, "getContainer", f"({LEVEL})L{PLOTS};"),
                        (False, "getAllSubLevels", "()Ljava/util/List;"),
                        (False, "inBounds", "(II)Z"),
                        (False, "queryIntersecting", f"(L{MATH}c;){ITER}")],
                MATH: [(False, "<init>", f"({BOX})V"),
                       (False, "transform", f"(Ldev/ryanhcode/sable/companion/math/Pose3dc;)L{MATH};")],
                MATH+"c": [(False, "intersects", f"({BOX})Z")],
                MATH[:-1]+"ic": [(False,"toAABB",f"(){BOX}")],
                "dev/ryanhcode/sable/sublevel/SubLevel": [
                    (False,"logicalPose","()Ldev/ryanhcode/sable/companion/math/Pose3d;"),
                    (False,"getPlot","()Ldev/ryanhcode/sable/sublevel/plot/LevelPlot;")],
                "dev/ryanhcode/sable/sublevel/plot/LevelPlot": [
                    (False,"getBoundingBox","()Ldev/ryanhcode/sable/companion/math/BoundingBox3ic;")],
            }
        else:
            jars.append(nested(jar,r"META-INF/jarjar/ponder-.*\.jar",Path(scratch)))
            expected = {
                CREATE+"ContraptionHandler": [(True, "loadedContraptions", f"L{WORLD};")],
                WORLD: [(False, "get", "(Lnet/minecraft/world/level/LevelAccessor;)Ljava/lang/Object;")],
                CREATE+"AbstractContraptionEntity": [(False,"getContraption",f"()L{CREATE}Contraption;"),
                    (False, "toGlobalVector", f"({VECTOR}F){VECTOR}"),
                    (False, "toLocalVector", f"({VECTOR}F){VECTOR}")],
            }
        found = signatures(jars, list(expected))
        for owner, descriptors in expected.items():
            if owner not in found:
                raise AssertionError(f"{jar.name}: missing public class {owner}")
            for descriptor in descriptors:
                if descriptor not in found[owner]:
                    raise AssertionError(f"{jar.name}: no public member {owner} {descriptor}")
        print(f"ABI PASS {jar.name}: {sum(map(len,expected.values()))} exact public descriptors, SHA-512 OK")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--dir", type=Path, default=Path(tempfile.gettempdir()) / "astra-salvage-compat")
    parser.add_argument("--fetch", action="store_true", help="Download missing pinned jars directly from Modrinth")
    parser.add_argument("--only", choices=RELEASES, action="append")
    args = parser.parse_args()
    for kind in args.only or RELEASES:
        verify(kind,artifact(args.dir.resolve(),RELEASES[kind],args.fetch))


if __name__ == "__main__":
    main()
