#!/usr/bin/env python3
"""Generate/check the two loaders' food compatibility data; emit edits via --patch."""

import argparse
import copy
import difflib
import json
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parents[1]
MOD = "immersiveastra:"
# Static tags describe the actual ingredients, including alternative ration bases.
# No current dish contains dairy or a protein ingredient. Mushrooms count as vegetables.
FOODS = {
    "martian_salt_tuber": ("vegetable",),
    "martian_lantern_fruit": ("fruit",),
    "martian_tuber_slices": ("vegetable",),
    "martian_baked_tuber": ("vegetable",),
    "martian_stew": ("fruit", "vegetable"),
    "martian_pita": ("fruit", "grain", "vegetable"),
    "dusk_fruit_leather": ("fruit",),
    "proxima_dusk_berry": ("fruit",),
    "proxima_frost_cap": ("vegetable",),
    "proxima_night_loaf": ("grain", "vegetable"),
    "dustroot": ("vegetable",),
    "habitat_civic_ration": ("grain", "vegetable"),
    # Saved Forge template item, not a dish with any known ingredient basis.
    "example_item": (),
}
CROPS = {
    "martian_lantern_crop": "martian_lantern_seeds",
    "martian_tuber_crop": "martian_salt_tuber",
    "dustroot_crop": "dustroot_seeds",
    "silvermoss_crop": "silvermoss_spores",
    "proxima_dusk_briar": "proxima_dusk_berry",
    "proxima_frost_colony": "proxima_frost_cap",
    "sulfur_cress_crop": "sulfur_cress",
    "prism_grain_crop": "prism_grain",
    "europan_iceleaf_crop": "europan_iceleaf",
}
HARVESTS = (
    "martian_salt_tuber", "martian_lantern_fruit", "dustroot", "silvermoss",
    "proxima_dusk_berry", "proxima_frost_cap", "sulfur_cress", "prism_grain",
    "europan_iceleaf",
)
FD_RECIPES = ("tuber_slices", "martian_stew", "martian_pita", "dusk_fruit_leather")
MACHINE_RECIPES = (
    "lantern_harvest", "tuber_harvest", "tuber_slices", "cavern_stew",
    "dusk_preserve", "lantern_pita", "dusk_berry_harvest", "frost_cap_harvest",
    "dustroot_harvest", "microwaved_tuber", "night_loaf",
)
SOURCES = {
    "fd_forge_cooking": "https://github.com/vectorwing/FarmersDelight/blob/1.20/src/main/java/vectorwing/farmersdelight/common/crafting/CookingPotRecipe.java",
    "fd_forge_cutting": "https://github.com/vectorwing/FarmersDelight/blob/1.20/src/main/java/vectorwing/farmersdelight/common/crafting/CuttingBoardRecipe.java",
    "fd_neo_cooking": "https://github.com/vectorwing/FarmersDelight/blob/1.21/src/main/java/vectorwing/farmersdelight/common/crafting/CookingPotRecipe.java",
    "fd_neo_cutting": "https://github.com/vectorwing/FarmersDelight/blob/1.21/src/main/java/vectorwing/farmersdelight/common/crafting/ingredient/ChanceResult.java",
    "seasons": "https://github.com/Glitchfiend/SereneSeasons/blob/1.20.1/common/src/main/java/sereneseasons/init/ModFertility.java",
    "diet": "https://github.com/illusivesoulworks/diet/wiki/Food-Classification",
}


def optional(names):
    return [{"id": name if ":" in name else MOD + name, "required": False} for name in names]


def data(loader):
    neo = loader == "neoforge"
    item_dir, block_dir, recipes = ("item", "block", "recipe") if neo else ("items", "blocks", "recipes")
    result = {}

    def tag(namespace, kind, name, values):
        result[f"{namespace}/tags/{kind}/{name}.json"] = {"replace": False, "values": optional(values)}

    for group, diet in (("fruit", "fruits"), ("grain", "grains"), ("vegetable", "vegetables")):
        members = [food for food, groups in FOODS.items() if group in groups]
        tag("gtmfo", item_dir, "nutrient/" + group, members)
        tag("diet", item_dir, diet, members)
    tag("immersiveastra", item_dir, "foods", FOODS)
    tag("immersiveastra", item_dir, "foods/unclassified", [food for food, groups in FOODS.items() if not groups])
    tag("immersiveastra", item_dir, "foods/root_vegetables", ["martian_salt_tuber", "dustroot"])
    tag("immersiveastra", item_dir, "foods/cooked_root_vegetables", ["martian_baked_tuber"])

    namespace = "c" if neo else "forge"
    shared = {
        "foods/fruit" if neo else "fruits": ["martian_lantern_fruit", "proxima_dusk_berry"],
        "foods/berry" if neo else "berries": ["proxima_dusk_berry"],
        "foods/vegetable" if neo else "vegetables": ["martian_salt_tuber", "dustroot", "proxima_frost_cap", "martian_baked_tuber"],
        "mushrooms": ["proxima_frost_cap"],
        "crops": HARVESTS,
    }
    if neo:
        shared["foods"] = list(FOODS)
    for name, values in shared.items():
        tag(namespace, item_dir, name, values)
    # Native names, never aliases such as carrots/potatoes just to match a recipe.
    for harvest in HARVESTS:
        tag(namespace, item_dir, "crops/" + harvest, [harvest])

    tag("sereneseasons", block_dir, "year_round_crops", CROPS)
    tag("sereneseasons", item_dir, "year_round_crops", CROPS.values())
    for season in ("spring", "summer", "autumn", "winter"):
        for kind in (block_dir, item_dir):
            tag("sereneseasons", kind, season + "_crops", ["#sereneseasons:year_round_crops"])
    tag("sereneseasons", block_dir, "greenhouse_glass", ["s0_window"])

    def stack(item, count=1):
        return {"id" if neo else "item": MOD + item, "count": count}

    def recipe(name, body):
        body["neoforge:conditions" if neo else "conditions"] = [
            {"type": "neoforge:mod_loaded" if neo else "forge:mod_loaded", "modid": "farmersdelight"}
        ]
        result[f"immersiveastra/{recipes}/compat/farmersdelight/{name}.json"] = body

    slices = stack("martian_tuber_slices", 2)
    recipe("tuber_slices", {
        "type": "farmersdelight:cutting",
        "ingredients": [{"item": MOD + "martian_salt_tuber"}],
        "tool": {"tag": "c:tools/knife" if neo else "forge:tools/knives"},
        "result": [{"item": slices}] if neo else [slices],
    })
    stew_base = [{"item": MOD + "proxima_frost_cap"}, {"item": "minecraft:carrot"}]
    stew_alternative = {"type": "neoforge:compound", "children": stew_base} if neo else stew_base
    recipe("martian_stew", {
        "type": "farmersdelight:cooking", "recipe_book_tab": "meals",
        "ingredients": [
            {"tag": "immersiveastra:foods/cooked_root_vegetables"},
            {"item": MOD + "martian_lantern_fruit"},
            stew_alternative,
        ],
        "result": stack("martian_stew"),
        "container": {"id" if neo else "item": "minecraft:bowl", "count": 1},
        "experience": 0.3, "cookingtime": 200,
    })
    recipe("martian_pita", {
        "type": "farmersdelight:cooking", "recipe_book_tab": "meals",
        "ingredients": [
            {"item": "minecraft:bread"},
            {"tag": "immersiveastra:foods/cooked_root_vegetables"},
            {"item": MOD + "martian_lantern_fruit"},
            {"item": MOD + "proxima_frost_cap"},
        ],
        "result": stack("martian_pita", 2), "experience": 0.3, "cookingtime": 200,
    })
    recipe("dusk_fruit_leather", {
        "type": "farmersdelight:cooking", "recipe_book_tab": "misc",
        "ingredients": [
            {"item": MOD + "proxima_dusk_berry"},
            {"item": MOD + "martian_lantern_fruit"},
            {"item": "minecraft:sugar"},
        ],
        "result": stack("dusk_fruit_leather", 2), "experience": 0.2, "cookingtime": 200,
    })
    return result


def expected_files():
    return {ROOT / loader / "src/main/resources/data" / path: value
            for loader in ("forge", "neoforge") for path, value in data(loader).items()}


def load(path):
    return json.loads(path.read_text(encoding="utf-8-sig"))


def ingredient_items(ingredient, tags):
    if isinstance(ingredient, list):
        return set().union(*(ingredient_items(part, tags) for part in ingredient))
    if ingredient.get("type") == "neoforge:compound":
        return set().union(*(ingredient_items(part, tags) for part in ingredient["children"]))
    if "item" in ingredient:
        return {ingredient["item"]}
    namespace, name = ingredient["tag"].split(":", 1)
    return {entry["id"] for entry in tags[f"{namespace}/{name}"]["values"]}


def normalized_recipe(recipe, neo):
    recipe = copy.deepcopy(recipe)
    recipe.pop("neoforge:conditions" if neo else "conditions", None)
    if recipe["type"] == "farmersdelight:cutting":
        recipe["tool"] = {"tag": "tools/knife"}
        if neo:
            recipe["result"] = [entry["item"] for entry in recipe["result"]]

    def normalize(value):
        if isinstance(value, list):
            return [normalize(part) for part in value]
        if isinstance(value, dict):
            if value.get("type") == "neoforge:compound":
                return normalize(value["children"])
            return {"item" if key == "id" else key: normalize(part) for key, part in value.items()}
        return value

    return normalize(recipe)


def verify():
    errors = []
    expected = expected_files()
    for path, value in expected.items():
        try:
            actual = load(path)
            if actual != value:
                errors.append(f"Outdated data: {path.relative_to(ROOT)}")
        except (OSError, ValueError) as exc:
            errors.append(f"{path.relative_to(ROOT)}: {exc}")
    # Independently check the actual data's coverage, optionality and schemas.
    actual_tags = {}
    actual_recipes = {}
    for loader in ("forge", "neoforge"):
        base = ROOT / loader / "src/main/resources/data"
        item_dir, recipe_dir = ("item", "recipe") if loader == "neoforge" else ("items", "recipes")
        tags = {}
        for relative in data(loader):
            path = base / relative
            if "/tags/" not in relative or not path.exists():
                continue
            value = load(path)
            for entry in value["values"]:
                if not isinstance(entry, dict) or entry.get("required") is not False:
                    errors.append(f"Required optional entry in {path.relative_to(ROOT)}")
            if f"/tags/{item_dir}/" in relative:
                namespace, suffix = relative.split(f"/tags/{item_dir}/")
                tags[namespace + "/" + suffix[:-5]] = value
            namespace, suffix = relative.split("/tags/")
            kind, name = suffix.split("/", 1)
            actual_tags[(loader, namespace, kind.rstrip("s"), name)] = value
        covered = {entry["id"] for entry in tags.get("immersiveastra/foods", {}).get("values", [])}
        for food, groups in FOODS.items():
            if MOD + food not in covered:
                errors.append(f"{loader}: missing edible {food}")
            for group, diet in (("fruit", "fruits"), ("grain", "grains"), ("vegetable", "vegetables")):
                for name in ("gtmfo/nutrient/" + group, "diet/" + diet):
                    members = {entry["id"] for entry in tags.get(name, {}).get("values", [])}
                    if (MOD + food in members) != (group in groups):
                        errors.append(f"{loader}: incorrect {name} classification for {food}")
        for name in FD_RECIPES:
            path = base / f"immersiveastra/{recipe_dir}/compat/farmersdelight/{name}.json"
            if not path.exists():
                continue
            recipe = load(path)
            actual_recipes[(loader, name)] = normalized_recipe(recipe, loader == "neoforge")
            key = "neoforge:conditions" if loader == "neoforge" else "conditions"
            conditions = recipe.get(key, [])
            if conditions != [{"type": "neoforge:mod_loaded" if loader == "neoforge" else "forge:mod_loaded", "modid": "farmersdelight"}]:
                errors.append(f"{loader}: missing optional FD condition in {name}")
            for ingredient in recipe["ingredients"]:
                try:
                    items = ingredient_items(ingredient, tags)
                    if not items or any(item.startswith(MOD) and item[len(MOD):] not in FOODS for item in items):
                        errors.append(f"{loader}: unresolved ingredient in {name}: {ingredient}")
                except KeyError:
                    errors.append(f"{loader}: unresolved ingredient tag in {name}: {ingredient}")
            if recipe["type"] == "farmersdelight:cooking" and not 1 <= len(recipe["ingredients"]) <= 6:
                errors.append(f"{loader}: cooking input slot limit in {name}")
            if recipe["type"] == "farmersdelight:cutting":
                output = recipe["result"][0]
                output = output["item"] if loader == "neoforge" else output
            else:
                output = recipe["result"]
            field = "id" if loader == "neoforge" else "item"
            if not isinstance(output, dict) or output.get(field, "")[len(MOD):] not in FOODS:
                errors.append(f"{loader}: wrong result schema in {name}")
        java = (ROOT / loader / "src/main/java/cn/minerealms/ImmersiveAstra/frontier/agriculture/FarmRecipes.java").read_text(encoding="utf-8")
        for name in MACHINE_RECIPES:
            if f'id("{name}")' not in java:
                errors.append(f"{loader}: missing machine route {name}")
        if "com.ironsword" in java or 'isLoaded("gtmfo")' not in java:
            errors.append(f"{loader}: GTMFO optional linkage guard")
    for (loader, namespace, kind, name), tag in actual_tags.items():
        if loader != "forge" or namespace not in ("immersiveastra", "gtmfo", "diet", "sereneseasons"):
            continue
        if tag != actual_tags.get(("neoforge", namespace, kind, name)):
            errors.append(f"Dual-loader tag mismatch: {namespace}:{name} ({kind})")
    for name in FD_RECIPES:
        if actual_recipes.get(("forge", name)) != actual_recipes.get(("neoforge", name)):
            errors.append(f"Dual-loader FD recipe mismatch: {name}")
    if errors:
        print("\n".join(errors), file=sys.stderr)
        return 1
    print(f"PASS: {len(expected)} resources; 12 classified foods + 1 explicit legacy exception; "
          "9 year-round crops; 4 FD recipes and 11 guarded GTMFO routes per loader.")
    return 0


def patch():
    print("*** Begin Patch")
    for path, value in expected_files().items():
        new = json.dumps(value, indent=2, ensure_ascii=True) + "\n"
        relative = path.relative_to(ROOT).as_posix()
        if not path.exists():
            print("*** Add File: " + relative)
            print("\n".join("+" + line for line in new.splitlines()))
        else:
            old = path.read_text(encoding="utf-8-sig")
            if old == new:
                continue
            print("*** Update File: " + relative)
            for line in list(difflib.unified_diff(old.splitlines(), new.splitlines(), n=3))[2:]:
                print("@@" if line.startswith("@@") else line)
    print("*** End Patch")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--patch", action="store_true", help="Print an apply_patch patch; do not write files")
    parser.add_argument("--list", action="store_true", help="List owned generated resource files")
    args = parser.parse_args()
    if args.patch:
        patch()
    elif args.list:
        print("\n".join(path.relative_to(ROOT).as_posix() for path in expected_files()))
    else:
        sys.exit(verify())
