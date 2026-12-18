"""Check lunar item declarations, resources and bounded hardware recipe contracts."""
import json
import re
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "forge/src/main/java/cn/minerealms/ImmersiveAstra"
ASSETS = ROOT / "forge/src/main/resources/assets/immersiveastra"


def asset(path):
    for base in (ASSETS, ROOT / "common/src/main/resources/assets/immersiveastra"):
        if (base / path).is_file():
            return base / path
    raise FileNotFoundError(path)


def main():
    content = (JAVA / "lunar/LunarContent.java").read_text(encoding="utf-8")
    recipes = (JAVA / "lunar/gt/LunarRecipes.java").read_text(encoding="utf-8")
    items = dict(re.findall(r'RegistryObject<Item> (\w+) = (?:normal|single)\("([^"]+)"\)', content))
    assert len(items) == 23, len(items)
    recipe_names = re.findall(r'assembler\("([^"]+)"\)', recipes)
    assert len(recipe_names) == len(set(recipe_names)) == 26, recipe_names
    for symbol in ("CREW_CERTIFICATE", "VACUUM_CERTIFICATE", "LUNAR_SAMPLE", "LUNAR_DATA"):
        assert not re.search(r'\.outputItems\(LunarContent\.' + symbol + r'\b', recipes), symbol
    assert '.notConsumable(HvContent.ORBITAL_DATA.get())' in recipes
    assert 'ForgeRegistries.ITEMS.containsKey(DURAL_PLATE)' in recipes
    assert '"gtca", "dural_plate"' in recipes
    assert not re.search(r'(dev\.arbor|net\.mordgren|GTValues\.IV|Titanium)', recipes)
    tiers = {
        "lunar_ice_separation": "ev",
        "lunar_ilmenite_concentrate": "ev",
        "survey_reader": "GTValues.VA[GTValues.EV]",
        "lunar_analysis_cell": "PropellantPackaging.LUNAR_ANALYSIS_EUT",
    }
    assert tiers.keys() <= set(recipe_names)
    bodies = re.findall(r'assembler\("([^"]+)"\)(.*?)(?=;)', recipes, re.S)
    assert [name for name, _ in bodies] == recipe_names
    for name, body in bodies:
        assert f".EUt({tiers.get(name, 'hv')})" in body, name

    locales = [json.loads((ASSETS / f"lang/lunar_{language}.json").read_text(encoding="utf-8"))
               | json.loads((ASSETS / f"lang/{language}.json").read_text(encoding="utf-8"))
               for language in ("en_us", "zh_cn")]
    preview = Image.new("RGB", (5 * 160, ((len(items) + 4) // 5) * 132), "#20272b")
    draw = ImageDraw.Draw(preview)
    hashes = set()
    for index, item_id in enumerate(items.values()):
        model = json.loads(asset(f"models/item/{item_id}.json").read_text(encoding="utf-8"))
        slot = "particle" if model["parent"] == "builtin/entity" else "layer0"
        fueled = item_id == "lunar_lander_fueled"
        icon = "lunar_lander" if fueled else item_id
        assert model["textures"][slot] == f"immersiveastra:item/{icon}", item_id
        image = Image.open(asset(f"textures/item/{icon}.png")).convert("RGBA")
        side = {"lunar_ice_sample": 16, "lunar_ilmenite_concentrate": 16, "lunar_support_kit": 16,
                "eva_life_support_cartridge": 128}.get(item_id, 32)
        assert image.size == (side, side), (item_id, image.size)
        if fueled:
            assert model["textures"]["layer1"] == "immersiveastra:item/chemical_badge"
            badge = Image.open(asset("textures/item/chemical_badge.png")).convert("RGBA")
            assert badge.size == (16, 16)
            image.alpha_composite(badge.resize(image.size, Image.Resampling.NEAREST))
        assert image.getextrema()[3] == (0, 255), item_id
        hashes.add(image.tobytes())
        for locale in locales:
            assert locale[f"item.immersiveastra.{item_id}"], item_id
        x, y = (index % 5) * 160, (index // 5) * 132
        preview.paste(image.resize((96, 96), Image.Resampling.NEAREST), (x + 32, y),
                      image.resize((96, 96), Image.Resampling.NEAREST))
        draw.text((x + 5, y + 102), item_id, fill="#e0e8e8")
    assert len(hashes) == len(items), "duplicate item icons"
    output = ROOT / ".local-cache/lunar-content/lunar-item-atlas.png"
    output.parent.mkdir(parents=True, exist_ok=True)
    preview.save(output)
    print(f"LunarContent: {len(items)} item/resource sets, {len(recipe_names)} recipe contracts checked")
    print(output)


if __name__ == "__main__":
    main()
