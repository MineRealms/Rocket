"""Check the shared propulsion pack and the two platform recipe declarations."""
import json
from pathlib import Path
import re
import struct
import unittest


ROOT = Path(__file__).resolve().parents[1]
MAIN = "src/main/java/cn/minerealms/ImmersiveAstra/propulsion"
RESOURCES = ROOT / "common/src/main/resources/assets"
RCS = {"rcs_chemical", "rcs_electric"}
ENGINES = {
    "fission_engine_mk1": ("assembler", "IV", None),
    "fission_engine_mk2": ("scan", "LuV", "FISSION_ENGINE_MK1"),
    "fusion_engine_mk1": ("scan", "ZPM", "FISSION_ENGINE_MK2"),
    "fusion_engine_mk2": ("research", "UV", "FUSION_ENGINE_MK1"),
    "warp_engine": ("research", "UHV", "FUSION_ENGINE_MK2"),
}
PARTS = ENGINES.keys() | RCS | {
    "fission_cartridge", "fusion_cartridge", "warp_cell", "spent_cartridge", "repair_drone", "hull_patch",
    "drive_nozzle_liner", "cryogenic_flow_manifold", "magnetic_confinement_coil", "expandable_radiator",
    "warp_field_ring", "drive_cartridge_shell",
}


def read_json(path):
    return json.loads(path.read_text(encoding="utf-8"))


def read_java(loader, name):
    return (ROOT / loader / MAIN / (name + ".java")).read_text(encoding="utf-8")


class PropulsionManufacturing(unittest.TestCase):
    def test_recipes_match_between_loaders(self):
        def declarations(loader):
            source = read_java(loader, "OrbitalDriveRecipes")
            bodies = re.findall(r'(?:assembler|scan|research|nozzle)\("[^"]+".*?\.save\(output\)', source, re.S)
            self.assertEqual(len(bodies), len(PARTS) + 2)
            # The optional plate lookup uses the loader registry before handing off to the same builder.
            return sorted(re.sub(r"\s+", "", body) for body in bodies
                          if not body.startswith('nozzle("drive_nozzle_liner_inconel"'))

        forge = declarations("forge")
        self.assertEqual(forge, declarations("neoforge"))
        recipes = "\n".join(forge)
        for name, (machine, tier, research) in ENGINES.items():
            self.assertIn(f'{machine}("{name}",{tier},', recipes)
            if research:
                recipe = next(body for body in forge if f'"{name}"' in body)
                self.assertIn(f',{research}.get())', recipe)
                self.assertIn(f'.inputItems({research}.get())', recipe)

        for name in {"fission_cartridge", "fusion_cartridge", "warp_cell", "hull_patch"}:
            self.assertIn(f'.outputItems({name.upper()}.get(),4)', recipes)
        for name in RCS:
            self.assertIn(f'.outputItems({name.upper()}_ITEM.get(),2)', recipes)
        repair = next(body for body in forge if '"recondition_spent_cartridge"' in body)
        self.assertIn('.inputItems(SPENT_CARTRIDGE.get())', repair)
        self.assertIn('.outputItems(DRIVE_CARTRIDGE_SHELL.get())', repair)

    def test_registered_parts_have_models_and_translations(self):
        item_names = PARTS - RCS
        for loader in ("forge", "neoforge"):
            parts = read_java(loader, "OrbitalDriveParts")
            registered = set(re.findall(r'(?:part|register|registerSimpleItem)\("([^"]+)"', parts))
            self.assertEqual(registered, PARTS)
        for locale in ("en_us", "zh_cn"):
            entries = read_json(RESOURCES / "immersiveastra_propulsion/lang" / (locale + ".json"))
            expected = {f"item.immersiveastra.{name}" for name in item_names}
            expected |= {f"block.immersiveastra.{name}" for name in RCS | {"orbital_drive_bay"}}
            self.assertEqual(entries.keys(), expected)
            self.assertTrue(all(value.strip() for value in entries.values()))

        assets = RESOURCES / "immersiveastra"
        for name in item_names:
            model = read_json(assets / "models/item" / (name + ".json"))
            self.assert_texture(model["textures"]["layer0"])
        for name in RCS:
            states = read_json(assets / "blockstates" / (name + ".json"))["variants"]
            self.assertEqual(states.keys(), {f"facing={direction}" for direction in ("north", "east", "south", "west")})
            self.assertEqual([value.get("y", 0) for value in states.values()], [0, 90, 180, 270])
            parent = read_json(assets / "models/item" / (name + ".json"))["parent"]
            self.assertTrue(all(state["model"] == parent for state in states.values()))
            block = read_json(assets / "models" / (parent.split(":", 1)[1] + ".json"))
            for location in block["textures"].values():
                if not location.startswith("#"):
                    self.assert_texture(location)

    def test_rcs_has_loader_appropriate_drops(self):
        for loader, loot_dir, tags_dir in (("forge", "loot_tables", "blocks"), ("neoforge", "loot_table", "block")):
            data = ROOT / loader / "src/main/resources/data"
            mineable = read_json(data / "minecraft/tags" / tags_dir / "mineable/pickaxe.json")["values"]
            for name in RCS:
                self.assertIn("immersiveastra:" + name, [e["id"] if isinstance(e, dict) else e for e in mineable])
                loot = read_json(data / "immersiveastra" / loot_dir / "blocks" / (name + ".json"))
                entry = loot["pools"][0]["entries"][0]
                if entry["type"] == "minecraft:tag":
                    self.assertEqual(entry["name"], "immersiveastra:optional_drop/" + name)
                    folder = "items" if loader == "forge" else "item"
                    tag = read_json(data / "immersiveastra/tags" / folder / "optional_drop" / (name + ".json"))
                    self.assertEqual(tag["values"], [{"id": "immersiveastra:" + name, "required": False}])
                else:
                    self.assertEqual(entry["type"], "minecraft:item")
                    self.assertEqual(entry["name"], "immersiveastra:" + name)

    def assert_texture(self, location):
        namespace, path = location.split(":", 1)
        header = (RESOURCES / namespace / "textures" / (path + ".png")).read_bytes()[:24]
        self.assertEqual(header[:8], b"\x89PNG\r\n\x1a\n")
        self.assertEqual(struct.unpack(">II", header[16:]), (16, 16))


if __name__ == "__main__":
    unittest.main()
