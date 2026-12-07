"""Verify GT foundation lifecycle in the isolated GCYR client, without consuming blocks."""
import argparse
import json
import os
from pathlib import Path
import time

ROOT = Path(__file__).resolve().parents[1]
GAME = ROOT / ".local-cache/gcyr-client"
os.environ.setdefault("ROCKET_BRIDGE_PORT", "48792")
os.environ.setdefault("ROCKET_BRIDGE_TOKEN_FILE", str(GAME / "RosettaRemoteDebugBridge/remote-token.txt"))
from flight_probe import request
from srg_probe import srg


def operate(action):
    code = (ROOT / "tools/probes/launch_foundation.java").read_text(encoding="utf-8")
    # The shared mapper is name-based; protect record/collection methods from MC aliases.
    for name in ("x", "y", "z"):
        code = code.replace(f"cell.{name}()", f"cell.probe_{name}()")
    code = code.replace("getParts().size()", "getParts().probe_size()")
    code = code.replace(".getInventory()", ".probe_inventory()")
    code = srg(code)
    for name in ("x", "y", "z", "size"):
        code = code.replace(f"probe_{name}()", f"{name}()")
    code = code.replace(".probe_inventory()", ".getInventory()")
    response = request("exec", {"code": code, "args": [action]})
    if not response.get("ok"):
        raise RuntimeError(json.dumps(response, ensure_ascii=False))
    value = response["result"]["result"].rsplit("  [", 1)[0]
    return json.loads(value) if value.startswith("{") else value


def await_ready():
    deadline = time.monotonic() + 25
    while time.monotonic() < deadline:
        state = operate("status")
        if state["ready"]:
            if state["ports"] != 6 or not state["layoutMatches"]:
                raise AssertionError(state)
            return state
        time.sleep(0.5)
    raise AssertionError(f"GT structure did not form: {state}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--resume", action="store_true", help="Check the saved foundation after client restart")
    args = parser.parse_args()
    print(operate("prepare"), flush=True)
    if args.resume:
        state = await_ready()
        if state["cargo"] != 7:
            raise AssertionError(f"Saved cargo changed: {state}")
        (ROOT / ".local-cache/launch-foundation-reload.json").write_text(
            json.dumps(state, indent=2) + "\n", encoding="utf-8")
        print(json.dumps(state, indent=2))
        return
    deadline = time.monotonic() + 25
    while True:
        built = operate("build")
        if built != "chunks pending":
            break
        if time.monotonic() >= deadline:
            raise TimeoutError("Foundation chunks were not ready")
        time.sleep(1)
    formed = await_ready()
    seeded = operate("seed-cargo")
    broken = operate("break")
    if broken["ready"] or broken["cargo"] != 7:
        raise AssertionError(broken)
    operate("restore")
    restored = await_ready()
    if restored["cargo"] != 7 or restored["revision"] <= broken["revision"]:
        raise AssertionError(restored)
    report = {"formed": formed, "seeded": seeded, "broken": broken, "restored": restored}
    output = ROOT / ".local-cache/launch-foundation-runtime.json"
    output.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(report, indent=2))


if __name__ == "__main__":
    main()
