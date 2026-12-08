"""Validate the HV flight program on an isolated Forge dedicated server."""

import json
import math
import re
import subprocess
import sys
import time
import uuid
from datetime import datetime

import validate_gcyr_foundations_server as base

STATUS_MARKER = "ASTRA_HV_STATUS "
STATUS_RE = re.compile(r"ASTRA_HV_STATUS ")
FIXTURE_RE = re.compile(r"ASTRA_HV_FIXTURE READY")
START_RE = re.compile(r"ASTRA_HV_VERIFY STARTED")
RESUME_RE = re.compile(r"ASTRA_HV_VERIFY RESUMED")
VALID_RESULTS = ("RUNNING", "CHECKPOINT", "PASS", "FAIL")
SUMMARY_TYPES = {
    "mission": "uuid",
    "phase": "str",
    "elapsed": "number",
    "peak": "number",
    "used": "number",
    "jettisoned": "number",
    "energy": "number",
    "orbit": "bool",
    "flight": "bool",
    "collected": "bool",
    "analyzed": "bool",
    "active": "bool",
}
SUMMARY_FIELDS = tuple(SUMMARY_TYPES)
BUDGETS = {
    "p01": {"used": 1800 * 0.8 + 3160 * 1.14, "energy": 200_000},
    "l10": {"used": 15_000 * 0.8 + 27_000 * 1.14, "energy": 800_000},
}
CHECKPOINT_TIMEOUT = 360.0
TERMINAL_TIMEOUT = 480.0
POLL_INTERVAL = 1.0
CHECKPOINT_PHASE = "COAST"
ARCHIVE_COUNTS = ("missionCount", "recoveredFlights")
EXPECTED_ARCHIVE_COUNTS = {"missionCount": 2, "recoveredFlights": 2}


def is_number(value):
    return (isinstance(value, (int, float)) and not isinstance(value, bool)
            and math.isfinite(value))


def validate_summary(summary, family, required):
    if not isinstance(summary, dict):
        raise RuntimeError(f"Invalid {family} summary: {summary!r}")
    for field, kind in SUMMARY_TYPES.items():
        if field not in summary:
            if required:
                raise RuntimeError(f"Missing {family}.{field} in status: {summary!r}")
            continue
        value = summary[field]
        if kind == "number":
            valid = is_number(value)
        elif kind == "bool":
            valid = type(value) is bool
        elif kind == "uuid":
            valid = isinstance(value, str)
            if valid:
                try:
                    uuid.UUID(value)
                except (ValueError, TypeError, AttributeError):
                    valid = False
        else:
            valid = isinstance(value, str) and bool(value)
        if not valid:
            raise RuntimeError(f"Invalid {family}.{field} in status: {value!r}")


def parse_status(line):
    if STATUS_MARKER not in line:
        raise RuntimeError(f"Missing {STATUS_MARKER!r} in status reply: {line}")
    payload = line.split(STATUS_MARKER, 1)[1].strip()
    try:
        data = json.loads(payload)
    except (TypeError, ValueError) as error:
        raise RuntimeError(f"Malformed {STATUS_MARKER!r} JSON: {line}") from error
    if not isinstance(data, dict):
        raise RuntimeError(f"Status JSON is not an object: {line}")

    result = data.get("result")
    if not isinstance(result, str) or result not in VALID_RESULTS:
        raise RuntimeError(f"Unknown status result: {result!r}")
    if not isinstance(data.get("stage"), str) or not data["stage"]:
        raise RuntimeError(f"Invalid status stage: {data.get('stage')!r}")
    if not isinstance(data.get("checkpoint"), str):
        raise RuntimeError(f"Invalid status checkpoint: {data.get('checkpoint')!r}")
    if not isinstance(data.get("owner"), str) or not data["owner"]:
        raise RuntimeError(f"Invalid status owner: {data.get('owner')!r}")

    checks = data.get("checks")
    if not isinstance(checks, list):
        raise RuntimeError(f"Invalid status checks: {checks!r}")
    for item in checks:
        if not isinstance(item, dict):
            raise RuntimeError(f"Invalid check entry: {item!r}")
        if not isinstance(item.get("name"), str) or not item["name"]:
            raise RuntimeError(f"Invalid check name: {item!r}")
        if type(item.get("passed")) is not bool:
            raise RuntimeError(f"Non-boolean check passed: {item!r}")
        if "detail" not in item:
            raise RuntimeError(f"Missing check detail: {item!r}")

    for family in ("p01", "l10"):
        summary = data.get(family)
        if not isinstance(summary, dict):
            raise RuntimeError(f"Invalid {family} summary: {summary!r}")
        if result == "PASS":
            required = True
        elif result == "CHECKPOINT":
            required = family == "p01"
        else:
            required = False
        validate_summary(summary, family, required)

    if result == "PASS":
        for field in ARCHIVE_COUNTS:
            if type(data.get(field)) is not int:
                raise RuntimeError(f"Invalid status {field}: {data.get(field)!r}")
    for field in ("guidance", "orbital"):
        if type(data.get(field)) is not bool:
            raise RuntimeError(f"Invalid status {field}: {data.get(field)!r}")
    return data


def query_status(report, console, phase, timeout=None):
    if timeout is None:
        entry = console.send("astra hv status", STATUS_RE)
    else:
        entry = console.send("astra hv status", STATUS_RE, timeout=timeout)
    entry["phase"] = phase
    report["commands"].append(entry)
    return parse_status(entry["matchedLine"])


def wait_for(report, console, phase, predicate, timeout, label):
    deadline = time.monotonic() + timeout
    last = None
    while time.monotonic() < deadline:
        remaining = deadline - time.monotonic()
        if remaining <= 0:
            break
        status = query_status(report, console, phase, min(remaining, base.COMMAND_TIMEOUT))
        last = status
        if predicate(status):
            return status
        if status["result"] == "FAIL":
            raise RuntimeError(f"{label}: server reported FAIL: {status!r}")
        time.sleep(min(POLL_INTERVAL, max(0.0, deadline - time.monotonic())))
    raise TimeoutError(f"{label}: no expected status within {timeout}s; last={last!r}")


def at_checkpoint(status):
    return status["result"] == "CHECKPOINT" and status["checkpoint"] == "P01_ASCENT"


def terminal_reached(status):
    return status["result"] in ("PASS", "FAIL")


def compare_summary(report, label, before, after, families, include_checks=False):
    base.check(report, f"{label} owner persisted", before["owner"] == after["owner"],
               f"{before['owner']} -> {after['owner']}")
    for family in families:
        for field in SUMMARY_FIELDS:
            base.check(report, f"{label} {family} {field} persisted",
                       before[family][field] == after[family][field],
                       f"{before[family][field]!r} -> {after[family][field]!r}")
    if include_checks:
        base.check(report, f"{label} result persisted", before["result"] == after["result"],
                   f"{before['result']} -> {after['result']}")
        for field in ("guidance", "orbital"):
            base.check(report, f"{label} {field} persisted", before[field] == after[field],
                       f"{before[field]!r} -> {after[field]!r}")
        base.check(report, f"{label} server checks persisted",
                   before["checks"] == after["checks"],
                   f"{len(before['checks'])} vs {len(after['checks'])} checks")


def validate_server_checks(report, status, label):
    checks = status["checks"]
    names = [item["name"] for item in checks]
    base.check(report, f"{label} result PASS", status["result"] == "PASS", status["result"])
    base.check(report, f"{label} at least 20 checks", len(checks) >= 20, len(checks))
    base.check(report, f"{label} distinct check names", len(names) == len(set(names)), names)
    base.check(report, f"{label} all checks passed",
               all(item["passed"] is True for item in checks),
               [item["name"] for item in checks if item["passed"] is not True])
    report["serverChecks"] = checks


def validate_final_summaries(report, status, label):
    for family in ("p01", "l10"):
        summary = status[family]
        budget = BUDGETS[family]
        base.check(report, f"{label} {family} elapsed positive", summary["elapsed"] > 0,
                   summary["elapsed"])
        base.check(report, f"{label} {family} peak positive", summary["peak"] > 0,
                   summary["peak"])
        base.check(report, f"{label} {family} peak above 100km", summary["peak"] > 100_000,
                   summary["peak"])
        base.check(report, f"{label} {family} fuel used positive", summary["used"] > 0,
                   summary["used"])
        base.check(report, f"{label} {family} jettisoned nonnegative",
                   summary["jettisoned"] >= 0, summary["jettisoned"])
        base.check(report, f"{label} {family} jettisoned bounded by total fuel",
                   summary["jettisoned"] <= budget["used"] + 1e-6,
                   f"{summary['jettisoned']} > {budget['used']}")
        base.check(report, f"{label} {family} total propellant bounded",
                   summary["used"] + summary["jettisoned"] <= budget["used"] + 1e-6,
                   f"{summary['used'] + summary['jettisoned']} > {budget['used']}")
        base.check(report, f"{label} {family} energy positive", summary["energy"] > 0,
                   summary["energy"])
        base.check(report, f"{label} {family} energy bounded",
                   summary["energy"] <= budget["energy"] + 1e-9,
                   f"{summary['energy']} > {budget['energy']}")
        base.check(report, f"{label} {family} landed", summary["phase"] == "LANDED",
                   summary["phase"])
        base.check(report, f"{label} {family} inactive", summary["active"] is False,
                   summary["active"])
        base.check(report, f"{label} {family} flight verified", summary["flight"] is True,
                   summary["flight"])
        base.check(report, f"{label} {family} data collected", summary["collected"] is True,
                   summary["collected"])
        base.check(report, f"{label} {family} data analyzed", summary["analyzed"] is True,
                   summary["analyzed"])
    base.check(report, f"{label} p01 no orbit", status["p01"]["orbit"] is False,
               status["p01"]["orbit"])
    base.check(report, f"{label} l10 orbit verified", status["l10"]["orbit"] is True,
               status["l10"]["orbit"])
    base.check(report, f"{label} guidance research learned", status["guidance"] is True,
               status["guidance"])
    base.check(report, f"{label} orbital research learned", status["orbital"] is True,
               status["orbital"])


def validate_archive_counts(report, status, label):
    for field in ARCHIVE_COUNTS:
        base.check(report, f"{label} {field} integer", type(status.get(field)) is int,
                   status.get(field))
        base.check(report, f"{label} {field} expected",
                   status[field] == EXPECTED_ARCHIVE_COUNTS[field], status[field])
        report[field] = status[field]


def validate_no_duplicates(report, snapshots):
    p01_id = snapshots["checkpoint"]["p01"]["mission"]
    l10_id = snapshots["terminal"]["l10"]["mission"]
    base.check(report, "distinct p01 and l10 missions", p01_id != l10_id,
               f"{p01_id} == {l10_id}")
    for name in ("preResume", "terminal", "final"):
        base.check(report, f"{name} p01 mission id stable",
                   snapshots[name]["p01"]["mission"] == p01_id,
                   snapshots[name]["p01"]["mission"])
    for name in ("terminal", "final"):
        base.check(report, f"{name} l10 mission id stable",
                   snapshots[name]["l10"]["mission"] == l10_id,
                   snapshots[name]["l10"]["mission"])
    base.check(report, "single p01 mission record",
               len({snap["p01"]["mission"] for snap in snapshots.values()}) == 1,
               [snap["p01"]["mission"] for snap in snapshots.values()])
    base.check(report, "single l10 mission record",
               len({snapshots[name]["l10"]["mission"] for name in ("terminal", "final")}) == 1,
               [snapshots[name]["l10"]["mission"] for name in ("terminal", "final")])
    for field in ARCHIVE_COUNTS:
        base.check(report, f"{field} unchanged after final restart",
                   snapshots["terminal"][field] == snapshots["final"][field],
                   f"{snapshots['terminal'][field]} -> {snapshots['final'][field]}")


def validation_log(prefix, phase):
    return base.VALIDATION / f"{prefix}-{phase}.log"


def shutdown_process(process):
    if process is None:
        return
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


def main():
    base.PROFILE = base.CACHE / "gcyr-hv-server"
    base.PORT = 25575
    base.ROSETTA_PORT = 48795
    # Assimp's dedicated distribution bundles LWJGL Core, which vanilla servers do not ship.
    base.EXTRA_SERVER_MODS = (base.ROOT.parent / "AssimpLoader/build/distributions/assimploader-1.20.1-1.0.0-forge.jar",)

    timestamp = datetime.now().strftime("%Y%m%d-%H%M%S")
    prefix = "hv-program-" + timestamp
    level_name = prefix + "-" + uuid.uuid4().hex[:8]
    report = {
        "result": "FAIL",
        "timestamp": timestamp,
        "prefix": prefix,
        "levelName": level_name,
        "profile": str(base.PROFILE),
        "port": base.PORT,
        "rosettaPort": base.ROSETTA_PORT,
        "fixtureProfile": {
            "path": str(base.PROFILE),
            "levelName": level_name,
            "serverPort": base.PORT,
            "rosettaPort": base.ROSETTA_PORT,
            "freshLevel": True,
            "boots": 3,
        },
        "acceleration": {
            "testOnly": True,
            "factor": 20,
            "normalGameFactor": 1,
        },
        "budgets": BUDGETS,
        "logs": {},
        "pids": {},
        "commands": [],
        "assertions": [],
        "snapshots": {},
        "checkpoints": {},
        "serverChecks": [],
    }
    report_path = base.VALIDATION / f"{prefix}.json"
    state = {"process": None}

    try:
        occupied = base.require_ports_free()
        base.check(report, "ports free before mutation", not occupied,
                   f"occupied: {occupied}" if occupied
                   else f"{base.PORT}, {base.ROSETTA_PORT} free")
        base.prepare_profile(report, level_name)
        with (base.PROFILE / "user_jvm_args.txt").open("a", encoding="utf-8") as args_file:
            args_file.write("-Dastra.hv.fixture=true\n")
        base.VALIDATION.mkdir(parents=True, exist_ok=True)
        for phase in ("boot1", "boot2", "boot3"):
            report["logs"][f"{phase}Log"] = str(validation_log(prefix, phase))

        console = base.boot(prefix, "boot1", report, state)
        fixture_line = base.command(report, console, "boot1", "astra hv fixture", FIXTURE_RE)
        base.check(report, "boot1 fixture ready", bool(FIXTURE_RE.search(fixture_line)),
                   fixture_line)
        start_line = base.command(report, console, "boot1", "astra hv verify start", START_RE)
        base.check(report, "boot1 verify started", bool(START_RE.search(start_line)),
                   start_line)
        checkpoint = wait_for(report, console, "boot1", at_checkpoint,
                              CHECKPOINT_TIMEOUT, "boot1 P01_ASCENT checkpoint")
        base.check(report, "checkpoint elapsed in [100,110)",
                   100 <= checkpoint["p01"]["elapsed"] < 110,
                   checkpoint["p01"]["elapsed"])
        base.check(report, "checkpoint mission active",
                   checkpoint["p01"]["active"] is True, checkpoint["p01"]["active"])
        base.check(report, "checkpoint p01 phase COAST",
                   checkpoint["p01"]["phase"] == CHECKPOINT_PHASE,
                   checkpoint["p01"]["phase"])
        report["snapshots"]["checkpoint"] = checkpoint
        report["checkpoints"]["P01_ASCENT"] = checkpoint
        saved = base.command(report, console, "boot1", "save-all flush", base.SAVED_RE)
        base.check(report, "boot1 save-all flush", bool(base.SAVED_RE.search(saved)), saved)
        base.shutdown(report, state, "boot1")

        console = base.boot(prefix, "boot2", report, state)
        frozen = query_status(report, console, "boot2")
        base.check(report, "boot2 checkpoint restored", at_checkpoint(frozen),
                   {"result": frozen["result"], "checkpoint": frozen["checkpoint"]})
        compare_summary(report, "restart frozen p01", checkpoint, frozen, ("p01",))
        report["snapshots"]["preResume"] = frozen
        resume_line = base.command(report, console, "boot2", "astra hv verify resume",
                                   RESUME_RE)
        base.check(report, "boot2 verify resumed", bool(RESUME_RE.search(resume_line)),
                   resume_line)
        terminal = wait_for(report, console, "boot2", terminal_reached,
                            TERMINAL_TIMEOUT, "boot2 terminal result")
        base.check(report, "terminal result PASS", terminal["result"] == "PASS",
                   terminal["result"])
        report["snapshots"]["terminal"] = terminal
        report["terminal"] = terminal
        validate_server_checks(report, terminal, "terminal")
        validate_final_summaries(report, terminal, "terminal")
        validate_archive_counts(report, terminal, "terminal")
        saved = base.command(report, console, "boot2", "save-all flush", base.SAVED_RE)
        base.check(report, "boot2 save-all flush", bool(base.SAVED_RE.search(saved)), saved)
        base.shutdown(report, state, "boot2")

        console = base.boot(prefix, "boot3", report, state)
        final = query_status(report, console, "boot3")
        report["snapshots"]["final"] = final
        base.check(report, "final result PASS persisted", final["result"] == "PASS",
                   final["result"])
        validate_archive_counts(report, final, "final restart")
        compare_summary(report, "final restart", terminal, final,
                        ("p01", "l10"), include_checks=True)
        validate_no_duplicates(report, report["snapshots"])
        saved = base.command(report, console, "boot3", "save-all flush", base.SAVED_RE)
        base.check(report, "boot3 save-all flush", bool(base.SAVED_RE.search(saved)), saved)
        base.shutdown(report, state, "boot3")
        base.check(report, "three clean shutdowns", all(
            report.get(f"{phase}ExitCode") == 0
            for phase in ("boot1", "boot2", "boot3")),
            {phase: report.get(f"{phase}ExitCode")
             for phase in ("boot1", "boot2", "boot3")})
        report["result"] = "PASS"
    except BaseException as error:
        report["result"] = "FAIL"
        report["error"] = f"{type(error).__name__}: {error}"
    finally:
        try:
            shutdown_process(state["process"])
        except BaseException as error:
            report["cleanupError"] = f"{type(error).__name__}: {error}"
            report["result"] = "FAIL"
        report["externalChecks"] = list(report["assertions"])
        report["exitCodes"] = {
            phase: report[f"{phase}ExitCode"]
            for phase in ("boot1", "boot2", "boot3")
            if f"{phase}ExitCode" in report
        }
        report_path.parent.mkdir(parents=True, exist_ok=True)
        report_path.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
        passed = sum(1 for entry in report["assertions"] if entry["passed"])
        print(json.dumps({
            "result": report["result"],
            "prefix": prefix,
            "levelName": level_name,
            "report": str(report_path),
            "assertions": f"{passed}/{len(report['assertions'])}",
            "error": report.get("error"),
        }, indent=2), flush=True)
    return 0 if report["result"] == "PASS" else 1


if __name__ == "__main__":
    sys.exit(main())
