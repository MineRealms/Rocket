"""Split one Forge GameTest suite over several servers, each in its own scratch directory, and merge the results.

py tools/server_fixtures/smoke/gametest.py --project :astra-civilization --namespace bandfolk --game .local-cache/smoke/gametest
"""
import argparse
import os
import pathlib
import re
import shutil
import subprocess
import sys
import time

HERE = pathlib.Path(__file__).resolve().parent
REPO = HERE.parents[2]
FORGE = REPO / "forge"
# Forge starts this server like a normal one. Without these settings every run digs its tests into
# different random terrain, where gravel falls on them and hills block the ones high up.
WORLD = r"""level-type=minecraft\:flat
level-seed=1
generator-settings={"layers"\:[{"block"\:"minecraft\:bedrock","height"\:1},{"block"\:"minecraft\:dirt","height"\:2},{"block"\:"minecraft\:grass_block","height"\:1}],"biome"\:"minecraft\:plains","structure_overrides"\:[]}
"""


def gradle(args, *extra):
    return [str(FORGE / "gradlew.bat"), "-I", str(HERE / "forge.gradle"), f"-Dia.smoke.project={args.project}",
            f"-Dia.smoke.repo={REPO}", "--no-configuration-cache", "--console=plain", *extra]


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--project", default=":astra-civilization")
    parser.add_argument("--namespace", default="bandfolk")
    parser.add_argument("--game", required=True)
    parser.add_argument("--shards", type=int, default=4)
    parser.add_argument("--heap", default="3g")
    parser.add_argument("--only", help="regex of test method names")
    parser.add_argument("--repeat", action="store_true", help="run the whole selection on every server")
    parser.add_argument("--times", type=int, default=1, help="run every batch this many times in a row on its server")
    args = parser.parse_args()
    root = pathlib.Path(args.game).resolve()
    root.mkdir(parents=True, exist_ok=True)
    path = args.project.rstrip(":")
    build = root / "build.log"
    with open(build, "wb") as out:
        if subprocess.call(gradle(args, f"{path}:smokePrepare"), cwd=FORGE,
                           stdout=out, stderr=subprocess.STDOUT):
            sys.exit(f"BUILD FAILED; see {build}")
    jar = FORGE / args.project.strip(":").replace(":", "/") / "build/smoke/ia-smoke-shard.jar"
    began, running = time.time(), []
    for i in range(1, args.shards + 1):
        game = root / str(i)
        marker = game / "smoke-test-only"
        if game.exists() and any(game.iterdir()) and not marker.exists():
            sys.exit(f"{game} is not empty and has no smoke-test-only marker")
        (game / "mods").mkdir(parents=True, exist_ok=True)
        marker.touch()
        shutil.rmtree(game / "world", ignore_errors=True)
        (game / "server.properties").write_text(WORLD, "utf-8")
        shutil.copy(jar, game / "mods")
        extra = [f"-Dia.smoke.game={game}", f"-Dia.smoke.heap={args.heap}", f"-Dia.smoke.gametest={args.namespace}",
                 f"-Dia.smoke.times={args.times}",
                 "-Dia.smoke.shard=1/1" if args.repeat else f"-Dia.smoke.shard={i}/{args.shards}"]
        out = open(root / f"{i}.log", "wb")
        running.append((i, game, subprocess.Popen(gradle(args, *extra, f"{path}:runGameTestServer"), cwd=FORGE,
                                                  stdout=out, stderr=subprocess.STDOUT, stdin=subprocess.DEVNULL,
                                                  env={**os.environ, "IA_SMOKE_ONLY": args.only or ""})))
    total = done = 0
    failures = []
    for i, game, process in running:
        code = process.wait()
        # The console, not logs/latest.log: that one starts over at midnight and would hide the earlier failures.
        text = (root / f"{i}.log").read_text("utf-8", "replace")
        count = re.search(r"(\d+) tests are now running", text)
        count = int(count[1]) if count else 0
        finished = "GAME TESTS COMPLETE" in text
        failed = re.findall(r"LogTestReporter/?\]: (\S+ failed! .*)", text)
        reported = re.search(r"(\d+) required tests failed", text)
        if reported and int(reported[1]) != len(failed):
            failed.append(f"shard {i}: the server counted {reported[1]} failures, the log shows {len(failed)}")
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
