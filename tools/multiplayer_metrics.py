"""Collect connected-player counts, optional local probes and Minecraft JFR summaries."""

import argparse
from collections import Counter
from datetime import datetime, timezone
import json
import math
from pathlib import Path
import re
import statistics
import subprocess
import sys
import time

HERE = Path(__file__).resolve().parent
LOGIN = re.compile(r"\]: (\S+?)\[/.*?\] logged in with entity id \d+")
LOGOUT = re.compile(r"\]: (\S+) left the game\s*$")
SERVER = """
net.minecraft.server.MinecraftServer s = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
int players=0, fake=0, belt=0;
for (var p : s.getPlayerList().getPlayers()) {
    if (p instanceof net.minecraftforge.common.util.FakePlayer) { fake++; continue; }
    players++;
    if (p.serverLevel().dimension().equals(cn.minerealms.ImmersiveAstra.expedition.Expeditions.BELT)) belt++;
}
var levels = new com.google.gson.JsonObject();
for (var l : s.getAllLevels())
    levels.addProperty(l.dimension().location().toString(), l.getChunkSource().getLoadedChunksCount());
var out = new com.google.gson.JsonObject();
out.addProperty("players", players);
out.addProperty("fakePlayers", fake);
out.addProperty("beltPlayers", belt);
out.addProperty("tick", s.getTickCount());
out.addProperty("averageTickMs", s.getAverageTickTime());
out.add("loadedChunks", levels);
return out.toString();
"""


def summarize(values):
    if not values:
        return None
    values = sorted(values)
    return {"samples": len(values), "median": statistics.median(values),
            "p95": values[math.ceil(.95 * len(values)) - 1], "max": values[-1]}


class Connections:
    """Follow the current server log without saving usernames or addresses."""
    def __init__(self, path):
        self.path = path
        self.stream = path.open("rb")
        self.identity = path.stat().st_ino
        self.users = set()
        self.changes = 0
        self.read()

    def read(self):
        stat = self.path.stat()
        if stat.st_ino != self.identity or stat.st_size < self.stream.tell():
            raise ValueError("Server log rotated during the run")
        while True:
            start = self.stream.tell()
            line = self.stream.readline()
            if not line.endswith(b"\n"):
                self.stream.seek(start)
                return len(self.users)
            text = line.decode("utf-8", errors="replace")
            joined = LOGIN.search(text)
            left = LOGOUT.search(text)
            if joined:
                self.users.add(joined[1])
                self.changes += 1
            elif left:
                self.users.discard(left[1])
                self.changes += 1
            elif "Stopping server" in text:
                self.users.clear()
                self.changes += 1


def bridge(port, token):
    from flight_probe import request
    from srg_probe import srg
    code = srg(SERVER)

    def read():
        response = request("exec", {"code": code}, port, token)
        if not response.get("ok"):
            raise RuntimeError("Server bridge rejected the read-only probe")
        return json.loads(response["result"]["result"].rsplit("  [", 1)[0])
    return read


def gpu():
    result = subprocess.run(["nvidia-smi", "--query-gpu=index,memory.used",
                             "--format=csv,noheader,nounits"], capture_output=True, text=True,
                            check=True, timeout=10)
    return {key.strip(): int(value) for key, value in
            (line.split(",") for line in result.stdout.splitlines() if line.strip())}


def write_json(path, data):
    with path.open("x", encoding="utf-8") as stream:
        json.dump(data, stream, indent=2, ensure_ascii=False)
        stream.write("\n")


def observe(args):
    server = args.command == "server"
    if server and bool(args.bridge_port) != bool(args.token_file):
        raise ValueError("Provide both --bridge-port and --token-file for a Forge bridge")
    connections = Connections(args.log) if server else None
    probe = bridge(args.bridge_port, args.token_file) if server and args.bridge_port else None
    if not server and not args.gpu:
        raise ValueError("Use --gpu for live client sampling or 'frames' for an existing trace")
    args.out.mkdir(parents=True, exist_ok=False)
    samples = []
    start = time.monotonic()
    clock = time.time()
    end = args.warmup + args.duration
    deadline = end + args.cooldown
    changes = None
    print("UTC sample window", datetime.fromtimestamp(clock + args.warmup, timezone.utc).isoformat(),
          datetime.fromtimestamp(clock + end, timezone.utc).isoformat(), flush=True)
    try:
        with (args.out / "samples.jsonl").open("x", encoding="utf-8") as stream:
            while (elapsed := time.monotonic() - start) < deadline:
                phase = "warmup" if elapsed < args.warmup else "sample" if elapsed < end else "cooldown"
                row = {"epoch": time.time(), "elapsed": round(elapsed, 3), "phase": phase}
                if server:
                    row["loggedIn"] = connections.read()
                    if phase == "sample" and changes is None:
                        changes = connections.changes
                    row["connectionEvents"] = connections.changes
                    if probe:
                        row.update(probe())
                else:
                    row["gpuUsedMiB"] = gpu()
                row["latencyMs"] = round((time.monotonic() - start - elapsed) * 1000, 2)
                stream.write(json.dumps(row) + "\n")
                stream.flush()
                samples.append(row)
                if len(samples) == 1 or samples[-2]["phase"] != phase:
                    print(phase, flush=True)
                next_sample = min(deadline, elapsed + args.interval)
                if phase == "warmup":
                    next_sample = min(next_sample, args.warmup)
                elif phase == "sample":
                    next_sample = min(next_sample, end)
                time.sleep(max(0, next_sample - (time.monotonic() - start)))
    finally:
        if connections:
            connections.stream.close()
    window = [row for row in samples if row["phase"] == "sample"]
    if not window:
        raise ValueError("Sampling window empty")
    summary = {"startEpoch": clock + args.warmup, "endEpoch": clock + end,
               "duration": args.duration, "interval": args.interval, "samples": len(window),
               "probeMs": summarize([row["latencyMs"] for row in window])}
    if server:
        summary.update(loader=args.loader, scenario=args.scenario, repeat=args.repeat,
                       expectedPlayers=args.players, observedCounts=dict(Counter(row["loggedIn"] for row in window)),
                       changes=window[-1]["connectionEvents"] - changes)
        summary["stableRoster"] = (summary["changes"] == 0 and all(
            row["loggedIn"] == args.players and (not probe or row["players"] == args.players
            and row["beltPlayers"] == args.players and row["fakePlayers"] == 0) for row in window))
        if probe:
            summary["averageTickMs"] = summarize([row["averageTickMs"] for row in window])
            summary["beltChunks"] = summarize([row["loadedChunks"].get("immersiveastra:asteroid_belt", 0)
                                               for row in window])
        if not summary["stableRoster"]:
            print("Player count changed or differs from expected; keep as an incomplete run.", file=sys.stderr)
    else:
        summary["gpuUsedMiB"] = {key: summarize([row["gpuUsedMiB"][key] for row in window if key in row["gpuUsedMiB"]])
                                 for key in window[0]["gpuUsedMiB"]}
    write_json(args.out / "summary.json", summary)
    print(json.dumps(summary, indent=2))
    return 0 if summary.get("stableRoster", True) else 2


def frames(args):
    values = []
    before = None
    with args.trace.open(encoding="utf-8-sig") as stream:
        if args.presentmon:
            import csv
            for row in csv.DictReader(stream):
                if args.pid != int(row["ProcessID"]):
                    continue
                elapsed = float(row["TimeInSeconds"])
                if args.skip <= elapsed < args.skip + args.duration and row["MsBetweenPresents"]:
                    values.append(float(row["MsBetweenPresents"]))
        else:
            for line in stream:
                row = json.loads(line)
                if before is None:
                    before = row["nanos"]
                    continue
                elapsed = (row["nanos"] - before) / 1e9
                if args.skip <= elapsed < args.skip + args.duration:
                    values.append(row["frameMs"])
    if not values:
        raise ValueError("No rendered frames in the selected window")
    report = {"source": "PresentMon" if args.presentmon else "Forge RenderTickEvent",
              "frameMs": summarize(values), "traceOffsetSeconds": args.skip,
              "requestedSeconds": args.duration, "observedSeconds": sum(values) / 1000}
    write_json(args.out, report)
    print(json.dumps(report, indent=2))


def recording(args):
    summary = json.loads((args.run / "summary.json").read_text(encoding="utf-8"))
    start, end = summary["startEpoch"], summary["endEpoch"]
    result = subprocess.run([args.java, str(HERE / "MultiplayerJfr.java"), str(args.file),
                             str(round(start * 1000)), str(round(end * 1000))],
                            capture_output=True, text=True)
    if result.returncode:
        raise RuntimeError(result.stderr.strip())
    report = json.loads(result.stdout)
    write_json(args.run / "jfr.json", report)
    print(json.dumps(report, indent=2))
    if not report["averageTickMs"]:
        print("No Minecraft tick events in this window. Check the recording and clocks.", file=sys.stderr)
        return 2
    if report["tickCoverageMs"] < 0.9 * (end - start) * 1000:
        print("Tick events cover less than 90% of the requested window.", file=sys.stderr)
        return 2
    return 0


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="command", required=True)
    for name in ("server", "client"):
        command = commands.add_parser(name)
        command.add_argument("--out", type=Path, required=True)
        command.add_argument("--warmup", default=300, type=float)
        command.add_argument("--duration", default=900, type=float)
        command.add_argument("--cooldown", default=60 if name == "server" else 0, type=float)
        command.add_argument("--interval", default=5, type=float)
    server = commands.choices["server"]
    server.add_argument("--log", type=Path, required=True)
    server.add_argument("--players", type=int, required=True, choices=(1, 4, 16))
    server.add_argument("--loader", choices=("forge", "neoforge"), required=True)
    server.add_argument("--scenario", choices=("shared", "dispersed"), required=True)
    server.add_argument("--repeat", type=int, choices=(1, 2, 3), required=True)
    server.add_argument("--bridge-port", type=int)
    server.add_argument("--token-file", type=Path)
    commands.choices["client"].add_argument("--gpu", action="store_true")
    frame = commands.add_parser("frames")
    frame.add_argument("trace", type=Path)
    frame.add_argument("--out", type=Path, required=True)
    frame.add_argument("--presentmon", action="store_true", help="Read a PresentMon CSV with TimeInSeconds")
    frame.add_argument("--pid", type=int, help="Client process ID for PresentMon")
    frame.add_argument("--skip", type=float, default=300)
    frame.add_argument("--duration", type=float, default=900)
    jfr = commands.add_parser("jfr")
    jfr.add_argument("run", type=Path)
    jfr.add_argument("file", type=Path)
    jfr.add_argument("--java", default="java")
    args = parser.parse_args()
    if args.command == "jfr":
        return recording(args)
    if not math.isfinite(args.duration) or args.duration <= 0:
        parser.error("duration must be positive and finite")
    if args.command == "frames":
        if args.presentmon and not args.pid:
            parser.error("PresentMon traces require --pid")
        if args.skip < 0 or not math.isfinite(args.skip):
            parser.error("skip must be nonnegative and finite")
        return frames(args)
    if args.interval < 1 or args.warmup < 0 or args.cooldown < 0 or not all(
            math.isfinite(v) for v in (args.interval, args.warmup, args.cooldown)):
        parser.error("interval must be at least one second; warmup and cooldown must be nonnegative")
    if args.command == "server" and args.loader != "forge" and args.bridge_port:
        parser.error("The optional bridge currently targets Forge 1.20.1")
    return observe(args)


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except (ValueError, OSError, RuntimeError, subprocess.SubprocessError, KeyError) as error:
        sys.exit(str(error))
