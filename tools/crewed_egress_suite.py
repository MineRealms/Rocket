"""Exercise the real client exit key and control packets on an isolated test pad."""
import argparse
from datetime import datetime
import json
from pathlib import Path
import time

from spacecraft_probe import ROOT, operate, client


def exit_key(held):
    client("cn.minerealms.ImmersiveAstra.client.rocket.RocketClient.EXIT.setDown("
           + str(held).lower() + ");reply.complete(\"exit key updated\");")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", type=Path, default=ROOT / ".local-cache/validation/square-egress.json")
    args = parser.parse_args()
    result = dict(started=datetime.now().isoformat(), checks={})
    try:
        client("c.setScreen(null);reply.complete(\"controls available\");")
        operate("seat")
        state = operate("shift")
        assert state["mounted"], "Vanilla dismount bypassed the restraints"
        result["checks"]["shift_blocked"] = state
        exit_key(True)
        time.sleep(3.4)
        state = operate()
        assert state["mounted"] and state["exitTicks"] == 0 and state["exitStatus"] == "seated", state
        result["checks"]["seated_hold_blocked"] = state
        exit_key(False)
        operate("hatch")
        time.sleep(.5)
        state = operate()
        assert state["cabinFree"] and state["exitStatus"] == "ready", state
        result["checks"]["hatch_ready"] = state
        exit_key(True)
        time.sleep(1)
        state = operate()
        assert state["mounted"] and 0 < state["exitTicks"] < 60, state
        result["checks"]["short_hold_retained"] = state
        exit_key(False)
        time.sleep(.5)
        state = operate()
        assert state["mounted"] and state["exitTicks"] == 0, state
        result["checks"]["release_resets"] = state
        exit_key(True)
        deadline = time.monotonic() + 6
        while time.monotonic() < deadline:
            state = operate()
            if not state["mounted"]:
                break
            time.sleep(.25)
        assert not state["mounted"], "Holding the exit key did not release the player"
        result["checks"]["full_hold_exits"] = state
        result["result"] = "PASS"
    finally:
        exit_key(False)
        result["finished"] = datetime.now().isoformat()
        args.output.parent.mkdir(parents=True, exist_ok=True)
        args.output.write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(dict(result=result["result"], checks=list(result["checks"])), indent=2))


if __name__ == "__main__":
    main()
