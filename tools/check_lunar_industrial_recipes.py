"""Static contract check for optional GTCA/GTNN lunar industrial recipes (docs/30, docs/31).

Parses LunarIndustrialRecipes.java and verifies: recipe ID prefix and uniqueness, HV-only
assembler use within GTM 7.5.3 slot limits, guarded registry IDs, forbidden mission outputs,
no direct GTCA/GTNN class references, no in-recipe loops, no clash with mainline LunarRecipes,
and prints which recipes register for GTM+GCYR, +GTNN, +GTCA and both extensions.
This is a source-level check; runtime registration still needs the dedicated-server smoke log.
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra"
SOURCE = JAVA / "compat/industry/LunarIndustrialRecipes.java"
MAINLINE = JAVA / "lunar/gt/LunarRecipes.java"

# GTM 7.5.3 GTRecipeTypes.ASSEMBLER_RECIPES.setMaxIOSize(9, 1, 1, 0)
ASSEMBLER_ITEM_INPUTS, ASSEMBLER_FLUID_INPUTS = 9, 1
FORBIDDEN_OUTPUTS = ("LUNAR_SAMPLE", "LUNAR_DATA", "CREW_CERTIFICATE", "VACUUM_CERTIFICATE")
# Registry-ID constant -> extension that provides it.
PROVIDER_OF = {
    "duralPlate": "gtca", "duralFrame": "gtca", "dinp": "gtca",
    "kaolinite": "gtnn", "wollastonite": "gtnn",
}
EXPECTED_IDS = {
    "GTCA_DURAL_PLATE": ("gtca", "dural_plate"),
    "GTCA_DURAL_FRAME": ("gtca", "dural_frame"),
    "GTCA_DINP": ("gtca", "diisononyl_phthalate"),
    "GTNN_KAOLINITE_DUST": ("gtceu", "kaolinite_dust"),
    "GTNN_WOLLASTONITE_DUST": ("gtceu", "wollastonite_dust"),
}
ENVIRONMENTS = {
    "GTM+GCYR": set(),
    "GTM+GCYR+GTNN": {"gtnn"},
    "GTM+GCYR+GTCA": {"gtca"},
    "GTM+GCYR+GTNN+GTCA": {"gtnn", "gtca"},
}


def parse_recipes(source):
    """Yield (guard_vars, provider, name, body) for each assembler call inside an if-guard."""
    recipes = []
    for guard in re.finditer(r"if \(([^)]*)\) \{(.*?)\n        \}", source, re.S):
        variables = set(re.findall(r"(\w+) != null", guard.group(1)))
        for call in re.finditer(r'assembler\("([^"]+)", "([^"]+)"\)(.*?)\.save\(provider\);',
                                guard.group(2), re.S):
            recipes.append((variables, call.group(1), call.group(2), call.group(3)))
    return recipes


def main():
    source = SOURCE.read_text(encoding="utf-8")
    mainline = MAINLINE.read_text(encoding="utf-8")
    errors = []

    def check(condition, message):
        if not condition:
            errors.append(message)

    check("public static void register(Consumer<FinishedRecipe> provider)" in source,
          "fixed register(Consumer<FinishedRecipe>) entry point missing")
    check(not re.search(r"dev\.arbor|net\.mordgren|GTValues\.(EV|IV|LuV)|Titanium", source),
          "direct GTNN/GTCA class or EV+ reference")
    check('"lunar_industrial/" + provider + "/" + name' in source, "recipe ID prefix changed")
    for constant, (namespace, path) in EXPECTED_IDS.items():
        check(re.search(rf'{constant} = id\("{namespace}", "{path}"\)', source),
              f"{constant} is not {namespace}:{path}")
    check("item == Items.AIR" in source and "fluid == Fluids.EMPTY" in source,
          "air/empty registry fallbacks are not rejected")

    recipes = parse_recipes(source)
    check(6 <= len(recipes) <= 10, f"expected 6-10 recipes, found {len(recipes)}")
    check(source.count(".save(provider)") == len(recipes), "recipe outside a registry guard")
    names = [f"{provider}/{name}" for _, provider, name, _ in recipes]
    check(len(names) == len(set(names)), f"duplicate recipe IDs: {names}")
    mainline_names = set(re.findall(r'assembler\("([^"]+)"\)', mainline))
    for _, _, name, _ in recipes:
        check(name not in mainline_names and f"compat/gtca/{name}" not in mainline_names,
              f"{name} duplicates a mainline LunarRecipes ID")

    for variables, provider, name, body in recipes:
        label = f"{provider}/{name}"
        used = set(re.findall(r"new (?:ItemStack|FluidStack)\((\w+),", body))
        check(used <= variables, f"{label} uses unguarded registry values {used - variables}")
        needed = {PROVIDER_OF[v] for v in variables}
        expected_provider = "_".join(sorted(needed, key=["gtca", "gtnn"].index))
        check(provider == expected_provider, f"{label} provider tag does not match guard {needed}")
        item_inputs = len(re.findall(r"\.inputItems\(", body))
        fluid_inputs = len(re.findall(r"\.inputFluids\(", body))
        check(item_inputs <= ASSEMBLER_ITEM_INPUTS, f"{label}: {item_inputs} item inputs")
        check(fluid_inputs <= ASSEMBLER_FLUID_INPUTS, f"{label}: {fluid_inputs} fluid inputs")
        check(len(re.findall(r"\.outputItems\(", body)) == 1, f"{label}: expected one output")
        check(".EUt(hv)" in body, f"{label} is not an HV recipe")
        output = re.search(r"\.outputItems\((\w+\.\w+)\.get\(\)", body)
        check(output is not None, f"{label}: output is not existing Lunar/Hv content")
        if output:
            symbol = output.group(1)
            check(symbol.split(".")[1] not in FORBIDDEN_OUTPUTS, f"{label} outputs {symbol}")
            check(f".inputItems({symbol}.get()" not in body, f"{label} consumes its own output")
        check(not re.search(r"rp_1|kerosene|LiquidOxygen|Oxygen", body),
              f"{label} touches propellant; fuel stays on GTNN's own lines")

    if errors:
        print("LunarIndustrialRecipes check FAILED:")
        for message in errors:
            print(" -", message)
        sys.exit(1)

    print(f"LunarIndustrialRecipes: {len(recipes)} guarded HV assembler recipes checked")
    for environment, installed in ENVIRONMENTS.items():
        active = [f"{p}/{n}" for v, p, n, _ in recipes if {PROVIDER_OF[x] for x in v} <= installed]
        print(f"  {environment:<22} {len(active)} recipes" + (": " + ", ".join(active) if active else ""))


if __name__ == "__main__":
    main()
