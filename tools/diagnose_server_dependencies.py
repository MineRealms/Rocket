"""Read-only checks for the dedicated-server cluster and client-loading reports."""

import argparse
import json
import re
import subprocess
from collections import Counter
from pathlib import Path
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
METALS = ("copper", "tin", "lead", "silver")
ERROR = re.compile(r"Output item 0 of recipe (thaumcraft:compat/native_\w+_cluster_smelting) is empty")
DIST = re.compile(r"DISTXFORM.*Attempted to load class (\S+) for invalid dist DEDICATED_SERVER")
RHINO = re.compile(r"\[Rhino\] Failed to get declared methods for ([\w.$]+).*invalid dist DEDICATED_SERVER")
ACCESSOR = re.compile(r"failed to scan annotation interface .*ConfigAccessor .*handling class class (\S+)")
CLIENT = "com/lowdragmc/lowdraglib/gui/editor/annotation/LDLRegisterClient"


def disassemble(javap, jar, name):
    return subprocess.run([str(javap), "-c", "-p", "-classpath", str(jar), name],
                          capture_output=True, text=True, check=True).stdout


def require(text, *needles):
    for needle in needles:
        if needle not in text:
            raise ValueError(f"Expected bytecode or log evidence missing: {needle}")


def clusters(log, javap, tc, gt):
    expected = {f"thaumcraft:compat/native_{metal}_cluster_smelting" for metal in METALS}
    actual = Counter(ERROR.findall(log))
    verified = "IA_CLUSTER indexed furnace outputs matched 4 present recipes" in log
    if verified and not actual:
        print("Forge: all four indexed GT furnace outputs matched the furnace lookup")
        return
    if set(actual) != expected:
        raise ValueError(f"Different cluster diagnostics: {dict(actual)}")
    with ZipFile(tc) as archive:
        for metal in METALS:
            name = f"data/thaumcraft/recipes/compat/native_{metal}_cluster_smelting.json"
            recipe = json.loads(archive.read(name))
            tag = f"forge:ingots/{metal}"
            if (recipe["type"] != "thaumcraft:common_metal_smelting"
                    or recipe["result"] != {"tag": tag, "count": 2}
                    or recipe["ingredient"] != {"item": f"thaumcraft:native_{metal}_cluster"}
                    or recipe["conditions"] != [{"type": "forge:not",
                          "value": {"type": "forge:tag_empty", "tag": tag}}]):
                raise ValueError(f"Different recipe: {name}")
            print(f"{metal}: {tag} x2, guarded by nonempty tag")
    prefix = "dev.tc4port.thaumcraft.recipe."
    smelting = disassemble(javap, tc, prefix + "CommonMetalSmeltingRecipe")
    require(smelting, "m_8043_(net.minecraft.core.RegistryAccess)", "CommonMetalRecipeOutput.resolve")
    tagged = disassemble(javap, tc, prefix + "CommonMetalRecipeOutput$Tagged")
    require(tagged, "HolderLookup$Provider", "Optional.flatMap", "ItemStack.f_41583_", "Optional.orElse")
    conversion = disassemble(javap, gt, "com.gregtechceu.gtceu.api.recipe.GTRecipeType")
    require(conversion, "toGTrecipe(", "RegistryAccess.m_206165_", "Recipe.m_8043_", "GTRecipeBuilder.outputItems")
    builder = disassemble(javap, gt, "com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder")
    require(builder, "outputItems(net.minecraft.world.item.ItemStack)", "missingIngredientError",
            "{} {} {} of recipe {} is empty")
    print("TC4R tagged output -> GTRecipeType.toGTrecipe -> GTRecipeBuilder.missingIngredientError")
    print("The log does not establish the final post-reload tag contents or furnace output.")


def client_loads(platform, log):
    rejected = Counter(DIST.findall(log))
    reflected = Counter(RHINO.findall(log))
    accessors = Counter(ACCESSOR.findall(log))
    print(f"{platform}: {sum(rejected.values())} rejected client loads, "
          f"{sum(reflected.values())} Rhino reports, {sum(accessors.values())} accessor reports")
    for name, count in sorted(reflected.items()):
        print(f"  Rhino: {name} x{count}")
    if not rejected or sum(rejected.values()) != sum(reflected.values()) + sum(accessors.values()):
        raise ValueError(f"{platform}: unmatched reports: {dict(rejected)}")
    if rejected[CLIENT] != sum(accessors.values()):
        raise ValueError(f"{platform}: unmatched client annotation loads")
    if any("immersiveastra" in name.lower() for name in (*accessors, *reflected)):
        raise ValueError(f"{platform}: IA class in a failed scan")
    if accessors:
        for trace in log.split("failed to scan annotation interface ")[1:]:
            if "ConfigAccessor" not in trace.splitlines()[0]:
                continue
            frames = trace.split("\n[", 1)[0]
            if "immersiveastra" in frames.lower():
                raise ValueError(f"{platform}: inspect IA frames separately")
            require(frames, "AnnotationDetector.checkNoArgsConstructor", "AnnotationDetector.<clinit>",
                    "CommonProxy.init", "lowdraglib.LDLib.<init>")


def ldlib(javap, jar):
    detector = disassemble(javap, jar, "com.lowdragmc.lowdraglib.gui.editor.runtime.AnnotationDetector")
    method = detector.split("boolean checkNoArgsConstructor(", 1)[1].split("\n\n", 1)[0]
    require(method, "instanceof", "annotation/LDLRegister", CLIENT)
    if not re.search(r"instanceof .*" + CLIENT, method):
        raise ValueError("Client annotation is no longer tested by instanceof")
    require(detector.split("static {};", 1)[1], "annotation/ConfigAccessor", "scanClasses")
    print("LDLib: ConfigAccessor static scan reaches the LDLRegisterClient instanceof test.")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("forge_log", type=Path)
    parser.add_argument("neo_log", type=Path)
    parser.add_argument("--ldlib", type=Path, required=True, help="NeoForge LDLib jar listed in the log")
    parser.add_argument("--tc", type=Path, default=ROOT / "forge/libs/thaumcraft-forge-4.2.3.5-1.20.1-port.0.1.0-20772.jar")
    parser.add_argument("--gt", type=Path, default=ROOT / "forge/libs/gtceu-1.20.1-7.5.3.jar")
    parser.add_argument("--javap", default="javap")
    args = parser.parse_args()
    forge = args.forge_log.read_text(encoding="utf-8-sig")
    neo = args.neo_log.read_text(encoding="utf-8-sig")
    client_loads("Forge", forge)
    client_loads("NeoForge", neo)
    clusters(forge, args.javap, args.tc, args.gt)
    ldlib(args.javap, args.ldlib)


if __name__ == "__main__":
    main()
