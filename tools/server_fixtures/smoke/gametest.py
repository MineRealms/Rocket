"""Split one GameTest suite over several servers, each in its own scratch directory, and merge the results.

py tools/server_fixtures/smoke/gametest.py --project :astra-civilization --namespace bandfolk --game .local-cache/smoke/gametest
"""
import argparse
import json
import os
import pathlib
import re
import shutil
import subprocess
import sys
import time
import zipfile

HERE = pathlib.Path(__file__).resolve().parent
REPO = HERE.parents[2]
FORGE = REPO / "forge"
NEO = REPO / "neoforge/addons"
# Forge starts this server like a normal one. Without these settings every run digs its tests into
# different random terrain, where gravel falls on them and hills block the ones high up.
WORLD = r"""level-type=minecraft\:flat
level-seed=1
generator-settings={"layers"\:[{"block"\:"minecraft\:bedrock","height"\:1},{"block"\:"minecraft\:dirt","height"\:2},{"block"\:"minecraft\:grass_block","height"\:1}],"biome"\:"minecraft\:plains","structure_overrides"\:[]}
"""


def test_moon(game):
    pack = game / "world/datapacks/ia-smoke-moon"
    dimension = pack / "data/gcyr/dimension/luna.json"
    dimension.parent.mkdir(parents=True, exist_ok=True)
    (pack / "pack.mcmeta").write_text(json.dumps({"pack": {
        "pack_format": 48, "description": "Isolated Moon identity for IA crew GameTests"}}), "utf-8")
    moon = {"type": "minecraft:overworld", "generator": {
        "type": "minecraft:flat", "settings": {"biome": "minecraft:end_barrens",
        "layers": [{"block": "minecraft:bedrock", "height": 1}, {"block": "minecraft:end_stone", "height": 3}],
        "lakes": False, "features": False, "structure_overrides": []}}}
    dimension.write_text(json.dumps(moon), "utf-8")
    # GameTestServer bakes the flat preset against an empty LevelStem registry.
    # Additional dimension files alone are not included in its server levels.
    preset = pack / "data/minecraft/worldgen/world_preset/flat.json"
    preset.parent.mkdir(parents=True, exist_ok=True)
    preset.write_text(json.dumps({"dimensions": {
        "minecraft:overworld": {"type": "minecraft:overworld", "generator": {
            "type": "minecraft:flat", "settings": {"biome": "minecraft:plains",
            "layers": [{"block": "minecraft:bedrock", "height": 1}, {"block": "minecraft:dirt", "height": 2},
                       {"block": "minecraft:grass_block", "height": 1}], "structure_overrides": []}}},
        "minecraft:the_nether": {"type": "minecraft:the_nether", "generator": {
            "type": "minecraft:noise", "settings": "minecraft:nether",
            "biome_source": {"type": "minecraft:multi_noise", "preset": "minecraft:nether"}}},
        "minecraft:the_end": {"type": "minecraft:the_end", "generator": {
            "type": "minecraft:noise", "settings": "minecraft:end", "biome_source": {"type": "minecraft:the_end"}}},
        "gcyr:luna": moon}}), "utf-8")


def gradle_home(args):
    if args.loader != "neo":
        return FORGE
    # Main Stonecutter node (:1.21.1-neoforge) lives under neoforge/; addons live under neoforge/addons.
    return NEO.parent if args.project.rstrip(":") in (":1.21.1-neoforge", ":1.20.1-forge") else NEO


def gradle(args, *extra):
    neo = args.loader == "neo"
    wrapper = (NEO.parent if neo else FORGE) / "gradlew.bat"
    if neo:
        extra = (f"-Dia.smoke.game={pathlib.Path(args.game).resolve()}", f"-Dia.smoke.shards={args.shards}",
                 f"-Dia.smoke.heap={args.heap}", f"-Dia.smoke.gametest={args.namespace}", f"-Dia.smoke.times={args.times}",
                 f"-Dia.smoke.repeat={str(args.repeat).lower()}", *extra)
    return [str(wrapper), "-I", str(HERE / ("neo-addon.gradle" if neo else "forge.gradle")), f"-Dia.smoke.project={args.project}",
            f"-Dia.smoke.repo={REPO}", "--no-configuration-cache", "--console=plain", *extra]


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--loader", choices=("forge", "neo"), default="forge", help="neo runs an addon from neoforge/addons")
    parser.add_argument("--mods", nargs="*", default=[], help="extra mod jars for every server, such as GregTech for NeoForge")
    parser.add_argument("--test-moon", action="store_true",
                        help="NeoForge only: install a flat gcyr:luna test dimension, without testing GCYR world generation")
    parser.add_argument("--project", default=":astra-civilization")
    parser.add_argument("--namespace", default="bandfolk")
    parser.add_argument("--game", required=True)
    parser.add_argument("--shards", type=int, default=4)
    parser.add_argument("--heap", default="3g")
    parser.add_argument("--only", help="regex of test method names")
    parser.add_argument("--skip-batches-from", nargs="*", type=pathlib.Path, default=[],
                        help="omit completed batches from previous console logs; retest their failures separately")
    parser.add_argument("--repeat", action="store_true", help="run the whole selection on every server")
    parser.add_argument("--times", type=int, default=1, help="run every batch this many times in a row on its server")
    args = parser.parse_args()
    if args.test_moon:
        if args.loader != "neo":
            parser.error("--test-moon requires --loader neo")
        for mod in args.mods:
            with zipfile.ZipFile(mod) as archive:
                if "data/gcyr/dimension/luna.json" in archive.namelist():
                    parser.error(f"--test-moon would replace the Moon supplied by {mod}")
    root = pathlib.Path(args.game).resolve()
    root.mkdir(parents=True, exist_ok=True)
    path = args.project.rstrip(":")
    home = gradle_home(args)
    project_dir = home / args.project.strip(":").replace(":", "/")
    if args.loader == "neo" and home != NEO:
        project_dir = home / "versions" / args.project.strip(":")
    build = root / "build.log"
    completed = set()
    for log in args.skip_batches_from:
        completed.update(re.findall(r"^SMOKE CLEAR (.+):\d+ entities=", log.read_text("utf-8", "replace"), re.MULTILINE))
    env = {**os.environ, "IA_SMOKE_ONLY": args.only or "", "IA_SMOKE_SKIP_BATCHES": "\n".join(sorted(completed))}
    if completed:
        print(f"Skipping {len(completed)} previously completed batches")
    with open(build, "wb") as out:
        if subprocess.call(gradle(args, f"{path}:smokePrepare"), cwd=home, env=env,
                           stdout=out, stderr=subprocess.STDOUT):
            sys.exit(f"BUILD FAILED; see {build}")
    jar = project_dir / "build/smoke/ia-smoke-shard.jar"
    began, running = time.time(), []
    for i in range(1, args.shards + 1):
        game = root / str(i)
        marker = game / "smoke-test-only"
        if game.exists() and any(game.iterdir()) and not marker.exists():
            sys.exit(f"{game} is not empty and has no smoke-test-only marker")
        (game / "mods").mkdir(parents=True, exist_ok=True)
        marker.touch()
        shutil.rmtree(game / "world", ignore_errors=True)
        if args.test_moon:
            test_moon(game)
        (game / "server.properties").write_text(WORLD, "utf-8")
        for old in (game / "mods").glob("*.jar"):
            old.unlink()
        for mod in (jar, *args.mods):
            shutil.copy(mod, game / "mods")
        extra = [f"-Dia.smoke.game={game}", f"-Dia.smoke.heap={args.heap}", f"-Dia.smoke.gametest={args.namespace}",
                 f"-Dia.smoke.times={args.times}",
                 "-Dia.smoke.shard=1/1" if args.repeat else f"-Dia.smoke.shard={i}/{args.shards}", f"{path}:runGameTestServer"]
        if args.loader == "neo":
            extra = [f"{path}:runSmoke{i}"]
        out = open(root / f"{i}.log", "wb")
        running.append((i, game, subprocess.Popen(gradle(args, *extra), cwd=home,
                                                  stdout=out, stderr=subprocess.STDOUT, stdin=subprocess.DEVNULL,
                                                  env=env)))
    total = done = 0
    failures = []
    for i, game, process in running:
        code = process.wait()
        # The console, not logs/latest.log: that one starts over at midnight and would hide the earlier failures.
        text = (root / f"{i}.log").read_text("utf-8", "replace")
        count = re.search(r"(\d+) GAME TESTS COMPLETE", text) or re.search(r"(\d+) tests are now running", text)
        count = int(count[1]) if count else 0
        finished = "GAME TESTS COMPLETE" in text
        failed = re.findall(r"LogTestReporter/?\]: (\S+ failed(?:!| at\b).*)", text)
        reported = re.search(r"(\d+) required tests failed", text)
        if reported and int(reported[1]) != len(failed):
            failed.append(f"shard {i}: the server counted {reported[1]} failures, the log shows {len(failed)}")
        if code and not failed:
            failed.append(f"shard {i}: process exited with {code}; see {root / f'{i}.log'}")
        failures += failed
        total += count
        done += count if finished else 0
        print(f"SHARD {i} exit={code} tests={count} complete={finished} failed={len(failed)} {time.time() - began:.0f}s")
    for line in failures:
        print("FAILED", line[:500])
    print(f"GAMETEST {args.project} tests={total} complete={done} failed={len(failures)}")
    sys.exit(0 if total and total == done and not failures else 1)


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8", line_buffering=True)
    main()
