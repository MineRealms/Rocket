"""Compare two full-pack CatalogAudit dumps against their release jars (Python 3.10+)."""
import argparse
from collections import Counter
import csv
import json
from pathlib import Path
from zipfile import ZipFile

PREFIX = 'immersiveastra:'
LEGACY = {'example_block', 'example_item', 's0_floor'}
TEMPLATES = LEGACY - {'s0_floor'}


FORGE_EXPANSION = set("""
interstellar_raider_spawn_egg elite_interstellar_raider_spawn_egg interstellar_omen_potion assassin_potion
space_fighter_kit space_bomber_kit anti_air_gun_kit ground_machine_gun_kit
anti_air_round ground_machine_gun_round
exchange_white_bricks exchange_key interstellar_trader_spawn_egg exchange_guard_spawn_egg ceres_black_marketeer_spawn_egg
sulfur_cress prism_grain europan_iceleaf europa_tempered_glass
europa_brine_pearl europa_magic_gel europa_gravity_barrier proxima_survey_tracker
proxima_mind_controller proxima_mycelial_scepter europa_medusan_spawn_egg europa_medusan_leader_spawn_egg
europa_giant_krill_spawn_egg europa_super_jellyfish_spawn_egg proxima_ant_grower_spawn_egg proxima_ant_scout_spawn_egg
proxima_ant_watch_spawn_egg proxima_ant_queen_spawn_egg proxima_fungal_guard_spawn_egg proxima_fungal_king_spawn_egg
""".split())


def check(ok, message):
    if not ok:
        raise ValueError(message)


def verify_models(archive, names, items, pages):
    root = 'assets/immersiveastra/'
    seen = set()

    def visit(path):
        if path in seen:
            return
        seen.add(path)
        check(path in names, f'Missing model {path}')
        model = json.loads(archive.read(path))
        parent = model.get('parent', '')
        if parent.startswith(PREFIX):
            visit(root + 'models/' + parent.removeprefix(PREFIX) + '.json')
        for texture in model.get('textures', {}).values():
            if isinstance(texture, str) and texture.startswith(PREFIX):
                png = root + 'textures/' + texture.removeprefix(PREFIX) + '.png'
                check(png in names, f'{path} references missing {png}')

    # Check every model, including placed blocks not reachable from their inventory models.
    for path in sorted(names):
        if path.startswith(root + "models/") and path.endswith(".json"):
            visit(path)
    for key in pages:
        if items[key][0] != 'GT 控制器':
            visit(f'{root}models/item/{key}.json')


def read_catalog(dump):
    items, pages = {}, {}
    for row in csv.reader(dump.read_text(encoding='utf-8').splitlines(), delimiter='\t'):
        kind, key, *fields = row
        path = key.removeprefix(PREFIX)
        if kind == 'I':
            check(path not in items, f'Duplicate ID {path}')
            block, item, lang = fields
            role = 'GT 控制器' if item.endswith('.MetaMachineItem') else ('物品' if block == '-' else '方块')
            items[path] = role, lang
        elif kind == 'D':
            check(path not in pages, f'Multiple tabs for {path}')
            pages[path] = fields[0].removeprefix(PREFIX)
    check(items and pages.keys() == items.keys() - LEGACY, f'Unclassified items in {dump}')
    return items, pages


def print_summary(forge_dump, neo_dump, output):
    forge_items, forge_pages = read_catalog(forge_dump)
    neo_items, neo_pages = read_catalog(neo_dump)
    forge_counts, neo_counts = Counter(forge_pages.values()), Counter(neo_pages.values())
    print("| CatalogAudit | Forge | NeoForge |")
    print("| --- | ---: | ---: |")
    for label, forge, neo in (
        ("Registered", forge_items, neo_items),
        ("Visible", forge_pages, neo_pages),
        ("Hidden", forge_items.keys() - forge_pages.keys(), neo_items.keys() - neo_pages.keys()),
        ("Unique visible", forge_pages.keys() - neo_pages.keys(), neo_pages.keys() - forge_pages.keys()),
    ):
        print(f"| {label} | {len(forge)} | {len(neo)} |")
    for page in dict.fromkeys([*forge_counts, *neo_counts]):
        print(f"| {page} | {forge_counts[page]} | {neo_counts[page]} |")
    print(f"Shared visible IDs: {len(forge_pages.keys() & neo_pages.keys())}")
    if output:
        with output.open('w', newline='', encoding='utf-8-sig') as stream:
            out = csv.writer(stream)
            out.writerow(['仅在该端可见', '物品 ID', '分页'])
            for side, pages, other in (('Forge', forge_pages, neo_pages), ('NeoForge', neo_pages, forge_pages)):
                for item in sorted(pages.keys() - other.keys()):
                    out.writerow([side, PREFIX + item, PREFIX + pages[item]])


def read_dump(dump, jar, loader):
    items, pages = read_catalog(dump)
    labels = {}
    with ZipFile(jar) as archive:
        names = set(archive.namelist())
        metadata = 'mods.toml' if loader == 'Forge' else 'neoforge.mods.toml'
        check(f'META-INF/{metadata}' in names, f'{jar}: expected {loader} mod metadata')
        fixture_classes = ('/SalvageAudit.class', '/VesselAudit.class', '/CabinRecoveryProbe.class',
                           '/FreightRecoveryProbe.class', '/AuditFixesFixture.class', '/OrbitalLoopFixture.class')
        check(not any(p.startswith('audit/') or p.endswith(fixture_classes) for p in names),
              f'Audit code in {jar}')
        verify_models(archive, names, items, pages)
        for locale in ('zh_cn', 'en_us'):
            lang = {}
            for name in sorted(names):
                if name.startswith(('assets/immersiveastra', 'assets/ia_weather/')) and name.endswith(f'/lang/{locale}.json'):
                    lang.update(json.loads(archive.read(name)))
            for path, page in pages.items():
                tab = f'itemGroup.immersiveastra.{page}'
                key = items[path][1]
                check(lang.get(tab) and lang.get(key), f'{jar.name}: missing {locale} {tab} or {key}')
                if locale == 'zh_cn':
                    labels[path] = lang[key], lang[tab]
    print(f'{jar.name}: {len(items)} registered, {len(pages)} visible, {len(set(pages.values()))} tabs')
    return items, pages, labels


def verify_recipes(forge, neo):
    def read(dump):
        return set(dump.with_name('catalog-recipes.txt').read_text(encoding='utf-8').splitlines())

    f, n = read(forge), read(neo)
    common = {'assembler/hv/mission_control', 'assembler/station/station_core', 'assembler/station/s0_solar_base',
              'assembler/station_engineering/hull_pack', 'assembly_line/station_laminated_matrix',
              'assembly_line/station_precision_feed'}
    for fuel in ('light_fuel', 'kerosene', 'rp_1_rocket_fuel'):
        common.add(f'large_chemical_reactor/lunar_fuel/{fuel}')
        for ship in ('p01', 'l10', 'c20', 'h40'):
            common.add(f'large_chemical_reactor/hv/fuel/{ship}/{fuel}')
    for variant in ('thaumic_ev', 'thaumic_iv', 'starlight_ev', 'starlight_iv'):
        common.add(f'large_chemical_reactor/hv/fuel/l10/{variant}')
    check(common <= f & n, f'Missing full-pack recipes: {sorted(common - (f & n))}')
    check({'assembler/hv/hv_telemetry_station', 'assembler/lunar/lunar_analysis_cell',
           'assembler/station/kit_from_station_core'} <= f, 'Missing Forge recipe')
    check('assembler/lunar_analysis_cell' in n, 'Missing NeoForge analysis cell')
    print(f'Checked {len(common)} common and 4 version-specific recipes')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ('forge_dump', 'forge_jar', 'neo_dump', 'neo_jar'):
        parser.add_argument(name, type=Path, nargs='?')
    parser.add_argument('--summary', type=Path, nargs=2, metavar=('FORGE_TSV', 'NEOFORGE_TSV'),
                        help='Report counts and differences from two dumps without checking jars')
    parser.add_argument('--csv', type=Path, help='Write item details, or unique visible IDs with --summary')
    args = parser.parse_args()
    packages = (args.forge_dump, args.forge_jar, args.neo_dump, args.neo_jar)
    if args.summary:
        if any(packages):
            parser.error('--summary does not take release jars')
        print_summary(*args.summary, args.csv)
        return
    if not all(packages):
        parser.error('provide both dumps and jars, or use --summary')
    f, fp, fl = read_dump(args.forge_dump, args.forge_jar, 'Forge')
    n, np, nl = read_dump(args.neo_dump, args.neo_jar, 'NeoForge')
    verify_recipes(args.forge_dump, args.neo_dump)
    check(f.keys() - n.keys() == TEMPLATES | FORGE_EXPANSION, 'Unexpected Forge-only IDs')
    split = {s + '_launch_pad': 'gt_' + s + '_launch_pad' for s in ('proto', 'light', 'medium', 'heavy')}
    split.update({k: k + '_controller' for k in f if k.startswith('station_') and k + '_controller' in n})
    check(len(split) == 14 and n.keys() - f.keys() == set(split.values()), 'Unexpected NeoForge-only IDs')
    for key in fp.keys() & np.keys():
        target = split.get(key, key)
        check(fp[key] == np[key] == np[target], f'Tab mismatch for {key}')
        check(f[key][0] == n[target][0], f'Item type mismatch for {key}')
        if key in split:
            check(f[key][0] == 'GT 控制器' and n[key][0] != 'GT 控制器', f'Controller mismatch for {key}')
    print(f'Checked {len(fp.keys() & np.keys())} shared visible IDs and {len(split)} separate controllers')
    if args.csv:
        with args.csv.open('w', newline='', encoding='utf-8-sig') as stream:
            out = csv.writer(stream)
            out.writerow(['分类', '注册 ID', '1.20.1 名称', '1.20.1 类型', '1.21.1 名称', '1.21.1 类型', '对应控制器 ID'])
            for key in np:
                out.writerow([nl[key][1], PREFIX + key, fl.get(key, ('',))[0], f.get(key, ('',))[0],
                              nl[key][0], n[key][0], PREFIX + split[key] if key in split else ''])
            for key in sorted(fp.keys() - np.keys()):
                out.writerow([fl[key][1], PREFIX + key, fl[key][0], f[key][0], '', '', ''])
            for key in sorted(LEGACY):
                out.writerow(['存档兼容', PREFIX + key, '', f.get(key, ('',))[0], '', n.get(key, ('',))[0], ''])


if __name__ == '__main__':
    main()
