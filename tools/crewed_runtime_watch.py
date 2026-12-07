"""Observe a natural crewed flight without skipping ticks or changing mission state."""
import argparse
from datetime import datetime
import json
from pathlib import Path
import re
import time

from spacecraft_probe import ROOT, operate, camera, capture, client_state


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--seconds", type=float, default=900)
    parser.add_argument("--return-after-orbit", type=float)
    parser.add_argument("--output", type=Path, default=ROOT / ".local-cache/validation/square-flight.json")
    args = parser.parse_args()
    args.output.parent.mkdir(parents=True, exist_ok=True)
    report = dict(started=datetime.now().isoformat(), forced_phase_changes=False, samples=[], frames=[])
    last_phase, last_dimension, orbit_since, return_sent = None, None, None, False
    began, last_print = time.monotonic(), 0
    while time.monotonic()-began < args.seconds:
        state = operate()
        if not isinstance(state, dict):
            raise RuntimeError(state)
        state["elapsedSeconds"] = round(time.monotonic()-began, 2)
        client = client_state()
        state["client"] = client
        match = re.search(r"fps=(\d+)", client)
        state["fps"] = int(match[1]) if match else None
        report["samples"].append(state)
        phase, dimension = state["phase"], state["dimension"]
        changed = phase != last_phase or dimension != last_dimension
        if changed:
            mode = "recovery" if phase == "CHUTES" else "orbit" if phase in ("ORBIT", "SPS_SETTLE", "DEORBIT", "SM_SEPARATION", "REENTRY", "LANDED") else "sla" if phase in ("SLA_DEPLOY", "CSM_SEPARATION", "COAST") else "assembly"
            camera(mode)
            time.sleep(.4)
            path = capture("square-"+phase.lower()+"-"+dimension.split(":")[-1])
            report["frames"].append(dict(phase=phase, dimension=dimension, file=str(path.relative_to(ROOT)), mode=mode))
        now = time.monotonic()
        if changed or now-last_print >= 20:
            print(json.dumps({k:state[k] for k in ("elapsedSeconds", "dimension", "phase", "phaseTicks", "y", "vy", "fps", "serverTickMs", "mounted", "leases")}), flush=True)
            last_print = now
        last_phase, last_dimension = phase, dimension
        if phase == "ORBIT" and state["safeOrbit"]:
            if orbit_since is None:
                orbit_since = now
            if args.return_after_orbit is not None and not return_sent and now-orbit_since >= args.return_after_orbit:
                report["returnCommand"] = operate("deorbit")
                return_sent = True
                print("RETURN COMMAND SENT", flush=True)
        report["finished"] = datetime.now().isoformat()
        args.output.write_text(json.dumps(report, ensure_ascii=False, indent=2)+"\n", encoding="utf-8")
        if phase == "LANDED":
            print("NATURAL LANDING OBSERVED", flush=True)
            return
        time.sleep(1)
    print("OBSERVATION WINDOW ENDED", flush=True)


if __name__ == "__main__":
    main()
