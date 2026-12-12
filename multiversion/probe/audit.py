"""Compare the Forge static asset inventory against a complete FlightProbe run."""
import argparse
import re
from pathlib import Path


def main():
    args = argparse.ArgumentParser(description=__doc__)
    args.add_argument("log", type=Path)
    options = args.parse_args()
    repo = Path(__file__).resolve().parents[2]
    assets = next(repo.glob("forge-1.20.1-*-mdk/src/main/resources/assets/immersiveastra"))
    log = options.log.read_text(encoding="utf8", errors="replace")
    if "ASTRA_PROBE_FAIL" in log or "ASTRA_PROBE_PASS" not in log:
        raise SystemExit("The development server probe did not pass")
    for line in log.splitlines():
        if "immersiveastra:" in line and ("Attempted to add GTRecipe" in line or "failed to add recipe" in line):
            raise SystemExit(line)
    gaps = []
    for name, folder in [("item", "models/item"), ("block", "blockstates"), ("entity_type", None)]:
        ids = set(re.findall(r"REGISTRY " + name + " ([a-z0-9_./-]+)", log))
        print(name, len(ids))
        if not ids:
            raise SystemExit("Missing registry dump")
        if not folder:
            continue
        old = {p.stem for p in (assets / folder).glob("*.json")} - {"example_item", "example_block"}
        missing = old - ids
        if name == "block":
            # Kits retain the original names. Formed GT machines have distinct block IDs.
            missing = {key for key in missing if not (key.startswith("station_") and key + "_controller" in ids)}
        if missing:
            gaps.append(f"Unmapped {name} assets: {sorted(missing)}")
        print(f"  {len(old) - len(missing)}/{len(old)} legacy static names accounted for")
    print("recipes", len(set(re.findall(r"ASTRA_RECIPE (immersiveastra:[a-z0-9_./-]+)", log))))
    for marker in ("ASTRA_STATION_ANNEX_OK", "ASTRA_STATION_AIRLOCK_OK", "ASTRA_DOCK_OK",
                   "ASTRA_STATION_FULL_OK", "ASTRA_ORBIT_OK moon", "ASTRA_ORBIT_OK earth"):
        if marker not in log:
            raise SystemExit("Missing " + marker)
    if log.count("ASTRA_RECOVERED ") != 9 or log.count("ASTRA_CROSS ") != 18:
        raise SystemExit("Unexpected number of flight recoveries or dimension crossings")
    if gaps:
        raise SystemExit("\n".join(gaps))


if __name__ == "__main__":
    main()
