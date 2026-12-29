"""Offline factory accounting. Run with Python 3.10+ and JDK 17+ from any directory.

    python tools/verify_industry_economy.py
    python tools/verify_industry_economy.py --batches 32 --grade 0
    python tools/verify_industry_economy.py --stress
    python tools/verify_industry_economy.py --gt-jar path/to/gtceu.jar

No game runtime or cached game state is used. The Java audit runs production
templates, transit pricing and the actual industrial load model in a temporary
directory. It prints a CSV to stdout. Failures go to stderr.
"""
import argparse
from pathlib import Path
import re
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
JAVA = Path("src/main/java/cn/minerealms/ImmersiveAstra")
COMMON = ROOT / "common" / JAVA
INDUSTRY = COMMON / "environment/industry"


def read(path):
    return path.read_text(encoding="utf-8")


def unique(pattern, text, name):
    matches = re.findall(pattern, text)
    if len(matches) != 1:
        raise ValueError(f"Expected one {name}, found {len(matches)}")
    return matches[0]


def production_inputs(loader):
    """Fail closed on changed pricing, sampling or recipe registration."""
    root = ROOT / loader / JAVA
    freight = read(root / "freight/InterplanetaryFreight.java")
    port = read(root / "freight/FreightPort.java")
    route = read(root / "freight/FreightData.java")
    recipe = read(root / "compat/industry/PlanetaryRecipes.java")
    for expression in (".duration(job.ticks()).EUt(GTValues.VA[job.tier()])",
                       "recipe.outputFluids(recovered)", "recipe.notConsumable(item(job.catalyst()))"):
        if expression not in recipe:
            raise ValueError(f"{loader}: review changed registration of {expression}")
    if loader == "neoforge":
        station = read(root / "station/StationService.java")
        if "spendShuttleSupplies(eu, fuel, oxidizer)" not in freight:
            raise ValueError("Review changed NeoForge freight debit")
        debit = ("spend(eu, 16_000)", "orbit.fuel -= fuel", "orbit.oxidizer -= oxidizer")
    else:
        station = freight
        debit = ("station.energy -= eu", "station.fuel -= fuel", "station.oxidizer -= oxidizer")
    if any(expression not in station for expression in debit):
        raise ValueError(f"{loader}: review changed station payment")
    for expression in ("TransitPlan.charge(tier,plan.source().body(),plan.target().body(),ledger.getGameTime(),true)",
                       "OrbitalVessels.debit(ledger,plan.ship(),cost)"):
        if expression not in freight:
            raise ValueError(f"{loader}: review changed freight debit {expression}")
    for expression in ("now + InterplanetaryFreight.LOADING_TICKS", "now + flight.travel"):
        if expression not in route:
            raise ValueError(f"{loader}: review changed freight timing")
    numbers = [unique(r"\b" + key + r"\s*=\s*(\d+)", source, key)
               for key, source in (("LOADING_TICKS", freight), ("SLOTS", port), ("maxBatch", route))]
    # Compile only the three pure arithmetic expressions, in their actual order.
    charges = [unique(r"\bint " + name + r"\s*=\s*([^;]+);", freight, name)
               for name in ("fuel", "oxidizer", "eu")]
    if not all(re.fullmatch(r"[a-z0-9_ ()+*/-]+", expr) for expr in charges):
        raise ValueError("Review changed charge expression")
    return numbers, charges


def inputs():
    numbers, charges = production_inputs("forge")
    if (numbers, charges) != production_inputs("neoforge"):
        raise ValueError("Forge and NeoForge differ in shipment pricing or capacity")
    load = read(INDUSTRY / "IndustryMap.java")
    heat = unique(r"heat \+= ([^;]+);", load, "meter heat")
    if heat != "Math.max(1, (64 - Long.numberOfLeadingZeros(Math.abs(watts))) / 3)":
        raise ValueError("Review changed heat calculation")
    if "a.canRetire(++site.idle)" not in read(INDUSTRY / "Industry.java"):
        raise ValueError("Review changed site retirement policy")
    return f"""package cn.minerealms.ImmersiveAstra.environment.industry;
final class Rates {{
    static final int LOADING={numbers[0]}, SLOTS={numbers[1]}, BATCH={numbers[2]};
    static int heat(long watts) {{ return {heat}; }}
    static int[] charge(long travel) {{
        int fuel={charges[0]}, oxidizer={charges[1]}, eu={charges[2]};
        return new int[] {{fuel,oxidizer,eu}};
    }}
}}
"""


def verify_voltage(jar):
    """Optional check against the installed GTCEu binary, without loading any mod."""
    javap = shutil.which("javap")
    if not javap:
        settings = subprocess.run(["java", "-XshowSettings:properties", "-version"],
                                  capture_output=True, text=True, check=True).stderr
        home = unique(r"java.home = (.+)", settings, "java.home")
        javap = str(Path(home) / "bin" / "javap")
    text = subprocess.check_output([javap, "-classpath", str(jar), "-c",
                                    "com.gregtechceu.gtceu.api.GTValues"], text=True)
    array = text.split("Field VA:[I")[0].rsplit("newarray", 1)[-1]
    values = re.findall(r"(?:bipush|sipush)\s+(\d+)|// int (\d+)|iconst_(\d+)", array)
    amounts = [int(a or b or c) for a, b, c in values]
    if amounts[12:18] != [6, 30720, 7, 122880, 8, 491520]:
        raise ValueError("GTValues.VA has changed, review recipe prices")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--batches", type=int, default=128, choices=range(1, 1025), metavar="1..1024")
    parser.add_argument("--grade", type=int, default=4, choices=range(6))
    parser.add_argument("--gt-jar", type=Path)
    parser.add_argument("--stress", action="store_true", help="Test the idle timeout at maximum wear")
    args = parser.parse_args()
    if args.gt_jar:
        verify_voltage(args.gt_jar)
    with tempfile.TemporaryDirectory(prefix="ia-economy-") as folder:
        rates = Path(folder) / "Rates.java"
        rates.write_text(inputs(), encoding="utf-8")
        sources = [COMMON / name for name in ("planetary/shared/SurveySite.java",
                                               "planetary/shared/PlanetProcess.java",
                                               "core/celestial/TransitPlan.java",
                                               "environment/industry/IndustrialLoad.java")]
        sources.extend([rates, ROOT / "tools/industry/FactoryEconomy.java"])
        subprocess.run(["javac", "--release", "17", "-encoding", "UTF-8", "-d", folder,
                        *map(str, sources)], check=True)
        subprocess.run(["java", "-cp", folder, "cn.minerealms.ImmersiveAstra.environment.industry.FactoryEconomy",
                        "stress" if args.stress else str(args.batches), str(args.grade)], check=True)


if __name__ == "__main__":
    main()
