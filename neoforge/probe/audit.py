"""Compare the Forge static asset inventory against a complete FlightProbe run."""
import argparse
import re
from pathlib import Path


def main():
    args = argparse.ArgumentParser(description=__doc__)
    args.add_argument("log", type=Path)
    options = args.parse_args()
    repo = Path(__file__).resolve().parents[2]
    assets = repo / "forge/src/main/resources/assets/immersiveastra"
    log = options.log.read_text(encoding="utf8", errors="replace")
    if "ASTRA_PROBE_FAIL" in log or "ASTRA_PROBE_PASS" not in log:
        raise SystemExit("The development server probe did not pass")
    for line in log.splitlines():
        if "dirtySyncFields" in line or "dirtyPersistedFields" in line:
            raise SystemExit(line)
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
    for marker in ("ASTRA_SURVIVAL_GATES_OK", "ASTRA_MULTISTATION_OK", "ASTRA_SHUTTLE_OK", "ASTRA_SHUTTLE_HEAVY_OK",
                   "ASTRA_WORKFLOW_PASS", "ASTRA_LIFT_SIGNAL_OK", "ASTRA_LIFT_FREIGHT_OK", "ASTRA_FREIGHT_PORTS_OK", "ASTRA_TELEMETRY_OK",
                   "ASTRA_FREIGHT_FLIGHT_OK C20 amount=7", "ASTRA_FREIGHT_FLIGHT_OK H40 amount=125",
                   "ASTRA_STATION_ANNEX_OK", "ASTRA_STATION_AIRLOCK_OK", "ASTRA_DOCK_OK",
                   "ASTRA_STATION_FULL_OK", "ASTRA_ORBIT_OK moon", "ASTRA_ORBIT_OK earth"):
        if marker not in log:
            raise SystemExit("Missing " + marker)
    expected_expeditions = (
        "MARS", "BELT_SURVEY", "VENUS", "MERCURY", "PROXIMA", "CERES", "JUPITER_ORBIT", "IO", "EUROPA",
        "GANYMEDE", "SATURN_RINGS", "ENCELADUS", "TITAN", "PLUTO", "BARNARDA_C",
    )
    completed_expeditions = tuple(re.findall(r"\bASTRA_EXPEDITION_OK ([A-Z_]+)\b", log))
    if completed_expeditions != expected_expeditions:
        raise SystemExit(f"Expected all 15 expedition returns in chart order, got {completed_expeditions}")
    if log.count("ASTRA_RECOVERED ") != 9 or log.count("ASTRA_CROSS ") != 18:
        raise SystemExit("Unexpected number of flight recoveries or dimension crossings")
    required = {
        "assembler/industry/ev/orbital_atlas", "assembler/industry/iv/belt_pack",
        "assembler/industry/iv/argon_drive", "assembly_line/industry/luv/xenon_drive",
        "assembly_line/industry/zpm/helium_drive", "assembler/industry/iv/argon_cell",
        "assembly_line/industry/luv/xenon_cell", "assembly_line/industry/zpm/helium_cell",
        "assembly_line/industry/luv/phase_core", "centrifuge/industry/iv/phase_xenon",
        "assembler/freight/console", "assembler/freight/dispatch_bus", "assembler/freight/receiving_bus",
        "assembler/freight/return_dock", "assembler/freight/heavy_return_dock", "assembler/workflow/coil", "assembler/workflow/wire_relay",
        "assembler/telemetry/pad", "assembler/telemetry/modular_core", "assembly_line/telemetry/local_computer",
        "assembler/workflow/flight", "assembler/workflow/logistics", "assembler/workflow/signals",
        "assembler/workflow/pipe_gate", "assembler/workflow/pipe_meter",
        "assembly_line/station_engineering/luv_station_custody_fluid_input",
    }
    recipes = set(re.findall(r"^ASTRA_RECIPE immersiveastra:([a-z0-9_./-]+)$", log, re.MULTILINE))
    if required - recipes:
        gaps.append(f"Missing core recipes: {sorted(required - recipes)}")
    if gaps:
        raise SystemExit("\n".join(gaps))


if __name__ == "__main__":
    main()
