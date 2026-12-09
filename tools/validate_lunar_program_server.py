"""Isolated lunar business verification; seeded hardware and FakePlayer are explicit inputs.

This does not establish real client transport, rendering, camera, or multiplayer correctness.
"""

import json
import re
import subprocess
import sys
import time
import uuid
from datetime import datetime

import validate_gcyr_foundations_server as base

STATUS_MARKER = "ASTRA_LUNAR_STATUS "
STATUS_RE = re.compile(re.escape(STATUS_MARKER) + r"\{")
REPLY_RE = re.compile(STATUS_RE.pattern + r"|An unexpected error occurred trying to execute that command|ASTRA_LUNAR_VERIFY FAILED")
PERSISTED_FIELDS = (
    "result", "stage", "owner", "station", "missionCount", "body", "slot",
    "anchor", "cursor", "propellantUsed", "fuel", "oxidizer", "commissioned", "checks",
    "stationCount", "crewMission", "deliveryMission", "crewEntity", "crewOwner",
    "crewPhase", "crewTransfers", "stationMission", "travel", "journeySeconds",
    "phaseSeconds", "docked", "stationInventory",
)


def parse_status(line):
    status = json.loads(line.split(STATUS_MARKER, 1)[1])
    if not isinstance(status, dict) or status.get("result") not in ("RUNNING", "PASS", "FAIL"):
        raise ValueError(f"Invalid lunar status: {status!r}")
    if not isinstance(status.get("stage"), str) or not isinstance(status.get("checks"), list):
        raise ValueError(f"Invalid lunar stage/checks: {status!r}")
    for check in status["checks"]:
        if not isinstance(check, dict) or not check.get("name") or type(check.get("passed")) is not bool or "detail" not in check:
            raise ValueError(f"Invalid lunar check: {check!r}")
    return status


def query(report, console, phase, command="astra lunar status", timeout=20):
    entry = console.send(command, REPLY_RE, timeout=timeout)
    entry["phase"] = phase
    report["commands"].append(entry)
    line = entry["matchedLine"]
    if not STATUS_RE.search(line):
        raise RuntimeError(f"Lunar command failed: {line}")
    status = parse_status(line)
    if status["result"] == "FAIL":
        report["snapshots"]["failure"] = status
        raise RuntimeError(f"Lunar server fixture failed at {status['stage']}: {status['checks'][-3:]!r}")
    return status


def wait_for(report, console, phase, predicate, timeout=2700):
    deadline = time.monotonic() + timeout
    last = None
    while time.monotonic() < deadline:
        last = query(report, console, phase, timeout=min(20, max(.1, deadline - time.monotonic())))
        if last["result"] == "FAIL":
            raise RuntimeError(f"Lunar server fixture failed at {last['stage']}: {last['checks'][-3:]!r}")
        if predicate(last):
            return last
        if last["result"] == "PASS":
            raise RuntimeError(f"Fixture passed before expected checkpoint: {last!r}")
        time.sleep(min(2, max(0, deadline - time.monotonic())))
    raise TimeoutError(f"Lunar fixture timed out: {last!r}")


def cleanup(process):
    if process is None:
        return
    if process.poll() is None:
        try:
            process.stdin.write("stop\n")
            process.stdin.flush()
            process.wait(timeout=45)
        except (OSError, ValueError, subprocess.TimeoutExpired):
            process.kill()
            process.wait(timeout=15)
    if process.stdin:
        process.stdin.close()


def main():
    base.PROFILE = base.CACHE / "gcyr-lunar-server"
    base.PORT = 25576
    base.ROSETTA_PORT = 48796
    base.EXTRA_SERVER_MODS = (base.ROOT.parent / "AssimpLoader/build/distributions/assimploader-1.20.1-1.0.0-forge.jar",)
    stamp = datetime.now().strftime("%Y%m%d-%H%M%S")
    prefix = "lunar-program-" + stamp
    level_name = prefix + "-" + uuid.uuid4().hex[:8]
    report = {
        "result": "FAIL", "timestamp": stamp, "prefix": prefix, "levelName": level_name,
        "profile": str(base.PROFILE), "port": base.PORT, "rosettaPort": base.ROSETTA_PORT,
        "commands": [], "assertions": [], "snapshots": {},
        "logs": {f"{phase}Log": str(base.VALIDATION / f"{prefix}-{phase}.log") for phase in ("boot1", "boot2")},
        "scope": "Dedicated server production business paths with FakePlayer; real clients/network/camera unverified",
        "fixtureInputs": "Earned HV research, manufactured C20/transfer/lander hardware, exact S0 BOM, fuel, oxygen and power; explicit FakePlayer dismount before recovery, not G-key acceptance; no ore-chain proof",
        "acceleration": {"testOnly": True, "factor": 20, "normalGameFactor": 1},
    }
    state = {"process": None}
    report_path = base.VALIDATION / f"{prefix}.json"
    try:
        occupied = base.require_ports_free()
        base.check(report, "ports free", not occupied, occupied)
        base.prepare_profile(report, level_name)
        with (base.PROFILE / "user_jvm_args.txt").open("a", encoding="utf-8") as stream:
            stream.write("-Dastra.lunar.fixture=true\n")
        base.VALIDATION.mkdir(parents=True, exist_ok=True)
        console = base.boot(prefix, "boot1", report, state)
        base.command(report, console, "boot1", "astra lunar fixture", re.compile(r"ASTRA_LUNAR_FIXTURE READY"))
        base.command(report, console, "boot1", "astra lunar verify start", re.compile(r"ASTRA_LUNAR_VERIFY STARTED"))
        checkpoint = wait_for(report, console, "boot1", lambda status: status["stage"] == "MOON_CHECKPOINT")
        report["snapshots"]["checkpoint"] = checkpoint
        base.check(report, "checkpoint in lunar orbit", checkpoint.get("body") == "moon" and checkpoint.get("travel") == "IDLE", checkpoint)
        base.check(report, "checkpoint authoritative crew owner", checkpoint.get("crewOwner") == checkpoint.get("owner"), checkpoint.get("crewOwner"))
        base.check(report, "checkpoint has two distinct missions", checkpoint.get("crewMission") != checkpoint.get("deliveryMission") and checkpoint.get("missionCount") == 2, checkpoint.get("missionCount"))
        base.command(report, console, "boot1", "save-all flush", base.SAVED_RE)
        base.shutdown(report, state, "boot1")
        console = base.boot(prefix, "boot2", report, state)
        restored = query(report, console, "boot2", "astra lunar persisted")
        report["snapshots"]["restored"] = restored
        for field in PERSISTED_FIELDS:
            if field not in checkpoint or field not in restored:
                raise RuntimeError(f"Missing restart field {field}")
            base.check(report, f"restart preserves {field}", checkpoint[field] == restored[field], {"before": checkpoint[field], "after": restored[field]})
        query(report, console, "boot2", "astra lunar verify resume")
        wait_for(report, console, "boot2", lambda status: status["stage"] != "RESUMING", timeout=60)
        terminal = wait_for(report, console, "boot2", lambda status: status["result"] == "PASS")
        report["snapshots"]["terminal"] = terminal
        base.check(report, "server result PASS", terminal["result"] == "PASS", terminal["stage"])
        names = [entry["name"] for entry in terminal["checks"]]
        base.check(report, "server checks comprehensive", len(names) >= 30, len(names))
        base.check(report, "all server checks pass", all(entry["passed"] for entry in terminal["checks"]), terminal["checks"])
        base.check(report, "server check names unique", len(names) == len(set(names)), names)
        base.check(report, "Earth round trip completed", terminal.get("body") == "earth" and terminal.get("commissioned") is True, terminal)
        base.check(report, "exactly two flight missions", terminal.get("missionCount") == 2, terminal.get("missionCount"))
        base.check(report, "same station after resumed round trip", terminal.get("station") == checkpoint.get("station") and terminal.get("anchor") == checkpoint.get("anchor"), terminal.get("station"))
        base.check(report, "no duplicate missions after resume", terminal.get("crewMission") == checkpoint.get("crewMission") and terminal.get("deliveryMission") == checkpoint.get("deliveryMission"), terminal.get("missionCount"))
        base.command(report, console, "boot2", "save-all flush", base.SAVED_RE)
        base.shutdown(report, state, "boot2")
        report["serverChecks"] = terminal["checks"]
        report["result"] = "PASS"
    except BaseException as error:
        report["error"] = f"{type(error).__name__}: {error}"
    finally:
        try:
            cleanup(state["process"])
        except BaseException as error:
            report["cleanupError"] = str(error)
            report["result"] = "FAIL"
        report_path.parent.mkdir(parents=True, exist_ok=True)
        report_path.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
        print(json.dumps({"result": report["result"], "report": str(report_path), "error": report.get("error")}, indent=2), flush=True)
    return 0 if report["result"] == "PASS" else 1


if __name__ == "__main__":
    sys.exit(main())
