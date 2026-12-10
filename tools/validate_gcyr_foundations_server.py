"""Validate the GCYR foundation on an isolated Forge dedicated server.

Only .local-cache/gcyr-foundations-server is mutated, plus per-run logs and a
JSON report under .local-cache/validation. The active client, the production
profile's worlds/config/mods and every other save are left untouched.
"""

import hashlib
import json
import math
import os
import re
import shutil
import socket
import subprocess
import sys
import time
import uuid
from datetime import datetime
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
CACHE = ROOT / ".local-cache"
PROFILE = CACHE / "gcyr-foundations-server"
VALIDATION = CACHE / "validation"
PRODUCTION_SERVER = CACHE / "production/server"
CLIENT_MODS = CACHE / "gcyr-client/mods"
FRESH_JAR = ROOT / "forge-1.20.1-47.4.29-mdk/build/libs/immersiveastra-1.0.0.jar"
JAVA = None  # Optional override used by the lunar validation runner.
FORGE_ARGS = "@libraries/net/minecraftforge/forge/1.20.1-47.4.29/win_args.txt"
PORT = 25574
ROSETTA_PORT = 48794
STARTUP_TIMEOUT = 180.0
COMMAND_TIMEOUT = 20.0
STOP_TIMEOUT = 45.0

ALLOWED_PREFIXES = (
    "gtceu", "gcyr", "ldlib", "Registrate", "configuration",
    "modularui", "rosetta_remote_debug_bridge",
)
EXTRA_SERVER_MODS = ()
RENDERER_PREFIXES = ("oculus", "embeddium", "rubidium")
BODY_STARS = {
    "immersiveastra:earth": "sun",
    "immersiveastra:moon": "sun",
    "immersiveastra:mars": "sun",
    "immersiveastra:venus": "sun",
    "immersiveastra:mercury": "sun",
    "immersiveastra:proxima_centauri_b": "proxima_centauri",
}
NUMERIC_OBS_FIELDS = (
    "ttSeconds", "directionX", "directionY", "directionZ", "distanceM",
    "angularRadiusRad", "irradianceWm2", "visible",
)

FLOAT = r"[-+]?(?:\d+(?:\.\d*)?|\.\d+)(?:[eE][-+]?\d+)?"
STATUS_RE = re.compile(
    r"ASTRA_CELESTIAL_STATUS\s+(?P<diagnostic>.*?);\s*clock=(?P<clock>[^;]+);\s*"
    r"ttSeconds=(?P<tt>" + FLOAT + r");\s*paused=(?P<paused>true|false);\s*"
    r"dimensions=(?P<dimensions>\d+)"
)
PROGRESSION_RE = re.compile(
    r"ASTRA_PROGRESSION tier=(?P<tier>[A-Z]+) aerospace=(?P<aerospace>true|false) "
    r"basicMaterials=(?P<basic>true|false) families=(?P<families>[^;\s]*)"
)
OBSERVE_RE = re.compile(
    r"ASTRA_CELESTIAL body=(?P<body>\S+) ttSeconds=(?P<tt>" + FLOAT + r") "
    r"star=(?P<star>\S+) direction=(?P<dx>" + FLOAT + r"),(?P<dy>" + FLOAT + r"),"
    r"(?P<dz>" + FLOAT + r") distanceM=(?P<distance>" + FLOAT + r") "
    r"angularRadiusRad=(?P<angular>" + FLOAT + r") "
    r"irradianceWm2=(?P<irradiance>" + FLOAT + r") visible=(?P<visible>" + FLOAT + r") "
    r"estimated=(?P<estimated>true|false)"
)
TIME_RE = re.compile(r"ASTRA_CELESTIAL_TIME\s+(?P<tt>" + FLOAT + r")")
PAUSED_RE = re.compile(r"ASTRA_CELESTIAL_PAUSED\s+(?P<paused>true|false)")
TIME_SET_RE = re.compile(r"set the time to 13000\b", re.IGNORECASE)
SAVED_RE = re.compile(r"saved the game", re.IGNORECASE)


def digest(path):
    result = hashlib.sha256()
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            result.update(block)
    return result.hexdigest()


def is_renderer(name):
    lowered = name.lower()
    return any(lowered.startswith(prefix) for prefix in RENDERER_PREFIXES)


def guarded(parent, name):
    """Return a child path that is a real path strictly inside its parent."""
    base = parent.resolve()
    candidate = parent / name
    if candidate.is_symlink():
        raise RuntimeError(f"Refusing symlink path: {candidate}")
    resolved = candidate.resolve()
    if resolved == base or not resolved.is_relative_to(base):
        raise RuntimeError(f"Refusing path outside profile: {candidate}")
    return candidate


def require_ports_free():
    occupied = []
    for port in (PORT, ROSETTA_PORT):
        with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as sock:
            sock.settimeout(0.5)
            if sock.connect_ex(("127.0.0.1", port)) == 0:
                occupied.append(port)
    return occupied


def check(report, name, passed, detail):
    entry = {"name": name, "passed": bool(passed), "detail": detail}
    report["assertions"].append(entry)
    if not passed:
        raise AssertionError(f"{name}: {detail}")
    return entry


def prepare_profile(report, level_name):
    """Build the isolated profile; reject anything unexpected that already exists."""
    root = ROOT.resolve()
    profile_root = PROFILE.resolve()
    if PROFILE.is_symlink() or profile_root == root or not profile_root.is_relative_to(root):
        raise RuntimeError(f"Refusing profile outside workspace or reparse point: {PROFILE}")
    if VALIDATION.exists() and (VALIDATION.is_symlink()
                                or not VALIDATION.resolve().is_relative_to(root)):
        raise RuntimeError(f"Refusing validation path outside workspace: {VALIDATION}")

    libraries = PRODUCTION_SERVER / "libraries"
    forge_args = libraries / "net/minecraftforge/forge/1.20.1-47.4.29/win_args.txt"
    if not libraries.is_dir() or not forge_args.is_file():
        raise RuntimeError(f"Missing cached Forge libraries or win_args.txt: {libraries}")
    if not FRESH_JAR.is_file():
        raise RuntimeError(f"Fresh mod jar is required: {FRESH_JAR}")
    if not CLIENT_MODS.is_dir():
        raise RuntimeError(f"Missing client mod cache: {CLIENT_MODS}")

    selected = {}
    for prefix in ALLOWED_PREFIXES:
        matches = sorted(path for path in CLIENT_MODS.glob("*.jar")
                         if path.name.lower().startswith(prefix.lower()))
        if len(matches) != 1:
            raise RuntimeError(f"Expected exactly one '{prefix}' jar, found {[p.name for p in matches]}")
        if is_renderer(matches[0].name):
            raise RuntimeError(f"Renderer jar cannot be server-safe: {matches[0].name}")
        selected[prefix] = matches[0]

    for source in EXTRA_SERVER_MODS:
        if not source.is_file() or is_renderer(source.name):
            raise RuntimeError(f"Missing or client-only extra server mod: {source}")
        selected[source.stem] = source

    names = [path.name for path in selected.values()] + [FRESH_JAR.name]
    if len(set(names)) != len(names):
        raise RuntimeError(f"Duplicate mod jar names: {names}")
    if any(is_renderer(name) for name in names):
        raise RuntimeError("Oculus/Embeddium/Rubidium jars are not allowed")

    if PROFILE.exists():
        for child in PROFILE.iterdir():
            guarded(PROFILE, child.name)
        for folder in ("mods", "libraries"):
            directory = guarded(PROFILE, folder)
            if directory.is_dir():
                for child in directory.iterdir():
                    guarded(directory, child.name)
    mods = guarded(PROFILE, "mods")
    if mods.is_dir():
        unexpected = [path.name for path in mods.iterdir()
                      if path.is_file() and path.name.lower().endswith(".jar")
                      and path.name not in names]
        if unexpected:
            raise RuntimeError(f"Unexpected mods in isolated profile: {unexpected}")
    if guarded(PROFILE, level_name).exists():
        raise RuntimeError(f"Refusing an existing level name: {level_name}")

    PROFILE.mkdir(parents=True, exist_ok=True)
    shutil.copytree(libraries, guarded(PROFILE, "libraries"), dirs_exist_ok=True)
    mods.mkdir(exist_ok=True)
    for name in ("eula.txt", "user_jvm_args.txt", "server.properties"):
        guarded(PROFILE, name)
    manifest = []
    for source in list(selected.values()) + [FRESH_JAR]:
        target = guarded(mods, source.name)
        source_hash = digest(source)
        shutil.copy2(source, target)
        if digest(target) != source_hash:
            raise RuntimeError(f"Copied jar checksum mismatch: {target}")
        manifest.append({"name": source.name, "prefix": next(
            (p for p, s in selected.items() if s == source), "immersiveastra"),
            "source": str(source), "sha256": source_hash})

    (PROFILE / "eula.txt").write_text("eula=true\n", encoding="utf-8")
    (PROFILE / "user_jvm_args.txt").write_text(
        f"-Xms1G\n-Xmx3G\n-Drosetta.remote.port={ROSETTA_PORT}\n", encoding="utf-8")
    properties = "\n".join([
        "#Minecraft server properties",
        "level-name=" + level_name,
        "level-type=minecraft:flat",
        "online-mode=false",
        "server-ip=127.0.0.1",
        f"server-port={PORT}",
        "view-distance=2",
        "simulation-distance=2",
        "max-tick-time=-1",
        "enable-rcon=false",
        "spawn-protection=0",
        "",
    ])
    (PROFILE / "server.properties").write_text(properties, encoding="utf-8")
    report["modManifest"] = manifest
    report["copiedJarHashes"] = {entry["name"]: entry["sha256"] for entry in manifest}
    report["excludedOptionalMods"] = {} if EXTRA_SERVER_MODS else {"assimploader": "Client artifact lacks org.lwjgl on dedicated Forge; native mesh/collision is outside this foundation smoke test"}
    check(report, "isolated profile prepared", len(manifest) == len(ALLOWED_PREFIXES) + 1 + len(EXTRA_SERVER_MODS) and not any(
        is_renderer(entry["name"]) for entry in manifest),
        f"{len(manifest)} allowlisted jars, no renderer mods, libraries copied only")


class Console:
    """Track byte offsets in a redirected console log instead of reading stdout."""

    def __init__(self, path, process):
        self.path = path
        self.process = process

    def since(self, offset):
        with self.path.open("rb") as stream:
            stream.seek(offset)
            return stream.read().decode("utf-8", "replace")

    def wait_ready(self, timeout, label):
        deadline = time.monotonic() + timeout
        while time.monotonic() < deadline:
            if self.process.poll() is not None:
                raise RuntimeError(f"{label}: server exited early ({self.process.returncode})")
            if "Done (" in self.since(0):
                return
            time.sleep(0.1)
        raise TimeoutError(f"{label}: no 'Done (' after {timeout}s; see {self.path}")

    def write(self, command):
        if self.process.poll() is not None:
            raise RuntimeError(f"Server already exited ({self.process.returncode})")
        self.process.stdin.write(command + "\n")
        self.process.stdin.flush()

    def send(self, command, marker, timeout=COMMAND_TIMEOUT):
        # Capture the offset BEFORE sending so only this reply can satisfy the marker.
        offset = self.path.stat().st_size
        self.write(command)
        deadline = time.monotonic() + timeout
        matched = []
        while time.monotonic() < deadline:
            if self.process.poll() is not None:
                raise RuntimeError(f"'{command}': server exited ({self.process.returncode})")
            matched = [line for line in self.since(offset).splitlines() if marker.search(line)]
            if matched:
                break
            time.sleep(0.05)
        if not matched:
            raise RuntimeError(f"No reply to '{command}' matching {marker.pattern!r} within {timeout}s")
        time.sleep(0.15)
        reply = self.since(offset).splitlines()
        matched = [line for line in reply if marker.search(line)]
        if not matched:
            raise RuntimeError(f"Reply to '{command}' vanished while reading {self.path}")
        return {"command": command, "offsetBeforeSend": offset,
                "reply": reply, "matchedLine": matched[-1]}


def command(report, console, phase, text, marker):
    entry = console.send(text, marker)
    entry["phase"] = phase
    report["commands"].append(entry)
    return entry["matchedLine"]


def parse_integration(line):
    patterns = {
        "epoch": r"\bepoch=([0-9a-fA-F-]{36})",
        "revision": r"\brevision=(\d+)",
        "hash": r"\bhash=([0-9a-fA-F]{64})",
        "acknowledged": r"\backnowledged=(\d+)",
        "present": r"\bgcyr present=(true|false)",
        "flight": r"\bpreflight flight=(true|false)",
        "environment": r"\benvironment=(true|false|null)",
        "sky": r"\bsky=(true|false|null)",
        "failures": r"\bfailures=\[([^\]]*)\]",
    }
    result = {}
    for key, pattern in patterns.items():
        match = re.search(pattern, line)
        result[key] = match.group(1) if match else None
    return result


def parse_observation(line):
    match = OBSERVE_RE.search(line)
    if not match:
        raise RuntimeError(f"Malformed celestial observation: {line}")
    data = match.groupdict()
    observation = {
        "body": data["body"], "star": data["star"],
        "estimated": data["estimated"] == "true",
    }
    for key in NUMERIC_OBS_FIELDS:
        observation[key] = float(data[{
            "ttSeconds": "tt", "directionX": "dx", "directionY": "dy", "directionZ": "dz",
            "distanceM": "distance", "angularRadiusRad": "angular",
            "irradianceWm2": "irradiance", "visible": "visible",
        }[key]])
    return observation


def validate_observation(report, name, observation, body):
    numeric = [observation[key] for key in NUMERIC_OBS_FIELDS]
    finite = all(math.isfinite(value) for value in numeric)
    check(report, name + " finite", finite, repr(observation))
    check(report, name + " ttSeconds", math.isclose(observation["ttSeconds"], 12345.125, abs_tol=1e-9),
          str(observation["ttSeconds"]))
    check(report, name + " body id", observation["body"] == body,
          f"{observation['body']} != {body}")
    check(report, name + " expected star", observation["star"] == BODY_STARS[body],
          f"{observation['star']} != {BODY_STARS[body]}")
    norm = math.sqrt(sum(observation[key] ** 2 for key in ("directionX", "directionY", "directionZ")))
    check(report, name + " direction unit", math.isclose(norm, 1.0, abs_tol=1e-6), str(norm))
    for field in ("distanceM", "angularRadiusRad", "irradianceWm2"):
        check(report, f"{name} {field} positive", observation[field] > 0, str(observation[field]))
    check(report, name + " visible range", 0.0 <= observation["visible"] <= 1.0,
          str(observation["visible"]))


def find_java():
    if JAVA is not None:
        if JAVA.is_file():
            return str(JAVA)
        raise RuntimeError(f"Java executable does not exist: {JAVA}")
    java_home = os.environ.get("JAVA_HOME")
    if java_home:
        java = Path(java_home) / "bin" / "java.exe"
        if java.is_file():
            return str(java)
    java = shutil.which("java")
    if java:
        return java
    raise RuntimeError("Java 17 is required. Set JAVA_HOME or add Java to PATH.")


def boot(prefix, phase, report, state):
    java = find_java()
    log = VALIDATION / f"{prefix}-{phase}.log"
    with log.open("w", encoding="utf-8") as stream:
        process = subprocess.Popen(
            [java, "@user_jvm_args.txt", FORGE_ARGS, "--nogui"],
            cwd=PROFILE, stdin=subprocess.PIPE, stdout=stream, stderr=subprocess.STDOUT,
            text=True, bufsize=1,
        )
    state["process"] = process
    report.setdefault("pids", {})[phase] = process.pid
    console = Console(log, process)
    began = time.monotonic()
    console.wait_ready(STARTUP_TIMEOUT, phase)
    report[f"{phase}ReadySeconds"] = round(time.monotonic() - began, 3)
    time.sleep(0.5)
    return console


def shutdown(report, state, phase):
    process = state["process"]
    console = Console(Path(report["logs"][f"{phase}Log"]), process)
    offset = console.path.stat().st_size
    console.write("stop")
    report["commands"].append({"phase": phase, "command": "stop", "offsetBeforeSend": offset})
    code = process.wait(timeout=STOP_TIMEOUT)
    report[f"{phase}ExitCode"] = code
    check(report, f"{phase} clean shutdown", code == 0, f"exit code {code}")
    try:
        process.stdin.close()
    except OSError:
        pass
    state["process"] = None


def run_assertions(report, console, phase, restart=False):
    integration_line = command(report, console, phase, "astra integration",
                               re.compile(r"gcyr present="))
    integration = parse_integration(integration_line)
    provider = re.search(r"\bready; provider=(\w+); bindings=(\d+)\b", integration_line)
    check(report, f"{phase} gcyr backend ready", bool(provider)
          and provider.group(1).lower() == "gcyr", integration_line)
    check(report, f"{phase} provider bindings", int(provider.group(2)) == 14,
          provider.group(2))
    check(report, f"{phase} integration snapshot", bool(
        integration["epoch"] and integration["hash"] and integration["revision"]
        and int(integration["revision"]) >= 1 and integration["acknowledged"] is not None),
        repr(integration))
    check(report, f"{phase} gcyr preflight", integration["present"] == "true"
          and integration["flight"] == "true" and integration["environment"] == "true"
          and integration["failures"] == "", repr(integration))

    status_line = command(report, console, phase, "astra celestial status",
                          re.compile(r"ASTRA_CELESTIAL_STATUS "))
    status = STATUS_RE.search(status_line)
    if not status:
        raise RuntimeError(f"Malformed celestial status: {status_line}")
    status = status.groupdict()
    check(report, f"{phase} celestial ready", status["diagnostic"].startswith("ready"),
          status["diagnostic"])
    # Builtin and GCYR intentionally share the overworld: 14 bindings, 13 unique dimensions.
    check(report, f"{phase} dimensions", int(status["dimensions"]) == 13,
          status["dimensions"])
    report.setdefault("status", {})[phase] = status
    if restart:
        check(report, "restart universe identity persisted", status["clock"] == report["status"]["boot1"]["clock"],
              status["clock"])
        check(report, "restart ttSeconds persisted",
              math.isclose(float(status["tt"]), 12345.125, abs_tol=1e-9), status["tt"])
        check(report, "restart paused persisted", status["paused"] == "true", status["paused"])
        saved = command(report, console, phase, "save-all flush", SAVED_RE)
        check(report, "restart save-all flush", bool(SAVED_RE.search(saved)), saved)
        return

    check(report, "universe clock advances on server ticks", float(status["tt"]) > 0, status["tt"])

    for tier, aero, basic, families in (
        ("LV", "false", "true", ""),
        ("MV", "false", "true", ""),
        ("HV", "true", "false", "P-01,L-10,C-20"),
    ):
        line = command(report, console, phase, f"astra progression {tier}",
                       re.compile(r"ASTRA_PROGRESSION "))
        match = PROGRESSION_RE.search(line)
        if not match:
            raise RuntimeError(f"Malformed progression reply: {line}")
        found = match.groupdict()
        check(report, f"progression {tier}",
              found["tier"] == tier and found["aerospace"] == aero
              and found["basic"] == basic and found["families"] == families, repr(found))

    paused = PAUSED_RE.search(command(report, console, phase, "astra celestial pause true",
                                      re.compile(r"ASTRA_CELESTIAL_PAUSED ")))
    check(report, "pause true", bool(paused) and paused.group("paused") == "true",
          paused.group("paused") if paused else "no reply")
    time_line = command(report, console, phase, "astra celestial time 12345.125",
                        re.compile(r"ASTRA_CELESTIAL_TIME "))
    timed = TIME_RE.search(time_line)
    check(report, "celestial time set", bool(timed)
          and math.isclose(float(timed.group("tt")), 12345.125, abs_tol=1e-9), time_line)

    first_line = command(report, console, phase, "astra celestial observe immersiveastra:earth",
                         re.compile(r"ASTRA_CELESTIAL body=immersiveastra:earth "))
    first = parse_observation(first_line)
    validate_observation(report, "earth observe #1", first, "immersiveastra:earth")

    night_line = command(report, console, phase,
                         "execute in gcyr:overworld_orbit run time set night", TIME_SET_RE)
    check(report, "orbit time set night", bool(TIME_SET_RE.search(night_line)), night_line)

    second_line = command(report, console, phase, "astra celestial observe immersiveastra:earth",
                          re.compile(r"ASTRA_CELESTIAL body=immersiveastra:earth "))
    second = parse_observation(second_line)
    validate_observation(report, "earth observe #2", second, "immersiveastra:earth")
    check(report, "earth observations identical", all(
        first[field] == second[field] for field in NUMERIC_OBS_FIELDS),
        f"first={first} second={second}")
    report.setdefault("observations", {})["earth"] = [first, second]

    rejected_time = command(report, console, phase, "astra celestial time 3000000000",
                            re.compile(r"Date outside JPL-DE430 validity"))
    check(report, "out-of-range epoch rejected", "Date outside" in rejected_time, rejected_time)
    rejected_body = command(report, console, phase, "astra celestial observe gcyr:black_hole_orbit",
                            re.compile(r"No celestial model for gcyr:black_hole_orbit"))
    check(report, "unknown body has no Earth fallback", "No celestial model" in rejected_body, rejected_body)

    for body in ("immersiveastra:moon", "immersiveastra:mars", "immersiveastra:venus",
                 "immersiveastra:mercury", "immersiveastra:proxima_centauri_b"):
        line = command(report, console, phase, f"astra celestial observe {body}",
                       re.compile(r"ASTRA_CELESTIAL body=" + re.escape(body) + r" "))
        observation = parse_observation(line)
        validate_observation(report, body + " observe", observation, body)
        check(report, body + " provenance", observation["estimated"] == body.endswith("proxima_centauri_b"),
              str(observation["estimated"]))
        report["observations"][body] = observation

    saved = command(report, console, phase, "save-all flush", SAVED_RE)
    check(report, "save-all flush", bool(SAVED_RE.search(saved)), saved)


def main():
    report = {
        "result": "FAIL",
        "timestamp": datetime.now().strftime("%Y%m%d-%H%M%S"),
        "profile": str(PROFILE), "port": PORT, "rosettaPort": ROSETTA_PORT,
        "logs": {}, "pids": {}, "commands": [], "assertions": [], "observations": {},
    }
    prefix = "gcyr-foundations-" + report["timestamp"]
    report["prefix"] = prefix
    level_name = prefix + "-" + uuid.uuid4().hex[:8]
    report["levelName"] = level_name
    report_path = VALIDATION / f"{prefix}.json"
    state = {"process": None}

    try:
        find_java()
        # Checked before any file mutation, but inside try so a FAIL is reported.
        occupied = require_ports_free()
        check(report, "ports free before mutation", not occupied,
              f"occupied: {occupied}" if occupied else f"{PORT}, {ROSETTA_PORT} free")
        prepare_profile(report, level_name)
        VALIDATION.mkdir(parents=True, exist_ok=True)
        for phase in ("boot1", "boot2"):
            report["logs"][f"{phase}Log"] = str(VALIDATION / f"{prefix}-{phase}.log")

        console = boot(prefix, "boot1", report, state)
        run_assertions(report, console, "boot1")
        shutdown(report, state, "boot1")

        console = boot(prefix, "boot2", report, state)
        run_assertions(report, console, "boot2", restart=True)
        shutdown(report, state, "boot2")
        report["result"] = "PASS"
    except Exception as error:
        report["result"] = "FAIL"
        report["error"] = f"{type(error).__name__}: {error}"
    finally:
        process = state["process"]
        if process is not None:
            if process.poll() is None:
                try:
                    process.stdin.write("stop\n")
                    process.stdin.flush()
                    process.wait(timeout=15)
                except (OSError, ValueError, subprocess.TimeoutExpired):
                    process.kill()
                    try:
                        process.wait(timeout=10)
                    except subprocess.TimeoutExpired:
                        pass
            try:
                process.stdin.close()
            except OSError:
                pass
        report_path.parent.mkdir(parents=True, exist_ok=True)
        report_path.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
        passed = sum(1 for entry in report["assertions"] if entry["passed"])
        print(json.dumps({
            "result": report["result"], "prefix": prefix, "levelName": level_name,
            "report": str(report_path), "assertions": f"{passed}/{len(report['assertions'])}",
            "error": report.get("error"),
        }, indent=2), flush=True)
    return 0 if report["result"] == "PASS" else 1


if __name__ == "__main__":
    sys.exit(main())
