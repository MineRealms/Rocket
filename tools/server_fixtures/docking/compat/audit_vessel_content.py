#!/usr/bin/env python3
"""Audit vessel registry assets, localization, and GT recipe references offline."""
from __future__ import annotations

import argparse
import json
import re
import sys
from pathlib import Path
from typing import Any, Iterable


ROOT = Path(__file__).resolve().parents[4]
ASSETS = ROOT / "common/src/main/resources/assets/immersiveastra"
FORGE_LANG = ROOT / "forge/src/main/resources/assets/immersiveastra/lang"
NEO_LANG_SOURCE = ROOT / "neoforge/build.gradle"
NEO_LANG_OUTPUT = ROOT / "neoforge/build/generated/languages/assets/immersiveastra/lang"

TIERED_BLOCK_STEMS = (
    "vessel_frame_mk",
    "vessel_shell_mk",
    "vessel_engine_mk",
    "vessel_cargo_module_mk",
)
FIXED_BLOCKS = {
    "vessel_arm_base",
    "vessel_mate",
    "vessel_drive",
    "vessel_rcs",
    "vessel_electric_rcs",
    "vessel_plasma_rcs",
    "vessel_helm",
    "vessel_base",
}
ORDINARY_BLOCKS = {f"{stem}{tier}" for stem in TIERED_BLOCK_STEMS for tier in range(1, 6)} | FIXED_BLOCKS
SMALL_ENGINE_ITEMS = {f"vessel_small_engine_mk{tier}" for tier in range(1, 6)}
ACCESSORY_ITEMS = {"vessel_spent_pair"}
GT_MASTER_BLOCKS = {
    f"{prefix}_mk{tier}"
    for prefix in ("vessel_dock", "vessel_core")
    for tier in range(1, 6)
}
ORDINARY_ITEMS = ORDINARY_BLOCKS | SMALL_ENGINE_ITEMS | ACCESSORY_ITEMS
REGISTRY_IDS = ORDINARY_ITEMS | GT_MASTER_BLOCKS


class Audit:
    def __init__(self, skip_missing_textures: bool) -> None:
        self.errors: list[str] = []
        self.warnings: list[str] = []
        self.checked_textures: set[str] = set()
        self.missing_textures: set[str] = set()
        self.skip_missing_textures = skip_missing_textures

    def error(self, message: str) -> None:
        self.errors.append(message)

    def require(self, condition: bool, message: str) -> None:
        if not condition:
            self.error(message)

    def json(self, path: Path) -> Any | None:
        try:
            return json.loads(path.read_text(encoding="utf-8"))
        except (OSError, UnicodeError, json.JSONDecodeError) as exc:
            self.error(f"Invalid JSON {relative(path)}: {exc}")
            return None

    def texture(self, resource: str, origin: Path) -> None:
        if not resource.startswith("immersiveastra:block/"):
            return
        suffix = resource.removeprefix("immersiveastra:block/")
        if not suffix or ".." in Path(suffix).parts:
            self.error(f"Unsafe texture reference {resource!r} in {relative(origin)}")
            return
        path = ASSETS / "textures/block" / f"{suffix}.png"
        self.checked_textures.add(relative(path))
        if path.is_file():
            return
        if relative(path) in self.missing_textures:
            return
        self.missing_textures.add(relative(path))
        message = f"Missing texture {relative(path)} (referenced by {relative(origin)})"
        if self.skip_missing_textures:
            self.warnings.append(message)
        else:
            self.error(message)


def relative(path: Path) -> str:
    try:
        return path.relative_to(ROOT).as_posix()
    except ValueError:
        return str(path)


def strings(value: Any) -> Iterable[str]:
    if isinstance(value, str):
        yield value
    elif isinstance(value, dict):
        for item in value.values():
            yield from strings(item)
    elif isinstance(value, list):
        for item in value:
            yield from strings(item)


def model_references(value: Any) -> Iterable[str]:
    if isinstance(value, dict):
        for key, item in value.items():
            if key == "model" and isinstance(item, str):
                yield item
            else:
                yield from model_references(item)
    elif isinstance(value, list):
        for item in value:
            yield from model_references(item)


def local_model_path(resource: str) -> Path | None:
    prefix = "immersiveastra:block/"
    if not resource.startswith(prefix):
        return None
    name = resource.removeprefix(prefix)
    if not name or ".." in Path(name).parts:
        return None
    return ASSETS / "models/block" / f"{name}.json"


def check_registration(audit: Audit) -> None:
    source = ROOT / "common/src/main/java/cn/minerealms/ImmersiveAstra/docking/DockContent.java"
    text = source.read_text(encoding="utf-8")
    audit.require(len(ORDINARY_BLOCKS) == 28, f"Audit registry expectation drifted: {len(ORDINARY_BLOCKS)} ordinary blocks")
    audit.require(not ORDINARY_BLOCKS.intersection(GT_MASTER_BLOCKS), "GT master block IDs entered ordinary block list")
    audit.require("for (int tier = 1; tier <= 5; tier++)" in text, "DockContent no longer registers five tiers")
    for stem in (*TIERED_BLOCK_STEMS, "vessel_small_engine_mk"):
        audit.require(stem in text, f"DockContent no longer registers {stem} tiers")
    audit.require('"vessel_spent_pair"' in text, "DockContent does not register the spent pairing accessory")
    for block_id in FIXED_BLOCKS:
        audit.require(f'"{block_id}"' in text, f"DockContent does not register {block_id}")
    for forbidden in ("vessel_dock_mk", "vessel_core_mk"):
        audit.require(forbidden not in text, f"GT master prefix {forbidden} must stay out of DockContent")


def check_assets(audit: Audit) -> None:
    states_dir = ASSETS / "blockstates"
    block_dir = ASSETS / "models/block"
    item_dir = ASSETS / "models/item"

    state_files = {p.stem for p in states_dir.glob("vessel_*.json")}
    ordinary_states = state_files & ORDINARY_BLOCKS
    audit.require(ordinary_states == ORDINARY_BLOCKS,
                  f"Expected {len(ORDINARY_BLOCKS)} ordinary blockstates, found {len(ordinary_states)}; "
                  f"missing={sorted(ORDINARY_BLOCKS - ordinary_states)}")
    unexpected_states = state_files - ORDINARY_BLOCKS - GT_MASTER_BLOCKS
    audit.require(not unexpected_states, f"Unclassified vessel blockstates: {sorted(unexpected_states)}")
    # GT's renderer still needs the inventory and blockstate models when the model bakery reloads.
    for machine in sorted(GT_MASTER_BLOCKS):
        audit.require(machine in state_files, f"Missing GT controller blockstate: {machine}")
        audit.require((block_dir / (machine + ".json")).is_file(), f"Missing GT controller model: {machine}")
        audit.require((item_dir / (machine + ".json")).is_file(), f"Missing GT item model: {machine}")
        if machine in state_files:
            state = audit.json(states_dir / (machine + ".json")) or {}
            for face in ("north", "south", "east", "west"):
                audit.require("facing=" + face in state.get("variants", {}), f"Missing {machine} direction: {face}")

    block_models = {p.stem for p in block_dir.glob("vessel_*.json")}
    item_models = {p.stem for p in item_dir.glob("vessel_*.json")}
    for block_id in sorted(ORDINARY_BLOCKS):
        audit.require(block_id in block_models, f"Missing ordinary block model: {block_id}")
        audit.require(block_id in item_models, f"Missing block item model: {block_id}")
    for item_id in sorted(SMALL_ENGINE_ITEMS):
        audit.require(item_id in item_models, f"Missing small engine item model: {item_id}")
    for item_id in sorted(ACCESSORY_ITEMS):
        audit.require(item_id in item_models, f"Missing accessory item model: {item_id}")

    for name in ("vessel_helm", "vessel_drive", "vessel_rcs", "vessel_electric_rcs", "vessel_plasma_rcs"):
        variants = (audit.json(states_dir / (name + ".json")) or {}).get("variants", {})
        for direction, rotation in (("up", 270), ("down", 90)):
            audit.require(variants.get("facing=" + direction, {}).get("x") == rotation,
                          f"Incorrect vertical orientation for {name} {direction}")

    for loader in ("forge", "neoforge"):
        root = ROOT / loader / "src/main/resources/assets/immersiveastra"
        parts = (audit.json(root / "blockstates/s0_window.json") or {}).get("multipart", [])
        # North-facing UV right is west. Rotate plane neighbours with the model.
        for x, y, directions in ((0, 0, "west east up down"), (0, 90, "north south up down"),
                                 (0, 180, "east west up down"), (0, 270, "south north up down"),
                                 (90, 0, "west east north south"), (270, 0, "west east south north")):
            face = [p for p in parts if p["apply"].get("x", 0) == x and p["apply"].get("y", 0) == y]
            for mask in range(16):
                links = {d: str(bool(mask & (1 << bit))).lower() for bit, d in enumerate(directions.split())}
                models = [p["apply"]["model"] for p in face if p.get("when") == links]
                audit.require(models == [f"immersiveastra:block/porthole/face_{mask:02}"],
                              f"{loader} window seam mismatch ({x}, {y}, {mask})")

    all_model_json = sorted(block_dir.glob("vessel_*.json")) + sorted(item_dir.glob("vessel_*.json"))
    for path in all_model_json:
        model = audit.json(path)
        if model is None:
            continue
        if path.parent == block_dir and path.stem in {
                "vessel_drive", "vessel_rcs", "vessel_electric_rcs", "vessel_plasma_rcs"}:
            # The outward face points north before blockstate rotation. A cut-out rear
            # plate would expose the sky because neighbouring hull faces are culled.
            audit.require(any(e.get("from", [])[:2] == [0, 0] and e.get("to") == [16, 16, 16]
                              and "south" in e.get("faces", {}) for e in model.get("elements", [])),
                          f"Unsealed thruster backing plate in {relative(path)}")
        parent = model.get("parent") if isinstance(model, dict) else None
        if isinstance(parent, str) and parent.startswith("immersiveastra:block/"):
            parent_path = local_model_path(parent)
            audit.require(parent_path is not None and parent_path.is_file(),
                          f"Missing local parent model {parent!r} in {relative(path)}")
        for value in strings(model.get("textures", {})):
            if value.startswith("#"):
                continue
            audit.texture(value, path)

    for path in sorted(states_dir.glob("vessel_*.json")):
        state = audit.json(path)
        if state is None:
            continue
        for ref in model_references(state):
            model_path = local_model_path(ref)
            if ref.startswith("immersiveastra:block/"):
                audit.require(model_path is not None and model_path.is_file(),
                              f"Missing blockstate model {ref!r} in {relative(path)}")


def check_recoverability(audit: Audit) -> None:
    iron = {f"{stem}_mk{tier}" for stem in ("vessel_frame", "vessel_shell", "vessel_engine", "vessel_cargo_module")
            for tier in (1, 2)} | {
        "vessel_arm_base", "vessel_mate", "vessel_drive", "vessel_rcs", "vessel_electric_rcs", "vessel_helm", "vessel_base"
    }
    diamond = {f"{stem}_mk{tier}" for stem in ("vessel_frame", "vessel_shell", "vessel_engine", "vessel_cargo_module")
               for tier in (3, 4, 5)} | {"vessel_plasma_rcs"}
    audit.require(iron.isdisjoint(diamond) and iron | diamond == ORDINARY_BLOCKS,
                  "Mining tool tier map does not cover exactly the ordinary vessel blocks")

    for loader, loot_folder, tag_folder in (("forge", "loot_tables", "blocks"), ("neoforge", "loot_table", "block")):
        for block_id in sorted(ORDINARY_BLOCKS):
            path = ROOT / f"{loader}/src/main/resources/data/immersiveastra/{loot_folder}/blocks/{block_id}.json"
            table = audit.json(path)
            audit.require(isinstance(table, dict) and table.get("type") == "minecraft:block",
                          f"Missing block loot table: {relative(path)}")
            if isinstance(table, dict):
                drops = {value for value in strings(table) if value.startswith("immersiveastra:")}
                audit.require(f"immersiveastra:{block_id}" in drops,
                              f"Survival loot table does not return its block: {relative(path)}")

        tags = ROOT / f"{loader}/src/main/resources/data/minecraft/tags/{tag_folder}"
        expected = ((Path("mineable/pickaxe.json"), ORDINARY_BLOCKS),
                    (Path("needs_iron_tool.json"), iron),
                    (Path("needs_diamond_tool.json"), diamond))
        for relative_tag, block_ids in expected:
            path = tags / relative_tag
            data = audit.json(path)
            actual = set()
            if isinstance(data, dict):
                actual = {value for value in data.get("values", []) if isinstance(value, str)}
            missing = {f"immersiveastra:{block_id}" for block_id in block_ids} - actual
            audit.require(not missing, f"{loader} {relative_tag} omits {sorted(missing)}")

    content = (ROOT / "common/src/main/java/cn/minerealms/ImmersiveAstra/docking/DockContent.java").read_text(encoding="utf-8")
    for signature in ("getStateForPlacement(BlockPlaceContext context)", "rotate(BlockState state, Rotation rotation)",
                      "mirror(BlockState state, Mirror mirror)", "pointAtClickedFace ? context.getClickedFace()",
                      "context.getHorizontalDirection().getOpposite()"):
        audit.require(signature in content, f"DockContent facing placement/transform is missing {signature}")


def check_language(audit: Audit) -> None:
    keys = {f"block.immersiveastra.{block_id}" for block_id in ORDINARY_BLOCKS}
    keys |= {f"item.immersiveastra.{item_id}" for item_id in SMALL_ENGINE_ITEMS}
    keys |= {f"item.immersiveastra.{item_id}" for item_id in ACCESSORY_ITEMS}
    keys |= {f"block.immersiveastra.{block_id}" for block_id in GT_MASTER_BLOCKS}
    keys |= {"ia.docking.gt.port_help", "ia.docking.gt.shore_data", "ia.docking.gt.offline"}

    for lang in ("en_us", "zh_cn"):
        path = FORGE_LANG / f"{lang}.json"
        data = audit.json(path)
        if not isinstance(data, dict):
            continue
        for key in sorted(keys):
            audit.require(key in data and bool(data[key]), f"Missing {lang} translation: {key}")

        # NeoForge generates its bilingual files from Forge's main language file.
        built = NEO_LANG_OUTPUT / f"{lang}.json"
        if built.is_file():
            built_data = audit.json(built)
            if isinstance(built_data, dict):
                for key in sorted(keys):
                    audit.require(key in built_data and bool(built_data[key]),
                                  f"Missing NeoForge {lang} translation: {key}")

    vessel_ui = ROOT / "common/src/main/java/cn/minerealms/ImmersiveAstra/belt/vessel/VesselDocks.java"
    ui_source = vessel_ui.read_text(encoding="utf-8")
    dynamic = {key for key in re.findall(r'"(ia\.docking\.[a-z0-9_.]+)"', ui_source) if not key.endswith(".")}
    nav_source = (ROOT / "common/src/main/java/cn/minerealms/ImmersiveAstra/belt/vessel/VesselNavigation.java").read_text(encoding="utf-8")
    ledger_source = (ROOT / "common/src/main/java/cn/minerealms/ImmersiveAstra/belt/vessel/VesselLedger.java").read_text(encoding="utf-8")
    for enum_name, source, prefix in (("Stage", nav_source, "ia.docking.stage."),
                                      ("Phase", ledger_source, "ia.docking.phase.")):
        enum = re.search(rf"enum\s+{enum_name}\s*\{{([^}}]+)}}", source, re.S)
        audit.require(enum is not None, f"Could not read {enum_name} labels for VesselDocks")
        if enum:
            for value in re.findall(r"[A-Z][A-Z0-9_]*", enum.group(1)):
                dynamic.add(prefix + value.lower())
    reason_lines = [line for line in nav_source.splitlines() if "blocked(" in line or "preflightWait(" in line or ".reason=" in line]
    reason_lines += [line for line in ui_source.splitlines() if "return \"port_" in line]
    for line in reason_lines:
        for reason in re.findall(r'"([a-z][a-z0-9_]+)"', line):
            dynamic.add("ia.docking.reason." + reason)
    for lang in ("en_us", "zh_cn"):
        data = audit.json(FORGE_LANG / f"{lang}.json")
        if isinstance(data, dict):
            for key in sorted(dynamic):
                audit.require(key in data and bool(data[key]), f"Missing {lang} VesselDocks translation: {key}")

    if not all((NEO_LANG_OUTPUT / f"{lang}.json").is_file() for lang in ("en_us", "zh_cn")):
        build = NEO_LANG_SOURCE.read_text(encoding="utf-8")
        audit.require("['en_us','zh_cn']" in build and 'lang/${lang}.json' in build,
                      "NeoForge language generation no longer consumes both Forge main translations")


def check_recipe_sources(audit: Audit) -> None:
    tier_prefixes = {
        "vessel_frame", "vessel_shell", "vessel_engine", "vessel_cargo_module",
        "vessel_small_engine", "vessel_dock", "vessel_core",
    }
    for loader in ("forge", "neoforge"):
        path = ROOT / f"{loader}/src/main/java/cn/minerealms/ImmersiveAstra/docking/gt/DockMachines.java"
        if not path.is_file():
            # The NeoForge class is generated from the Forge source during the Neo build.
            if loader == "neoforge":
                continue
            audit.error(f"Missing GT recipe source: {relative(path)}")
            continue
        source = path.read_text(encoding="utf-8")
        audit.require("public static void addRecipes" in source, f"No addRecipes entry in {relative(path)}")
        audit.require("frameRecipes(tier, output)" in source, f"No tiered frame recipes in {relative(path)}")
        audit.require("TransitPlan.ENGINES[tier]" in source, f"Small engines lost their established GT engine inputs in {relative(path)}")
        audit.require("DockContent.item(key)" in source and "DockContent.block(key)" in source,
                      f"Dock recipes bypass ordinary registry IDs in {relative(path)}")

        candidates: set[str] = set()
        for token in re.findall(r'"(vessel_[a-z0-9_]+)"', source):
            if token == "vessel_docking":
                continue  # recipe type / recipe path, not a registry item
            if token in REGISTRY_IDS:
                candidates.add(token)
            elif token.endswith("_mk"):
                candidates.update(f"{token}{tier}" for tier in range(1, 6))
            elif token in tier_prefixes:
                candidates.update(f"{token}_mk{tier}" for tier in range(1, 6))
            else:
                audit.error(f"Unregistered GT docking registry reference {token!r} in {relative(path)}")
        for candidate in sorted(candidates):
            audit.require(candidate in REGISTRY_IDS,
                          f"GT docking recipe references an unavailable ordinary item/block: {candidate}")

    transit = ROOT / "common/src/main/java/cn/minerealms/ImmersiveAstra/core/celestial/TransitPlan.java"
    parts = ROOT / "forge/src/main/java/cn/minerealms/ImmersiveAstra/propulsion/OrbitalDriveParts.java"
    recipes = ROOT / "forge/src/main/java/cn/minerealms/ImmersiveAstra/propulsion/OrbitalDriveRecipes.java"
    transit_text = transit.read_text(encoding="utf-8")
    match = re.search(r"ENGINES\s*=\s*\{([^}]+)}", transit_text, re.S)
    audit.require(match is not None, "Could not read the established TransitPlan engine tier map")
    if match:
        engine_ids = re.findall(r'"([a-z0-9_]+)"', match.group(1))
        part_text = parts.read_text(encoding="utf-8")
        recipe_text = recipes.read_text(encoding="utf-8")
        for engine_id in engine_ids:
            if not engine_id:
                continue
            audit.require(f'"{engine_id}"' in part_text,
                          f"Compact engine GT input is not registered: {engine_id}")
            audit.require(f'"{engine_id}"' in recipe_text,
                          f"Compact engine GT input has no manufacturing recipe: {engine_id}")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--skip-missing-textures", action="store_true",
                        help="report pending texture files as warnings while art is being generated")
    args = parser.parse_args()

    audit = Audit(args.skip_missing_textures)
    check_registration(audit)
    check_assets(audit)
    check_recoverability(audit)
    check_language(audit)
    check_recipe_sources(audit)

    for warning in audit.warnings:
        print("WARN", warning)
    if audit.errors:
        for error in audit.errors:
            print("FAIL", error, file=sys.stderr)
        print(f"VESSEL CONTENT AUDIT FAIL errors={len(audit.errors)} warnings={len(audit.warnings)}", file=sys.stderr)
        return 1
    print(f"VESSEL CONTENT AUDIT PASS ordinary_blocks={len(ORDINARY_BLOCKS)} "
          f"small_engine_items={len(SMALL_ENGINE_ITEMS)} gt_masters={len(GT_MASTER_BLOCKS)} "
          f"model_json={len(list((ASSETS / 'models/block').glob('vessel_*.json')))} "
          f"textures={len(audit.checked_textures)} warnings={len(audit.warnings)}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
