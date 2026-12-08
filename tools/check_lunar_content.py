"""Check lunar item declarations, resources and bounded hardware recipe contracts."""
import json
import re
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra"
ASSETS = ROOT / "forge-1.20.1-47.4.29-mdk/src/main/resources/assets/immersiveastra"


def main():
    content = (JAVA / "lunar/LunarContent.java").read_text(encoding="utf-8")
    recipes = (JAVA / "lunar/gt/LunarRecipes.java").read_text(encoding="utf-8")
    items = dict(re.findall(r'RegistryObject<Item> (\w+) = (?:normal|single)\("([^"]+)"\)', content))
    assert len(items) == 19, len(items)
    recipe_names = re.findall(r'assembler\("([^"]+)"\)', recipes)
    assert len(recipe_names) == len(set(recipe_names)) == 18, recipe_names
    for symbol in ("CREW_CERTIFICATE", "VACUUM_CERTIFICATE", "LUNAR_SAMPLE", "LUNAR_DATA"):
        assert not re.search(r'\.outputItems\(LunarContent\.' + symbol + r'\b', recipes), symbol
    assert '.notConsumable(HvContent.ORBITAL_DATA.get())' in recipes
    assert 'ForgeRegistries.ITEMS.containsKey(DURAL_PLATE)' in recipes
    assert '"gtca", "dural_plate"' in recipes
    assert not re.search(r'(dev\.arbor|net\.mordgren|GTValues\.(EV|IV)|Titanium)', recipes)
    assert recipes.count('.EUt(hv)') == len(recipe_names)

    locales = [json.loads((ASSETS / f"lang/lunar_{language}.json").read_text(encoding="utf-8"))
               for language in ("en_us", "zh_cn")]
    preview = Image.new("RGB", (5 * 160, 4 * 132), "#20272b")
    draw = ImageDraw.Draw(preview)
    hashes = set()
    for index, item_id in enumerate(items.values()):
        model = json.loads((ASSETS / f"models/item/{item_id}.json").read_text(encoding="utf-8"))
        assert model["textures"]["layer0"] == f"immersiveastra:item/{item_id}"
        image = Image.open(ASSETS / f"textures/item/{item_id}.png").convert("RGBA")
        assert image.size == (32, 32)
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
    output.parent.mkdir(exist_ok=True)
    preview.save(output)
    print(f"LunarContent: {len(items)} item/resource sets, {len(recipe_names)} recipe contracts checked")
    print(output)


if __name__ == "__main__":
    main()
